package com.redisai.core.ai;

import com.redisai.core.ai.llm.LlmOptions;
import com.redisai.core.ai.llm.LlmProvider;
import com.redisai.core.ai.llm.LlmProviderFactory;
import com.redisai.core.ai.llm.Message;
import com.redisai.core.collector.MetricsCollector;
import com.redisai.core.config.RedisAiAdvisorProperties;
import com.redisai.core.storage.entity.MetricsSnapshot;
import com.redisai.core.storage.service.StorageService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.connection.DataType;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 内存优化顾问服务。
 * <p>
 * 提供 Redis 内存指标的实时采集、历史趋势查询、大 Key 检测和 AI 驱动的优化报告生成。
 * 核心流程：采集指标 → 获取趋势 → 检测大 Key → 格式化上下文 → 调用 RAG 检索 →
 * 构建 Prompt → 调用 LLM 生成报告。LLM 调用失败时降级返回含原始数据的简单报告。
 * </p>
 */
@Service
public class MemoryAdvisorService {

    private static final Logger log = LoggerFactory.getLogger(MemoryAdvisorService.class);

    private final MetricsCollector metricsCollector;
    private final StorageService storageService;
    private final LlmProviderFactory llmProviderFactory;
    private final RagService ragService;
    private final PromptTemplates promptTemplates;
    private final RedisAiAdvisorProperties advisorProperties;
    private final StringRedisTemplate redisTemplate;

    public MemoryAdvisorService(MetricsCollector metricsCollector,
                                StorageService storageService,
                                LlmProviderFactory llmProviderFactory,
                                RagService ragService,
                                PromptTemplates promptTemplates,
                                RedisAiAdvisorProperties advisorProperties,
                                StringRedisTemplate redisTemplate) {
        this.metricsCollector = metricsCollector;
        this.storageService = storageService;
        this.llmProviderFactory = llmProviderFactory;
        this.ragService = ragService;
        this.promptTemplates = promptTemplates;
        this.advisorProperties = advisorProperties;
        this.redisTemplate = redisTemplate;
    }

    /**
     * 获取当前内存快照（实时采集并持久化）。
     *
     * @param instanceId Redis 实例标识
     * @return 内存快照数据（指标列表）
     */
    public List<MetricsSnapshot> getMemorySnapshot(String instanceId) {
        log.info("获取内存快照: instanceId={}", instanceId);
        return metricsCollector.collectMemoryMetrics(instanceId);
    }

    /**
     * 获取历史内存趋势。
     * <p>
     * 查询指定时间范围内的内存使用量指标，返回按采样时间排序的时序数据。
     * </p>
     *
     * @param instanceId Redis 实例标识
     * @param from       开始时间
     * @param to         结束时间
     * @return 指标时序列表
     */
    public List<MetricsSnapshot> getMemoryTrend(String instanceId, LocalDateTime from, LocalDateTime to) {
        log.info("查询内存趋势: instanceId={}, from={}, to={}", instanceId, from, to);
        // 同时查询三个指标，合并后返回，确保前端双轴图（内存使用量+碎片率）有完整数据
        List<MetricsSnapshot> usedMemory = storageService.getMetricsTrend(instanceId, "memory.used_memory", from, to);
        List<MetricsSnapshot> totalMemory = storageService.getMetricsTrend(instanceId, "memory.total_system_memory", from, to);
        List<MetricsSnapshot> fragRatio = storageService.getMetricsTrend(instanceId, "memory.mem_fragmentation_ratio", from, to);

        List<MetricsSnapshot> merged = new ArrayList<>(usedMemory);
        merged.addAll(totalMemory);
        merged.addAll(fragRatio);

        log.debug("内存趋势查询完成: instanceId={}, usedMemory={}, totalMemory={}, fragRatio={}, merged={}",
                instanceId, usedMemory.size(), totalMemory.size(), fragRatio.size(), merged.size());
        return merged;
    }

