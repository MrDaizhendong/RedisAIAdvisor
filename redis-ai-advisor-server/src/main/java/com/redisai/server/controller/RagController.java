package com.redisai.server.controller;

import com.redisai.core.config.RedisAiAdvisorProperties;
import com.redisai.core.rag.RagSyncService;
import com.redisai.core.rag.SyncResult;
import com.redisai.core.storage.entity.LlmConfigEntity;
import com.redisai.core.storage.entity.RagKnowledgeSync;
import com.redisai.core.storage.repository.LlmConfigRepository;
import com.redisai.core.storage.repository.RagKnowledgeSyncRepository;
import io.milvus.client.MilvusServiceClient;
import io.milvus.param.ConnectParam;
import io.milvus.param.R;
import io.milvus.param.RpcStatus;
import io.milvus.param.collection.HasCollectionParam;
import io.milvus.param.collection.LoadCollectionParam;
import io.milvus.param.collection.ReleaseCollectionParam;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * RAG 知识管理控制器。
 * <p>
 * 提供 RAG 知识同步状态查询、同步触发、Collection 加载/卸载和配置管理的 REST API。
 * 所有端点支持通过 {@code configType} 参数区分不同模块（全局/内存优化/故障诊断/设计助手/自然语言查询），
 * 默认值为 {@code "global"}，保持向后兼容。
 * </p>
 */
@RestController
@RequestMapping("/api/redis-ai/rag")
@Tag(name = "rag", description = "RAG 知识管理 API")
public class RagController {

    private static final Logger log = LoggerFactory.getLogger(RagController.class);

    private final RagKnowledgeSyncRepository ragKnowledgeSyncRepo;
    private final RagSyncService ragSyncService;
    private final LlmConfigRepository llmConfigRepository;
    private final MilvusServiceClient milvusClient;
    private final RedisAiAdvisorProperties advisorProperties;

    public RagController(RagKnowledgeSyncRepository ragKnowledgeSyncRepo,
                         RagSyncService ragSyncService,
                         LlmConfigRepository llmConfigRepository,
                         MilvusServiceClient milvusClient,
                         RedisAiAdvisorProperties advisorProperties) {
        this.ragKnowledgeSyncRepo = ragKnowledgeSyncRepo;
        this.ragSyncService = ragSyncService;
        this.llmConfigRepository = llmConfigRepository;
        this.milvusClient = milvusClient;
        this.advisorProperties = advisorProperties;
    }

    // ==================== 状态查询 ====================

    /**
     * 获取 RAG 知识同步状态。
     * <p>
     * 从 {@code rag_knowledge_sync} 表读取所有知识源的同步状态，
     * 包括知识来源、版本、文档数、同步时间、状态等。
     * </p>
     *
     * @param configType 配置类型（global/memory/fault/design/nl_query），默认 "global"
     * @return RAG 知识同步状态
     */
    @GetMapping("/status")
    @Operation(summary = "获取 RAG 知识同步状态", description = "返回指定模块的知识源同步状态")
    public Result<Map<String, Object>> getStatus(
            @Parameter(description = "配置类型：global/memory/fault/design/nl_query")
            @RequestParam(defaultValue = "global") String configType) {
        log.info("查询 RAG 知识同步状态: configType={}", configType);
        try {
            List<RagKnowledgeSync> allRecords = ragKnowledgeSyncRepo.findAll();
            int totalRecords = allRecords.size();
            long successCount = allRecords.stream()
                    .filter(r -> "success".equals(r.getSyncStatus()))
                    .count();
            long failedCount = allRecords.stream()
                    .filter(r -> "failed".equals(r.getSyncStatus()))
                    .count();

            Map<String, Object> status = new HashMap<>();
            status.put("totalRecords", totalRecords);
            status.put("successCount", successCount);
            status.put("failedCount", failedCount);
            status.put("lastSyncAt", allRecords.stream()
                    .map(RagKnowledgeSync::getLastSyncAt)
                    .max(LocalDateTime::compareTo)
                    .map(LocalDateTime::toString)
                    .orElse("从未同步"));
            status.put("records", allRecords);

            log.info("RAG 状态查询成功: configType={}, total={}, success={}, failed={}", configType, totalRecords, successCount, failedCount);
            return Result.success(status);
        } catch (Exception e) {
            log.error("查询 RAG 状态失败: {}", e.getMessage(), e);
            return Result.error(500, "查询 RAG 状态失败: " + e.getMessage());
        }
    }

