package com.redisai.core.rag;

import com.redisai.core.storage.entity.RagDocumentIndexEntity;
import com.redisai.core.storage.repository.RagDocumentIndexRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;

/**
 * 文档索引服务，管理 {@code rag_document_index} 表的读写。
 * <p>
 * 提供基于文件指纹（SHA-256）的变更检测能力，扫描本地知识库目录，
 * 对比数据库中的索引记录，精准识别新增、修改和删除的文档。
 * 为后续增量同步（RagSyncService）提供依据。
 * </p>
 *
 * <h3>核心流程</h3>
 * <ol>
 *   <li>扫描本地目录，计算每个文件的 SHA-256 哈希</li>
 *   <li>查询数据库索引记录，对比文件路径和哈希值</li>
 *   <li>返回 {@code added} / {@code modified} / {@code deleted} 三类变更列表</li>
 * </ol>
 *
 * @since 1.0.0
 */
@Slf4j
@Service
public class DocumentIndexService {

    private static final int BUFFER_SIZE = 8192;
    private static final String HASH_ALGORITHM = "SHA-256";

    private final RagDocumentIndexRepository repository;

    @Autowired
    public DocumentIndexService(RagDocumentIndexRepository repository) {
        this.repository = repository;
    }

    /**
     * 扫描指定目录，对比本地文件与数据库索引记录，识别变更。
     * <p>
     * 扫描 {@code docsPath} 目录下的所有直接文件（不递归子目录），
     * 对每个文件计算 SHA-256 哈希值，与数据库中的索引记录进行对比：
     * </p>
     * <ul>
     *   <li>本地存在但数据库无记录 → {@code added}</li>
     *   <li>本地存在且数据库有记录，但哈希值不一致 → {@code modified}</li>
     *   <li>数据库有记录但本地文件已不存在 → {@code deleted}</li>
     * </ul>
     *
     * @param docsPath 本地知识库文档目录的绝对路径
     * @return 包含三类变更的 Map，Key 为 {@code "added"} / {@code "modified"} / {@code "deleted"}，
     *         Value 为对应的文件绝对路径列表（可能为空列表，但不会为 null）
     */
    public Map<String, List<String>> detectChanges(String docsPath) {
        Map<String, List<String>> changes = new LinkedHashMap<>();
        changes.put("added", new ArrayList<>());
        changes.put("modified", new ArrayList<>());
        changes.put("deleted", new ArrayList<>());

        File docsDir = new File(docsPath);
        if (!docsDir.exists() || !docsDir.isDirectory()) {
            log.warn("指定的文档目录不存在或不是目录: {}", docsPath);
            return changes;
        }

        File[] files = docsDir.listFiles(File::isFile);
        if (files == null || files.length == 0) {
            log.info("文档目录为空，无文件需要扫描: {}", docsPath);
        }

        // 1. 收集本地文件路径及其哈希值
        Set<String> localFilePaths = new HashSet<>();
        Map<String, String> localFileHashMap = new HashMap<>();

        if (files != null) {
            for (File file : files) {
                String filePath = file.getAbsolutePath();
                localFilePaths.add(filePath);
                try {
                    String hash = computeFileHash(filePath);
                    localFileHashMap.put(filePath, hash);
                } catch (Exception e) {
                    log.error("计算文件哈希失败，跳过该文件: {}", filePath, e);
                }
            }
        }

        // 2. 查询数据库中的所有索引记录
        List<RagDocumentIndexEntity> allIndexes = repository.findAll();
        Set<String> dbFilePaths = new HashSet<>();
        Map<String, String> dbFileHashMap = new HashMap<>();

        for (RagDocumentIndexEntity entity : allIndexes) {
            String filePath = entity.getFilePath();
            dbFilePaths.add(filePath);
            dbFileHashMap.put(filePath, entity.getFileHash());
        }

        // 3. 对比识别新增和修改
        for (Map.Entry<String, String> entry : localFileHashMap.entrySet()) {
            String filePath = entry.getKey();
            String localHash = entry.getValue();
            String dbHash = dbFileHashMap.get(filePath);

            if (dbHash == null) {
                // 数据库中没有该文件记录 → 新增
                changes.get("added").add(filePath);
            } else if (!localHash.equals(dbHash)) {
                // 哈希值不一致 → 修改
                changes.get("modified").add(filePath);
            }
        }

        // 4. 识别已删除的文件（数据库有记录但本地不存在）
        for (String dbFilePath : dbFilePaths) {
            if (!localFilePaths.contains(dbFilePath)) {
                changes.get("deleted").add(dbFilePath);
            }
        }

        log.info("变更检测完成 - 新增: {} 个, 修改: {} 个, 删除: {} 个",
                changes.get("added").size(),
                changes.get("modified").size(),
                changes.get("deleted").size());

        return changes;
    }