    /**
     * 检测大 Key。
     * <p>
     * 使用 SCAN 命令遍历所有 Key，对每个 Key 执行 MEMORY USAGE 获取精确内存占用，
     * 筛选超过 {@code bigKeyThresholdBytes} 的 Key。同时获取 TYPE 和 TTL 信息。
     * 若 SCAN 执行失败则返回空列表并记录警告。
     * </p>
     *
     * @param instanceId Redis 实例标识
     * @return 大 Key 列表（按内存占用降序排列）
     */
    public List<BigKeyInfo> detectBigKeys(String instanceId) {
        long threshold = advisorProperties.getMemoryAdvisor().getBigKeyThresholdBytes();
        log.info("开始检测大 Key: instanceId={}, threshold={} bytes", instanceId, threshold);

        List<BigKeyInfo> bigKeys = new ArrayList<>();
        int scanCount = 0;
        int maxScanCount = 1000; // 限制扫描数量，避免性能问题

        try {
            ScanOptions scanOptions = ScanOptions.scanOptions().count(100).build();
            Cursor<String> cursor = redisTemplate.scan(scanOptions);

            while (cursor.hasNext() && scanCount < maxScanCount) {
                String key = cursor.next();
                scanCount++;

                try {
                    // 获取 Key 类型
                    DataType dataType = redisTemplate.type(key);
                    String type = dataType != null ? dataType.code() : "none";
                    if (type == null || "none".equals(type)) {
                        continue;
                    }

                    // 获取内存占用
                    Long size = redisTemplate.execute((RedisCallback<Long>) connection -> {
                        Object result = connection.execute("MEMORY", "USAGE".getBytes(), key.getBytes());
                        if (result instanceof byte[] bytes) {
                            try {
                                return Long.parseLong(new String(bytes));
                            } catch (NumberFormatException e) {
                                return null;
                            }
                        }
                        return null;
                    });

                    if (size == null || size < threshold) {
                        continue;
                    }

                    // 获取 TTL
                    Long ttl = redisTemplate.getExpire(key);
                    long ttlSeconds = (ttl != null) ? ttl : -1;

                    // 获取元素数量（仅对集合类型）
                    int elements = 1;
                    try {
                        switch (type.toLowerCase()) {
                            case "hash" -> {
                                Long hlen = redisTemplate.opsForHash().size(key);
                                elements = (hlen != null) ? hlen.intValue() : 0;
                            }
                            case "list" -> {
                                Long llen = redisTemplate.opsForList().size(key);
                                elements = (llen != null) ? llen.intValue() : 0;
                            }
                            case "set" -> {
                                Long scard = redisTemplate.opsForSet().size(key);
                                elements = (scard != null) ? scard.intValue() : 0;
                            }
                            case "zset" -> {
                                Long zcard = redisTemplate.opsForZSet().size(key);
                                elements = (zcard != null) ? zcard.intValue() : 0;
                            }
                            default -> elements = 1;
                        }
                    } catch (Exception e) {
                        log.debug("获取 Key 元素数量失败: key={}, type={}, error={}", key, type, e.getMessage());
                    }

                    bigKeys.add(BigKeyInfo.builder()
                            .key(key)
                            .type(type)
                            .sizeBytes(size)
                            .ttl(ttlSeconds)
                            .elements(elements)
                            .build());

                } catch (Exception e) {
                    log.debug("检测 Key 失败，跳过: key={}, error={}", key, e.getMessage());
                }
            }

            // 按内存占用降序排列
            bigKeys.sort((a, b) -> Long.compare(b.getSizeBytes(), a.getSizeBytes()));

        } catch (Exception e) {
            log.warn("大 Key 检测失败: instanceId={}, error={}", instanceId, e.getMessage());
        }

        log.info("大 Key 检测完成: instanceId={}, 扫描 {} 个 Key，发现 {} 个大 Key",
                instanceId, scanCount, bigKeys.size());
        return bigKeys;
    }