    // ==================== 同步操作 ====================

    /**
     * 触发知识库增量同步。
     * <p>
     * 接收前端传入的本地知识库路径和 Collection 名称，
     * 调用 {@link RagSyncService#executeSync} 执行完整的增量同步流程：
     * 检测变更 → 解析文档 → 切分 → 向量化 → 写入向量库 → 更新索引表。
     * </p>
     *
     * @param configType     配置类型（global/memory/fault/design/nl_query），默认 "global"
     * @param docsPath       本地知识库文档目录的绝对路径
     * @param collectionName 目标 Milvus Collection 名称
     * @return 同步结果，包含新增/修改/删除文件数、成功/失败数、总文本块数等
     */
    @PostMapping("/sync")
    @Operation(summary = "触发知识库同步", description = "接收本地知识库路径和 Collection 名称，执行增量同步并返回结果")
    public Result<SyncResult> sync(
            @Parameter(description = "配置类型：global/memory/fault/design/nl_query")
            @RequestParam(defaultValue = "global") String configType,
            @Parameter(description = "本地知识库文档目录的绝对路径")
            @RequestParam String docsPath,
            @Parameter(description = "目标 Milvus Collection 名称")
            @RequestParam String collectionName) {
        log.info("触发 RAG 知识同步: configType={}, docsPath={}, collectionName={}", configType, docsPath, collectionName);

        // 1. 验证路径
        if (docsPath == null || docsPath.isBlank()) {
            log.warn("RAG 同步失败: 未提供本地知识库路径");
            return Result.error(400, "请提供本地知识库路径");
        }

        java.io.File docsDir = new java.io.File(docsPath);
        if (!docsDir.exists() || !docsDir.isDirectory()) {
            log.warn("RAG 同步失败: 路径不存在或不是目录: {}", docsPath);
            return Result.error(400, "本地知识库路径不存在或不是目录: " + docsPath);
        }

        // 2. 执行增量同步
        try {
            SyncResult syncResult = ragSyncService.executeSync(docsPath, collectionName);
            log.info("RAG 同步完成: configType={}, totalFiles={}, success={}, failed={}, chunks={}",
                    configType, syncResult.getTotalFiles(), syncResult.getSuccessFiles(),
                    syncResult.getFailedFiles(), syncResult.getTotalChunks());
            return Result.success(syncResult);
        } catch (Exception e) {
            log.error("RAG 同步异常: configType={}, {}", configType, e.getMessage(), e);
            return Result.error(500, "同步失败: " + e.getMessage());
        }
    }

    // ==================== Collection 管理 ====================

    /**
     * 将 Collection 加载到 Milvus 内存。
     * <p>
     * 调用 {@link MilvusServiceClient#loadCollection} 将指定的 Collection 从磁盘加载到内存中，
     * 使后续的向量检索操作可用。
     * </p>
     *
     * @param configType     配置类型（global/memory/fault/design/nl_query），默认 "global"
     * @param collectionName 要加载的 Collection 名称
     * @return 加载结果，成功返回 true
     */
    @PostMapping("/collection/load")
    @Operation(summary = "加载 Collection 到内存", description = "将指定 Collection 加载到 Milvus 内存，使向量检索可用")
    public Result<Boolean> loadCollection(
            @Parameter(description = "配置类型：global/memory/fault/design/nl_query")
            @RequestParam(defaultValue = "global") String configType,
            @Parameter(description = "要加载的 Collection 名称")
            @RequestParam String collectionName) {
        log.info("正在加载 Collection 到内存: configType={}, collectionName={}", configType, collectionName);
        try {
            LoadCollectionParam param = LoadCollectionParam.newBuilder()
                    .withCollectionName(collectionName)
                    .build();
            R<RpcStatus> response = milvusClient.loadCollection(param);
            if (response.getStatus() == 0) {
                log.info("Collection '{}' 加载成功 (configType={})", collectionName, configType);
                return Result.success(true);
            } else {
                log.error("Collection '{}' 加载失败: {} (configType={})", collectionName, response.getMessage(), configType);
                return Result.error(500, "加载失败: " + response.getMessage());
            }
        } catch (Exception e) {
            log.error("Collection '{}' 加载异常: {} (configType={})", collectionName, e.getMessage(), configType, e);
            return Result.error(500, "加载异常: " + e.getMessage());
        }
    }

