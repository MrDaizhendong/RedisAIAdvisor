package com.redisai.core.rag;

import com.redisai.core.config.RedisAiAdvisorProperties;
import com.redisai.core.storage.entity.RagDocumentIndexEntity;
import com.redisai.core.storage.entity.RagKnowledgeSync;
import com.redisai.core.storage.repository.RagDocumentIndexRepository;
import com.redisai.core.storage.repository.RagKnowledgeSyncRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.File;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * RAG 增量同步编排服务。
 * <p>
 * 将文档扫描、解析、切分、向量化、写入向量库和更新索引表串联起来，
 * 实现完整的增量同步流程。支持新增、修改和删除三类变更的差异化处理，
 * 单个文件失败不影响其他文件的同步。
 * </p>
 *
 * <h3>同步流程</h3>
 * <ol>
 *   <li>调用 {@link DocumentIndexService#detectChanges} 识别变更</li>
 *   <li>处理删除文件：从向量库移除 → 从索引表删除</li>
 *   <li>处理新增/修改文件：解析 → 切分 → 向量化 → 写入向量库 → 更新索引</li>
 *   <li>更新 {@code rag_knowledge_sync} 表记录同步状态</li>
 * </ol>
 *
 * <h3>同步参数</h3>
 * <ul>
 *   <li>chunkSize: 800 字符</li>
 *   <li>overlap: 100 字符</li>
 * </ul>
 *
 * @since 1.0.0
 */
@Slf4j
@Service
public class RagSyncService {

    private static final int DEFAULT_CHUNK_SIZE = 800;
    private static final int DEFAULT_OVERLAP = 100;
    private static final String KNOWLEDGE_SOURCE = "local-docs";

    private final DocumentIndexService documentIndexService;
    private final DocumentParser documentParser;
    private final DocumentSplitter documentSplitter;
    private final EmbeddingService embeddingService;
    private final VectorStoreAdapterFactory adapterFactory;
    private final RagDocumentIndexRepository documentIndexRepository;
    private final RagKnowledgeSyncRepository knowledgeSyncRepository;
    private final RedisAiAdvisorProperties advisorProperties;

    @Autowired
    public RagSyncService(DocumentIndexService documentIndexService,
                          DocumentParser documentParser,
                          DocumentSplitter documentSplitter,
                          EmbeddingService embeddingService,
                          VectorStoreAdapterFactory adapterFactory,
                          RagDocumentIndexRepository documentIndexRepository,
                          RagKnowledgeSyncRepository knowledgeSyncRepository,
                          RedisAiAdvisorProperties advisorProperties) {
        this.documentIndexService = documentIndexService;
        this.documentParser = documentParser;
        this.documentSplitter = documentSplitter;
        this.embeddingService = embeddingService;
        this.adapterFactory = adapterFactory;
        this.documentIndexRepository = documentIndexRepository;
        this.knowledgeSyncRepository = knowledgeSyncRepository;
        this.advisorProperties = advisorProperties;
    }

    /**
     * 执行增量同步。
     * <p>
     * 扫描指定目录下的所有文件，对比数据库索引记录，识别新增、修改和删除的文档，
     * 分别执行对应的同步操作。单个文件处理失败不会中断整体流程，错误信息会记录到
     * 该文件的索引记录和返回的 {@link SyncResult} 中。
     * </p>
     *
     * @param docsPath       本地知识库文档目录的绝对路径
     * @param collectionName 目标 Milvus Collection 名称（支持多模块独立 Collection）
     * @return 同步结果，包含各类文件的处理数量和错误汇总
     */
    public SyncResult executeSync(String docsPath, String collectionName) {
        log.info("开始 RAG 增量同步，文档目录: {}, Collection: {}", docsPath, collectionName);

        VectorStoreAdapter adapter = adapterFactory.getAdapter(collectionName);
        log.info("当前向量数据库适配器: {}, Collection: {}", adapter.getClass().getSimpleName(), collectionName);

        // 确保目标 Collection 存在，如果不存在则自动创建
        try {
            float[] sampleEmbedding = embeddingService.embed("test");
            int dimension = sampleEmbedding.length;
            log.info("检测到向量维度: {}，确保 Collection '{}' 存在...", dimension, collectionName);
            boolean collectionReady = adapter.ensureCollection(collectionName, dimension);
            if (!collectionReady) {
                log.error("无法创建或访问向量数据库 Collection '{}'，同步终止", collectionName);
                return SyncResult.builder()
                        .totalFiles(0)
                        .addedFiles(0)
                        .modifiedFiles(0)
                        .deletedFiles(0)
                        .successFiles(0)
                        .failedFiles(0)
                        .totalChunks(0)
                        .errorSummary("向量数据库 Collection '" + collectionName + "' 创建失败，请检查 Milvus 连接状态")
                        .build();
            }
        } catch (Exception e) {
            log.error("确保 Collection '{}' 存在时发生异常: {}", collectionName, e.getMessage(), e);
            return SyncResult.builder()
                    .totalFiles(0)
                    .addedFiles(0)
                    .modifiedFiles(0)
                    .deletedFiles(0)
                    .successFiles(0)
                    .failedFiles(0)
                    .totalChunks(0)
                    .errorSummary("向量数据库初始化失败: " + e.getMessage())
                    .build();
        }

        // 1. 检测变更
        Map<String, List<String>> changes = documentIndexService.detectChanges(docsPath);
        List<String> addedFiles = changes.getOrDefault("added", List.of());
        List<String> modifiedFiles = changes.getOrDefault("modified", List.of());
        List<String> deletedFiles = changes.getOrDefault("deleted", List.of());

        int totalFiles = addedFiles.size() + modifiedFiles.size() + deletedFiles.size();
        if (totalFiles == 0) {
            log.info("未检测到任何变更，同步跳过");
            // 即使没有文件变更，也更新 last_sync_at 时间戳
            updateKnowledgeSyncRecord(0, 0, 0, 0, null);
            return SyncResult.builder()
                    .totalFiles(0)
                    .addedFiles(0)
                    .modifiedFiles(0)
                    .deletedFiles(0)
                    .successFiles(0)
                    .failedFiles(0)
                    .totalChunks(0)
                    .build();
        }

        log.info("变更检测结果 - 新增: {}, 修改: {}, 删除: {}",
                addedFiles.size(), modifiedFiles.size(), deletedFiles.size());

        int successCount = 0;
        int failedCount = 0;
        long totalChunks = 0;
        StringBuilder errorSummary = new StringBuilder();

        // 2. 处理删除文件
        for (String filePath : deletedFiles) {
            try {
                processDeletedFile(filePath, adapter);
                successCount++;
            } catch (Exception e) {
                failedCount++;
                String errorMsg = "删除文件同步失败: " + filePath + " - " + e.getMessage();
                log.error(errorMsg, e);
                appendError(errorSummary, filePath, e.getMessage());
            }
        }

        // 3. 处理新增文件
        List<String> newOrModified = new ArrayList<>();
        newOrModified.addAll(addedFiles);
        newOrModified.addAll(modifiedFiles);

        for (String filePath : newOrModified) {
            try {
                int chunks = processAddedOrModifiedFile(filePath, adapter);
                totalChunks += chunks;
                successCount++;
            } catch (Exception e) {
                failedCount++;
                String errorMsg = "文件同步失败: " + filePath + " - " + e.getMessage();
                log.error(errorMsg, e);
                // 记录失败状态到索引表
                markFileAsFailed(filePath, e.getMessage());
                appendError(errorSummary, filePath, e.getMessage());
            }
        }

        // 4. 自动加载 Collection 到内存（仅在有数据变更时）
        if (totalFiles > 0) {
            adapter.loadCollection(collectionName);
        }

        // 5. 更新 rag_knowledge_sync 表
        updateKnowledgeSyncRecord(totalFiles, successCount, failedCount, totalChunks, errorSummary.toString());

        SyncResult result = SyncResult.builder()
                .totalFiles(totalFiles)
                .addedFiles(addedFiles.size())
                .modifiedFiles(modifiedFiles.size())
                .deletedFiles(deletedFiles.size())
                .successFiles(successCount)
                .failedFiles(failedCount)
                .totalChunks(totalChunks)
                .errorSummary(errorSummary.isEmpty() ? null : errorSummary.toString())
                .build();

        log.info("RAG 增量同步完成 - 成功: {}, 失败: {}, 总块数: {}", successCount, failedCount, totalChunks);
        return result;
    }

    /**
     * 处理删除文件：从向量库移除所有切片，再删除索引记录。
     */
    private void processDeletedFile(String filePath, VectorStoreAdapter adapter) {
        Optional<RagDocumentIndexEntity> existing = documentIndexRepository.findByFilePath(filePath);
        if (existing.isEmpty()) {
            log.warn("删除文件在索引表中无记录，跳过: {}", filePath);
            return;
        }

        RagDocumentIndexEntity entity = existing.get();

        // 从向量库删除对应的切片
        List<String> vectorIds = parseVectorIds(entity.getVectorIds());
        if (!vectorIds.isEmpty()) {
            adapter.deleteDocuments(vectorIds);
            log.info("已从向量库删除 {} 个切片: {}", vectorIds.size(), filePath);
        }

        // 从索引表删除
        documentIndexService.deleteIndexes(List.of(filePath));
        log.info("已删除索引记录: {}", filePath);
    }

    /**
     * 处理新增或修改文件：解析 → 切分 → 向量化 → 写入向量库 → 更新索引。
     *
     * @return 该文件切分后的文本块数量
     */
    private int processAddedOrModifiedFile(String filePath, VectorStoreAdapter adapter) throws Exception {
        // 1. 解析文档
        String text = documentParser.parse(filePath);
        if (text == null || text.isBlank()) {
            throw new RuntimeException("文档解析结果为空");
        }
        log.debug("文档解析完成: {}, 文本长度: {} 字符", filePath, text.length());

        // 2. 切分文本
        List<String> chunks = documentSplitter.split(text, DEFAULT_CHUNK_SIZE, DEFAULT_OVERLAP);
        if (chunks.isEmpty()) {
            throw new RuntimeException("文本切分结果为空");
        }
        log.debug("文本切分完成: {}, 块数: {}", filePath, chunks.size());

        // 3. 向量化
        List<float[]> embeddings = embeddingService.embedBatch(chunks);
        if (embeddings.size() != chunks.size()) {
            throw new RuntimeException("向量化结果数量不匹配: 期望 " + chunks.size() + "，实际 " + embeddings.size());
        }
        log.debug("向量化完成: {}, 向量数: {}", filePath, embeddings.size());

        // 4. 构造 Document 对象并写入向量库
        List<String> vectorIds = new ArrayList<>();
        List<Document> documents = new ArrayList<>();

        for (int i = 0; i < chunks.size(); i++) {
            String docId = UUID.randomUUID().toString();
            vectorIds.add(docId);

            Map<String, Object> metadata = new HashMap<>();
            metadata.put("source", filePath);
            metadata.put("chunk_index", i);
            metadata.put("embedding", embeddings.get(i));

            Document document = Document.builder()
                    .id(docId)
                    .text(chunks.get(i))
                    .metadata(metadata)
                    .build();
            documents.add(document);
        }

        adapter.addDocuments(documents);
        log.info("已写入向量库: {}, 块数: {}", filePath, documents.size());

        // 5. 更新索引表
        String fileHash = documentIndexService.computeFileHash(filePath);
        File file = new File(filePath);
        long fileSize = file.length();

        RagDocumentIndexEntity entity = RagDocumentIndexEntity.builder()
                .filePath(filePath)
                .fileHash(fileHash)
                .fileSize(fileSize)
                .chunkCount(chunks.size())
                .vectorIds(vectorIdsToJson(vectorIds))
                .syncStatus("synced")
                .lastSyncAt(LocalDateTime.now())
                .build();

        documentIndexService.upsertIndex(entity);
        log.info("已更新索引记录: {}, 状态: synced", filePath);

        return chunks.size();
    }

    /**
     * 将文件标记为同步失败，更新索引表记录。
     */
    private void markFileAsFailed(String filePath, String errorMessage) {
        try {
            String fileHash = documentIndexService.computeFileHash(filePath);
            File file = new File(filePath);
            long fileSize = file.length();

            RagDocumentIndexEntity entity = RagDocumentIndexEntity.builder()
                    .filePath(filePath)
                    .fileHash(fileHash)
                    .fileSize(fileSize)
                    .syncStatus("failed")
                    .errorMessage(errorMessage != null && errorMessage.length() > 500
                            ? errorMessage.substring(0, 500) : errorMessage)
                    .build();

            documentIndexService.upsertIndex(entity);
        } catch (Exception e) {
            log.error("标记文件同步失败时出错: {}", filePath, e);
        }
    }

    /**
     * 更新 rag_knowledge_sync 表，记录本次同步状态。
     * <p>
     * 优先使用 {@link RagKnowledgeSyncRepository#updateSyncRecord} 直接执行 JPQL UPDATE，
     * 绕过 JPA 实体状态管理，确保时间戳在无文件变更时也能正确更新。
     * 如果 knowledgeSource 不存在记录（首次同步），则插入新记录。
     * </p>
     */
    @Transactional
    void updateKnowledgeSyncRecord(int totalFiles, int successCount, int failedCount,
                                    long totalChunks, String errorSummary) {
        String status = (failedCount == 0) ? "success" : "partial";
        String errorMessage = null;
        if (failedCount > 0 && errorSummary != null && !errorSummary.isEmpty()) {
            errorMessage = errorSummary.length() > 500
                    ? errorSummary.substring(0, 500) : errorSummary;
        }

        int updated = knowledgeSyncRepository.updateSyncRecord(
                KNOWLEDGE_SOURCE,
                LocalDateTime.now(),
                status,
                (int) totalChunks,
                errorMessage);

        if (updated == 0) {
            // 首次同步，knowledgeSource 记录不存在，插入新记录
            RagKnowledgeSync syncRecord = RagKnowledgeSync.builder()
                    .knowledgeSource(KNOWLEDGE_SOURCE)
                    .sourceVersion(LocalDateTime.now().toLocalDate().toString())
                    .documentsCount((int) totalChunks)
                    .lastSyncAt(LocalDateTime.now())
                    .syncStatus(status)
                    .errorMessage(errorMessage)
                    .build();
            knowledgeSyncRepository.save(syncRecord);
            log.info("已创建 rag_knowledge_sync 记录，状态: {}, 文档数: {}", status, totalChunks);
        } else {
            log.info("已更新 rag_knowledge_sync 记录，状态: {}, 文档数: {}, 受影响行数: {}", status, totalChunks, updated);
        }
    }

    /**
     * 将 JSON 数组格式的 vector_ids 字符串解析为 List。
     * <p>
     * 输入格式: {@code ["uuid1","uuid2","uuid3"]}，输出为对应的字符串列表。
     * 空值或空字符串返回空列表。
     * </p>
     */
    static List<String> parseVectorIds(String vectorIdsJson) {
        if (vectorIdsJson == null || vectorIdsJson.isBlank()) {
            return List.of();
        }

        String trimmed = vectorIdsJson.trim();
        // 去除首尾方括号
        if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
            trimmed = trimmed.substring(1, trimmed.length() - 1).trim();
        }

        if (trimmed.isEmpty()) {
            return List.of();
        }

        return Arrays.stream(trimmed.split(","))
                .map(String::trim)
                .map(s -> {
                    // 去除引号
                    if (s.startsWith("\"") && s.endsWith("\"")) {
                        return s.substring(1, s.length() - 1);
                    }
                    return s;
                })
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toList());
    }

    /**
     * 将文档 ID 列表序列化为 JSON 数组字符串。
     * <p>
     * 输出格式: {@code ["uuid1","uuid2","uuid3"]}。
     * </p>
     */
    static String vectorIdsToJson(List<String> vectorIds) {
        if (vectorIds == null || vectorIds.isEmpty()) {
            return "[]";
        }

        return vectorIds.stream()
                .map(id -> "\"" + id + "\"")
                .collect(Collectors.joining(",", "[", "]"));
    }

    /**
     * 追加错误信息到汇总字符串。
     */
    private void appendError(StringBuilder summary, String filePath, String errorMsg) {
        if (!summary.isEmpty()) {
            summary.append("; ");
        }
        String fileName = new File(filePath).getName();
        summary.append(fileName).append(": ").append(errorMsg);
    }
}