    /**
     * 计算文件的 SHA-256 哈希值。
     * <p>
     * 使用流式读取（{@link FileInputStream} + 8KB 缓冲区），
     * 避免大文件一次性加载到内存导致 OOM。
     * </p>
     *
     * @param filePath 文件绝对路径
     * @return 64 字符的十六进制哈希字符串
     * @throws RuntimeException 如果文件不存在或读取/哈希计算失败
     */
    public String computeFileHash(String filePath) {
        File file = new File(filePath);
        if (!file.exists() || !file.isFile()) {
            throw new RuntimeException("文件不存在或不是普通文件: " + filePath);
        }

        try {
            MessageDigest digest = MessageDigest.getInstance(HASH_ALGORITHM);
            try (InputStream is = new FileInputStream(file)) {
                byte[] buffer = new byte[BUFFER_SIZE];
                int bytesRead;
                while ((bytesRead = is.read(buffer)) != -1) {
                    digest.update(buffer, 0, bytesRead);
                }
            }
            byte[] hashBytes = digest.digest();
            return bytesToHex(hashBytes);
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException("SHA-256 算法不可用", e);
        } catch (IOException e) {
            throw new RuntimeException("读取文件失败: " + filePath, e);
        }
    }

    /**
     * 更新或插入文件的索引记录。
     * <p>
     * 如果 {@code entity.filePath} 在数据库中已存在对应记录，则复用已有 ID 进行更新；
     * 否则插入新记录。此方法为幂等操作，多次调用不会产生重复记录。
     * </p>
     *
     * @param entity 文档索引实体（filePath 必填，hash、syncStatus 等按需设置）
     */
    public void upsertIndex(RagDocumentIndexEntity entity) {
        if (entity.getFilePath() == null || entity.getFilePath().isBlank()) {
            throw new IllegalArgumentException("filePath 不能为空");
        }

        Optional<RagDocumentIndexEntity> existing = repository.findByFilePath(entity.getFilePath());
        if (existing.isPresent()) {
            RagDocumentIndexEntity existingEntity = existing.get();
            entity.setId(existingEntity.getId());
            log.debug("更新已有索引记录: {}", entity.getFilePath());
        } else {
            log.debug("新增索引记录: {}", entity.getFilePath());
        }
        repository.save(entity);
    }

    /**
     * 批量删除索引记录。
     * <p>
     * 遍历 {@code filePaths} 列表，逐个查找并删除对应的数据库记录。
     * 不存在的文件路径会被静默跳过。
     * </p>
     *
     * @param filePaths 待删除的文件路径列表
     */
    public void deleteIndexes(List<String> filePaths) {
        if (filePaths == null || filePaths.isEmpty()) {
            return;
        }

        for (String filePath : filePaths) {
            Optional<RagDocumentIndexEntity> existing = repository.findByFilePath(filePath);
            if (existing.isPresent()) {
                repository.delete(existing.get());
                log.debug("已删除索引记录: {}", filePath);
            } else {
                log.debug("索引记录不存在，跳过删除: {}", filePath);
            }
        }
        log.info("批量删除索引记录完成，请求删除 {} 条", filePaths.size());
    }

    /**
     * 将字节数组转换为十六进制字符串。
     */
    private String bytesToHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }
}