    /**
     * 从 Milvus 内存卸载 Collection。
     * <p>
     * 调用 {@link MilvusServiceClient#releaseCollection} 将指定的 Collection 从内存中卸载，
     * 释放 Milvus 占用的内存资源。
     * </p>
     *
     * @param configType     配置类型（global/memory/fault/design/nl_query），默认 "global"
     * @param collectionName 要卸载的 Collection 名称
     * @return 卸载结果，成功返回 true
     */
    @PostMapping("/collection/unload")
    @Operation(summary = "从内存卸载 Collection", description = "将指定 Collection 从 Milvus 内存卸载，释放内存资源")
    public Result<Boolean> unloadCollection(
            @Parameter(description = "配置类型：global/memory/fault/design/nl_query")
            @RequestParam(defaultValue = "global") String configType,
            @Parameter(description = "要卸载的 Collection 名称")
            @RequestParam String collectionName) {
        log.info("正在从内存卸载 Collection: configType={}, collectionName={}", configType, collectionName);
        try {
            ReleaseCollectionParam param = ReleaseCollectionParam.newBuilder()
                    .withCollectionName(collectionName)
                    .build();
            R<RpcStatus> response = milvusClient.releaseCollection(param);
            if (response.getStatus() == 0) {
                log.info("Collection '{}' 卸载成功 (configType={})", collectionName, configType);
                return Result.success(true);
            } else {
                log.error("Collection '{}' 卸载失败: {} (configType={})", collectionName, response.getMessage(), configType);
                return Result.error(500, "卸载失败: " + response.getMessage());
            }
        } catch (Exception e) {
            log.error("Collection '{}' 卸载异常: {} (configType={})", collectionName, e.getMessage(), configType, e);
            return Result.error(500, "卸载异常: " + e.getMessage());
        }
    }

    // ==================== RAG 配置管理 ====================

    /**
     * 获取指定模块的 RAG 配置。
     * <p>
     * 从 {@code llm_config} 表中查询指定 {@code configType} 的配置项，
     * 返回 rag. 前缀的键值对。如果 configType 为 "global"，则同时返回
     * configType 为 null 的旧数据（向后兼容）。
     * </p>
     *
     * @param configType 配置类型（global/memory/fault/design/nl_query），默认 "global"
     * @return RAG 配置键值对
     */
    @GetMapping("/config")
    @Operation(summary = "获取 RAG 配置", description = "获取指定模块的 RAG 配置键值对")
    public Result<Map<String, Object>> getConfig(
            @Parameter(description = "配置类型：global/memory/fault/design/nl_query")
            @RequestParam(defaultValue = "global") String configType) {
        log.info("查询 RAG 配置: configType={}", configType);
        try {
            List<LlmConfigEntity> ragConfigs = llmConfigRepository.findByConfigType(configType);
            // 如果 configType 不是 global，且没有找到配置，回退到 global 配置
            if (ragConfigs.isEmpty() && !"global".equals(configType)) {
                ragConfigs = llmConfigRepository.findByConfigType("global");
                log.info("configType={} 无配置，回退到 global 配置", configType);
            }
            Map<String, Object> config = new HashMap<>();
            for (LlmConfigEntity entity : ragConfigs) {
                config.put(entity.getConfigKey(), entity.getConfigValue());
            }
            log.debug("已加载 {} 条 RAG 配置 (configType={})", ragConfigs.size(), configType);
            return Result.success(config);
        } catch (Exception e) {
            log.error("查询 RAG 配置失败: configType={}, {}", configType, e.getMessage(), e);
            return Result.error(500, "查询 RAG 配置失败: " + e.getMessage());
        }
    }