    /**
     * 生成 AI 内存优化报告（核心方法）。
     * <p>
     * 综合采集最新指标、近期趋势、大 Key 检测结果和 RAG 知识库，
     * 构建 Prompt 后调用 LLM 生成结构化的 Markdown 优化报告。
     * 若 LLM 调用失败，降级返回包含原始数据的简单报告。
     * </p>
     *
     * @param instanceId Redis 实例标识
     * @return AI 生成的 Markdown 报告文本
     */
    public String generateOptimizationReport(String instanceId) {
        log.info("开始生成内存优化报告: instanceId={}", instanceId);
        StringBuilder rawData = new StringBuilder();

        try {
            // 1. 获取最新指标快照
            List<MetricsSnapshot> snapshots = getMemorySnapshot(instanceId);
            String metricsContext = formatMetricsContext(snapshots);
            rawData.append(metricsContext);

            // 2. 获取近期趋势（最近 7 天）
            LocalDateTime now = LocalDateTime.now();
            LocalDateTime sevenDaysAgo = now.minusDays(7);
            List<MetricsSnapshot> trend = getMemoryTrend(instanceId, sevenDaysAgo, now);
            if (!trend.isEmpty()) {
                rawData.append("\n## 近期内存趋势（7天）\n");
                rawData.append(formatMetricsContext(trend));
            }

            // 3. 检测大 Key
            List<BigKeyInfo> bigKeys = detectBigKeys(instanceId);
            String bigKeysContext = formatBigKeysContext(bigKeys);
            rawData.append(bigKeysContext);

            // 4. RAG 双检索增强：全局知识库 + 内存优化专属知识库
            String globalContext = ragService.retrieveContext("Redis内存优化 碎片率 大Key 内存管理", "redis_knowledge");
            String memoryContext = ragService.retrieveContext("Redis内存优化 碎片率 大Key 内存管理", "redis_memory_knowledge");
            String ragContext = (globalContext + "\n" + memoryContext).trim();
            if (!ragContext.isBlank()) {
                rawData.append("\n## RAG 知识库参考\n").append(ragContext).append("\n");
            }

            // 5. 构建 Prompt
            String systemPrompt = promptTemplates.memoryAdvisorSystemPrompt(rawData.toString());
            if (ragContext != null && !ragContext.isBlank()) {
                systemPrompt += "\n\n## 补充知识库参考\n" + ragContext;
            }

            // 6. 调用 LLM
            LlmProvider llmProvider = llmProviderFactory.getProvider();
            LlmOptions options = LlmOptions.defaultOptions();
            List<Message> messages = List.of(
                    Message.system(systemPrompt),
                    Message.user("请生成内存优化报告")
            );

            String report = llmProvider.chat(messages, options);
            log.info("内存优化报告生成成功: instanceId={}, 长度={} 字符", instanceId, report.length());
            return report;

        } catch (Exception e) {
            log.error("LLM 调用失败，降级返回原始数据报告: instanceId={}, error={}", instanceId, e.getMessage(), e);
            // 降级：返回包含原始数据的简单报告
            return "# Redis 内存优化分析报告（降级模式）\n\n" +
                    "> ⚠️ AI 模型调用失败，以下为原始采集数据，请人工分析。\n" +
                    "> 错误信息：" + e.getMessage() + "\n\n" +
                    rawData.toString();
        }
    }

    /**
     * 将指标快照列表格式化为易读的文本。
     *
     * @param snapshots 指标快照列表
     * @return 格式化后的文本
     */
    String formatMetricsContext(List<MetricsSnapshot> snapshots) {
        if (snapshots == null || snapshots.isEmpty()) {
            return "（无指标数据）\n";
        }

        StringBuilder sb = new StringBuilder();
        // 按实例分组
        String currentInstance = null;
        for (MetricsSnapshot snapshot : snapshots) {
            if (!snapshot.getInstanceId().equals(currentInstance)) {
                currentInstance = snapshot.getInstanceId();
                sb.append("实例: ").append(currentInstance).append("\n");
            }
            sb.append(String.format("  %-40s = %s (采样时间: %s)%n",
                    snapshot.getMetricName(),
                    snapshot.getMetricValue(),
                    snapshot.getSampledAt() != null ? snapshot.getSampledAt().toString() : "N/A"));
        }
        return sb.toString();
    }

    /**
     * 将大 Key 列表格式化为易读的文本。
     *
     * @param bigKeys 大 Key 列表
     * @return 格式化后的文本
     */
    String formatBigKeysContext(List<BigKeyInfo> bigKeys) {
        if (bigKeys == null || bigKeys.isEmpty()) {
            return "\n## 大 Key 检测\n未检测到大 Key（或检测功能未启用）\n";
        }

        StringBuilder sb = new StringBuilder();
        sb.append("\n## 大 Key 检测结果\n");
        sb.append(String.format("| Key | 类型 | 大小 | TTL | 元素数 |%n"));
        sb.append("|-----|------|------|-----|--------|\n");
        for (BigKeyInfo bk : bigKeys) {
            String sizeStr = formatBytes(bk.getSizeBytes());
            String ttlStr = bk.getTtl() == -1 ? "永不过期" : bk.getTtl() + "s";
            sb.append(String.format("| %s | %s | %s | %s | %d |%n",
                    bk.getKey(), bk.getType(), sizeStr, ttlStr, bk.getElements()));
        }
        return sb.toString();
    }

    /**
     * 将字节数格式化为可读的字符串。
     */
    private String formatBytes(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format("%.1f KB", bytes / 1024.0);
        if (bytes < 1024 * 1024 * 1024) return String.format("%.1f MB", bytes / (1024.0 * 1024));
        return String.format("%.1f GB", bytes / (1024.0 * 1024 * 1024));
    }
}