    /**
     * 保存指定模块的 RAG 配置。
     * <p>
     * 将前端传入的 RAG 配置键值对存入 {@code llm_config} 表，
     * 使用指定的 {@code configType} 标记配置所属模块。
     * 保存前先删除该模块的旧配置（全量替换）。
     * </p>
     *
     * @param configType 配置类型（global/memory/fault/design/nl_query），默认 "global"
     * @param requestBody RAG 配置键值对
     * @return 保存结果
     */
    @PostMapping("/config")
    @Operation(summary = "保存 RAG 配置", description = "保存指定模块的 RAG 配置键值对")
    public Result<String> saveConfig(
            @Parameter(description = "配置类型：global/memory/fault/design/nl_query")
            @RequestParam(defaultValue = "global") String configType,
            @RequestBody Map<String, Object> requestBody) {
        log.info("保存 RAG 配置: configType={}, 字段数={}", configType, requestBody.size());

        try {
            // 先删除该 configType 的旧配置
            List<LlmConfigEntity> existing = llmConfigRepository.findByConfigType(configType);
            if (!existing.isEmpty()) {
                llmConfigRepository.deleteAll(existing);
                log.info("已清除 {} 条旧的 RAG 配置 (configType={})", existing.size(), configType);
            }

            // 构建新配置实体列表
            List<LlmConfigEntity> entities = new ArrayList<>();
            for (Map.Entry<String, Object> entry : requestBody.entrySet()) {
                String value = entry.getValue() != null ? String.valueOf(entry.getValue()) : "";
                entities.add(LlmConfigEntity.builder()
                        .configKey(entry.getKey())
                        .configValue(value)
                        .configType(configType)
                        .description("RAG 配置项 (" + configType + ")")
                        .build());
            }
            llmConfigRepository.saveAll(entities);

            log.info("RAG 配置保存成功: configType={}, {} 条记录", configType, entities.size());
            return Result.success("配置已保存");
        } catch (Exception e) {
            log.error("保存 RAG 配置失败: configType={}, {}", configType, e.getMessage(), e);
            return Result.error(500, "保存 RAG 配置失败: " + e.getMessage());
        }
    }

    // ==================== 连接测试 ====================

    /**
     * 测试向量数据库连接连通性。
     * <p>
     * 使用前端传入的 host 和 port 创建临时 {@link MilvusServiceClient}，
     * 调用 {@code hasCollection} 检查一个已知不存在的 Collection 名称来验证连通性。
     * 临时客户端在验证完成后立即关闭，不影响已注入的 MilvusServiceClient Bean。
     * </p>
     *
     * @param testRequest 包含 host 和 port 的测试请求体
     * @return 连接成功返回 true，失败返回错误信息
     */
    @PostMapping("/test-connection")
    @Operation(summary = "测试向量数据库连接", description = "使用传入的 host 和 port 创建临时连接，验证向量数据库连通性")
    public Result<Boolean> testConnection(
            @RequestBody Map<String, Object> testRequest) {
        String host = testRequest.getOrDefault("host", "localhost").toString();
        int port = Integer.parseInt(testRequest.getOrDefault("port", 19530).toString());
        log.info("测试向量数据库连接: host={}, port={}", host, port);

        MilvusServiceClient testClient = null;
        try {
            ConnectParam connectParam = ConnectParam.newBuilder()
                    .withHost(host)
                    .withPort(port)
                    .build();
            testClient = new MilvusServiceClient(connectParam);

            // 使用一个几乎不可能存在的 Collection 名称来验证连通性
            HasCollectionParam hasParam = HasCollectionParam.newBuilder()
                    .withCollectionName("__connection_test__")
                    .build();
            R<Boolean> response = testClient.hasCollection(hasParam);

            if (response.getStatus() == 0 || response.getStatus() == 100) {
                // Milvus 返回 0 (SUCCESS) 或 100 (COLLECTION_NOT_FOUND) 都表示连接成功
                log.info("向量数据库连接测试成功: host={}, port={}, status={}", host, port, response.getStatus());
                return Result.success(true);
            } else {
                log.warn("向量数据库连接测试失败: host={}, port={}, status={}, message={}", host, port, response.getStatus(), response.getMessage());
                return Result.error(500, "连接失败: " + response.getMessage());
            }
        } catch (Exception e) {
            log.error("向量数据库连接测试异常: host={}, port={}, {}", host, port, e.getMessage(), e);
            return Result.error(500, "连接异常: " + e.getMessage());
        } finally {
            if (testClient != null) {
                try {
                    testClient.close();
                } catch (Exception ignored) {
                    // 关闭异常忽略
                }
            }
        }
    }
}