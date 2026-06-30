package com.redisai.core.ai;

import com.redisai.core.ai.llm.LlmOptions;
import com.redisai.core.ai.llm.LlmProvider;
import com.redisai.core.ai.llm.LlmProviderFactory;
import com.redisai.core.ai.llm.Message;
import com.redisai.core.collector.HealthCheckCollector;
import com.redisai.core.collector.MetricsCollector;
import com.redisai.core.collector.SlowlogCollector;
import com.redisai.core.config.RedisAiAdvisorProperties;
import com.redisai.core.storage.entity.DiagnosisEvent;
import com.redisai.core.storage.entity.MetricsSnapshot;
import com.redisai.core.storage.entity.SlowlogRecord;
import com.redisai.core.storage.repository.DiagnosisEventRepository;
import com.redisai.core.storage.service.StorageService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 故障解释器服务。
 * <p>
 * 实现 Redis 实例的健康检查异常检测、AI 根因分析和诊断事件管理。
 * 核心流程：健康检查 → 慢查询采集 → 内存指标采集 → 异常检测 →
 * RAG 检索 → LLM 根因分析 → 持久化诊断事件。
 * 严格遵守"AI 只做顾问，不做决策"原则，只给出分析和建议，不自动执行操作。
 * </p>
 */
@Service
public class FaultDiagnoserService {

    private static final Logger log = LoggerFactory.getLogger(FaultDiagnoserService.class);

    private static final String SEVERITY_INFO = "info";
    private static final String SEVERITY_WARN = "warn";
    private static final String SEVERITY_CRITICAL = "critical";

    /** 热 Key 检测最大扫描 Key 数量 */
    private static final int HOTKEY_SCAN_LIMIT = 1000;

    private final HealthCheckCollector healthCheckCollector;
    private final SlowlogCollector slowlogCollector;
    private final MetricsCollector metricsCollector;
    private final StorageService storageService;
    private final LlmProviderFactory llmProviderFactory;
    private final RagService ragService;
    private final PromptTemplates promptTemplates;
    private final RedisAiAdvisorProperties advisorProperties;
    private final DiagnosisEventRepository diagnosisEventRepository;
    private final ObjectMapper objectMapper;
    private final StringRedisTemplate redisTemplate;

    public FaultDiagnoserService(HealthCheckCollector healthCheckCollector,
                                  SlowlogCollector slowlogCollector,
                                  MetricsCollector metricsCollector,
                                  StorageService storageService,
                                  LlmProviderFactory llmProviderFactory,
                                  RagService ragService,
                                  PromptTemplates promptTemplates,
                                  RedisAiAdvisorProperties advisorProperties,
                                  DiagnosisEventRepository diagnosisEventRepository,
                                  StringRedisTemplate redisTemplate) {
        this.healthCheckCollector = healthCheckCollector;
        this.slowlogCollector = slowlogCollector;
        this.metricsCollector = metricsCollector;
        this.storageService = storageService;
        this.llmProviderFactory = llmProviderFactory;
        this.ragService = ragService;
        this.promptTemplates = promptTemplates;
        this.advisorProperties = advisorProperties;
        this.diagnosisEventRepository = diagnosisEventRepository;
        this.objectMapper = new ObjectMapper();
        this.redisTemplate = redisTemplate;
    }

    /**
     * 执行一次完整的健康检查与故障诊断。
     * <p>
     * 流程：
     * <ol>
     *   <li>调用 HealthCheckCollector 获取健康状态</li>
     *   <li>调用 SlowlogCollector 获取最近慢查询</li>
     *   <li>调用 MetricsCollector 获取当前内存指标</li>
     *   <li>执行异常检测：慢查询突增、复制延迟、高内存、碎片率、持久化失败</li>
     *   <li>对每个异常调用 RAG + LLM 生成根因分析</li>
     *   <li>持久化诊断事件到 diagnosis_events 表</li>
     * </ol>
     * 若 LLM 调用失败，降级为基于阈值的一般性建议。
     * </p>
     *
     * @param instanceId Redis 实例标识
     * @return 诊断事件列表（可能为空，表示无异常）
     */
    public List<DiagnosisEvent> runDiagnosis(String instanceId) {
        RedisAiAdvisorProperties.FaultDiagnoserConfig config = advisorProperties.getFaultDiagnoser();
        if (!config.isEnabled()) {
            log.debug("故障解释器未启用，跳过诊断: instanceId={}", instanceId);
            return Collections.emptyList();
        }

        log.info("开始执行故障诊断: instanceId={}", instanceId);
        List<DiagnosisEvent> events = new ArrayList<>();

        try {
            // 1. 健康检查
            Map<String, Object> healthData = healthCheckCollector.checkHealth(instanceId);
            log.debug("健康检查结果: instanceId={}, overall={}", instanceId, healthData.get("overall"));

            // 2. 慢查询采集
            List<SlowlogRecord> slowlogs = slowlogCollector.collectSlowlogs(instanceId);
            log.debug("慢查询数量: instanceId={}, count={}", instanceId, slowlogs.size());

            // 3. 内存指标采集
            List<MetricsSnapshot> metrics = metricsCollector.collectMemoryMetrics(instanceId);
            log.debug("内存指标数量: instanceId={}, count={}", instanceId, metrics.size());

            // 4. 异常检测
            List<String> anomalies = detectAnomalies(healthData, slowlogs, metrics, instanceId);
            if (anomalies.isEmpty()) {
                log.info("未检测到异常: instanceId={}", instanceId);
                return Collections.emptyList();
            }
            log.info("检测到 {} 个异常: instanceId={}, types={}", anomalies.size(), instanceId, anomalies);

            // 5. 对每个异常生成诊断
            for (String anomalyType : anomalies) {
                try {
                    DiagnosisEvent event = diagnoseAnomaly(instanceId, anomalyType, healthData, slowlogs, metrics);
                    if (event != null) {
                        events.add(event);
                    }
                } catch (Exception e) {
                    log.error("处理异常类型失败: instanceId={}, anomalyType={}, error={}",
                            instanceId, anomalyType, e.getMessage(), e);
                    // 创建降级事件
                    DiagnosisEvent fallbackEvent = createFallbackEvent(instanceId, anomalyType, e.getMessage());
                    events.add(fallbackEvent);
                }
            }

        } catch (Exception e) {
            log.error("故障诊断整体失败: instanceId={}, error={}", instanceId, e.getMessage(), e);
        }

        // 热 Key 检测（独立于异常检测，始终执行）
        try {
            detectHotKeys(instanceId);
        } catch (Exception e) {
            log.warn("热 Key 检测失败，跳过: instanceId={}, error={}", instanceId, e.getMessage());
        }

        log.info("故障诊断完成: instanceId={}, 生成 {} 个诊断事件", instanceId, events.size());
        return events;
    }

    /**
     * 获取最近的诊断事件。
     *
     * @param instanceId Redis 实例标识
     * @param limit      返回条数上限
     * @return 诊断事件列表（按创建时间降序）
     */
    public List<DiagnosisEvent> getRecentEvents(String instanceId, int limit) {
        log.info("查询最近诊断事件: instanceId={}, limit={}", instanceId, limit);
        return diagnosisEventRepository.findByInstanceIdOrderByCreatedAtDesc(
                instanceId, PageRequest.of(0, limit));
    }

    /**
     * 标记诊断事件为已处理。
     *
     * @param eventId   事件 ID
     * @param handledBy 处理人
     */
    public void markEventHandled(Long eventId, String handledBy) {
        log.info("标记诊断事件已处理: eventId={}, handledBy={}", eventId, handledBy);
        storageService.markEventHandled(eventId, handledBy);
    }

    /**
     * 获取未处理事件总数。
     *
     * @return 未处理事件数量
     */
    public long getUnhandledCount() {
        long count = storageService.getUnhandledEventsCount();
        log.debug("未处理诊断事件数: {}", count);
        return count;
    }

    // ==================== 异常检测 ====================

    /**
     * 异常检测核心逻辑。
     * <p>
     * 检测项包括：
     * <ul>
     *   <li>slowlog_spike：慢查询数量突增（与上一次采集对比，增长超过 3 倍）</li>
     *   <li>slow_latency：存在慢查询耗时超过阈值</li>
     *   <li>replication_lag：主从复制延迟超过阈值</li>
     *   <li>high_memory：内存使用率超过警告/严重阈值</li>
     *   <li>fragmentation_warning：碎片率超过阈值</li>
     *   <li>persistence_failure：持久化失败</li>
     * </ul>
     * </p>
     *
     * @param healthData  健康检查结果
     * @param slowlogs    当前慢查询列表
     * @param metrics     当前内存指标
     * @param instanceId  Redis 实例标识
     * @return 检测到的异常类型列表
     */
    List<String> detectAnomalies(Map<String, Object> healthData,
                                  List<SlowlogRecord> slowlogs,
                                  List<MetricsSnapshot> metrics,
                                  String instanceId) {
        List<String> anomalies = new ArrayList<>();
        RedisAiAdvisorProperties.FaultDiagnoserConfig config = advisorProperties.getFaultDiagnoser();

        // 整体状态检查
        String overall = (String) healthData.get("overall");
        if ("unreachable".equals(overall)) {
            anomalies.add("instance_unreachable");
            return anomalies; // 不可达时跳过其他检测
        }

        // 1. 慢查询突增检测
        if (config.isSlowlogAnalysisEnabled() && slowlogs != null && !slowlogs.isEmpty()) {
            int currentCount = slowlogs.size();
            // 获取上一次采集的慢查询（最近 128 条中排除当前这批）
            List<SlowlogRecord> recentSlowlogs = storageService.getRecentSlowlogs(instanceId, 128);
            int recentCount = recentSlowlogs.size();

            if (recentCount > 0 && currentCount > recentCount * 3) {
                anomalies.add("slowlog_spike");
            }

            // 2. 慢查询耗时检查
            for (SlowlogRecord sl : slowlogs) {
                if (sl.getExecutionTimeUs() != null && sl.getExecutionTimeUs() > config.getSlowlogThresholdUs()) {
                    if (!anomalies.contains("slow_latency")) {
                        anomalies.add("slow_latency");
                    }
                    break;
                }
            }
        }

        // 3. 复制延迟检测
        if (config.isReplicationMonitorEnabled() && healthData.containsKey("replicationWarning")) {
            @SuppressWarnings("unchecked")
            Map<String, Object> replWarning = (Map<String, Object>) healthData.get("replicationWarning");
            if (replWarning != null && replWarning.containsKey("lag")) {
                Object lagObj = replWarning.get("lag");
                double lag = 0;
                if (lagObj instanceof Number) {
                    lag = ((Number) lagObj).doubleValue();
                }
                if (lag > config.getReplicationLagWarnSeconds()) {
                    anomalies.add("replication_lag");
                }
            }
        }

        // 4. 持久化失败检测
        if (config.isPersistenceAlertEnabled() && healthData.containsKey("persistenceWarning")) {
            anomalies.add("persistence_failure");
        }

        // 5. 内存使用率 + 碎片率检测
        if (metrics != null && !metrics.isEmpty()) {
            RedisAiAdvisorProperties.MemoryAdvisorConfig memConfig = advisorProperties.getMemoryAdvisor();
            for (MetricsSnapshot snapshot : metrics) {
                String metricName = snapshot.getMetricName();
                double value = snapshot.getMetricValue();

                if ("memory.used_memory_rss_ratio".equals(metricName) && value > 1.0) {
                    // 使用率 = used_memory / maxmemory，通过 used_memory_rss_ratio 近似
                    // 实际应在 metrics 中查找 memory.used_memory / memory.maxmemory
                }
                if ("memory.used_memory".equals(metricName)) {
                    // 检查是否有 maxmemory 做对比
                    double maxmemory = findMetricValue(metrics, "memory.maxmemory");
                    if (maxmemory > 0) {
                        double usagePercent = (value / maxmemory) * 100;
                        if (usagePercent >= memConfig.getMemoryUsageCriticalPercent()) {
                            if (!anomalies.contains("high_memory")) {
                                anomalies.add("high_memory");
                            }
                        } else if (usagePercent >= memConfig.getMemoryUsageWarnPercent()) {
                            if (!anomalies.contains("memory_usage_warn")) {
                                anomalies.add("memory_usage_warn");
                            }
                        }
                    }
                }
                if ("memory.mem_fragmentation_ratio".equals(metricName)
                        && value > memConfig.getFragmentationThreshold()) {
                    anomalies.add("fragmentation_warning");
                }
            }
        }

        return anomalies;
    }

    /**
     * 从指标列表中查找指定指标的值。
     */
    private double findMetricValue(List<MetricsSnapshot> metrics, String metricName) {
        return metrics.stream()
                .filter(m -> metricName.equals(m.getMetricName()))
                .mapToDouble(MetricsSnapshot::getMetricValue)
                .findFirst()
                .orElse(0);
    }

    // ==================== 诊断生成 ====================

    /**
     * 对单个异常类型执行 AI 诊断。
     * <p>
     * 收集相关上下文 → RAG 检索 → 构建 Prompt → LLM 生成诊断 → 持久化事件。
     * LLM 调用失败时返回降级事件。
     * </p>
     */
    private DiagnosisEvent diagnoseAnomaly(String instanceId, String anomalyType,
                                            Map<String, Object> healthData,
                                            List<SlowlogRecord> slowlogs,
                                            List<MetricsSnapshot> metrics) {
        // 1. 格式化故障上下文
        String context = formatFaultContext(anomalyType, healthData, slowlogs, metrics);

        // 2. 确定严重级别
        String severity = determineSeverity(anomalyType, healthData, metrics);

        // 3. RAG 双检索增强：全局知识库 + 故障诊断专属知识库
        String ragQuery = "Redis故障 " + anomalyType.replace("_", " ") + " 根因分析 解决方案";
        String globalContext = ragService.retrieveContext(ragQuery, "redis_knowledge");
        String faultContext = ragService.retrieveContext(ragQuery, "redis_fault_knowledge");
        String ragContext = (globalContext + "\n" + faultContext).trim();

        // 4. 构建 Prompt
        String systemPrompt = promptTemplates.faultDiagnoserSystemPrompt(context);
        if (ragContext != null && !ragContext.isBlank()) {
            systemPrompt += "\n\n## 补充知识库参考\n" + ragContext;
        }

        String aiDiagnosis;
        String suggestion;

        // 5. 调用 LLM
        try {
            LlmProvider llmProvider = llmProviderFactory.getProvider();
            LlmOptions options = LlmOptions.defaultOptions();
            List<Message> messages = List.of(
                    Message.system(systemPrompt),
                    Message.user("请对以下异常进行诊断分析：异常类型 " + anomalyType + "，实例 " + instanceId)
            );

            String llmResponse = llmProvider.chat(messages, options);
            aiDiagnosis = llmResponse;
            suggestion = "（见 AI 诊断报告中的解决建议部分）";
            log.info("AI 诊断生成成功: instanceId={}, anomalyType={}, 长度={}",
                    instanceId, anomalyType, aiDiagnosis.length());

        } catch (Exception e) {
            log.error("LLM 调用失败，使用降级建议: instanceId={}, anomalyType={}, error={}",
                    instanceId, anomalyType, e.getMessage());
            aiDiagnosis = "AI 诊断暂时不可用，错误：" + e.getMessage();
            suggestion = generateFallbackSuggestion(anomalyType);
        }

        // 6. 序列化原始数据
        String rawData = serializeRawData(healthData, slowlogs, metrics, anomalyType);

        // 7. 创建并持久化诊断事件
        DiagnosisEvent event = DiagnosisEvent.builder()
                .instanceId(instanceId)
                .eventType(anomalyType)
                .severity(severity)
                .aiDiagnosis(aiDiagnosis)
                .rawData(rawData)
                .suggestion(suggestion)
                .isHandled(false)
                .build();

        DiagnosisEvent saved = storageService.saveDiagnosisEvent(event);
        log.info("诊断事件已持久化: id={}, anomalyType={}, severity={}", saved.getId(), anomalyType, severity);
        return saved;
    }

    /**
     * 创建 LLM 调用失败时的降级事件。
     */
    private DiagnosisEvent createFallbackEvent(String instanceId, String anomalyType, String errorMsg) {
        String suggestion = generateFallbackSuggestion(anomalyType);
        DiagnosisEvent event = DiagnosisEvent.builder()
                .instanceId(instanceId)
                .eventType(anomalyType)
                .severity(SEVERITY_WARN)
                .aiDiagnosis("AI 诊断不可用，错误：" + errorMsg)
                .rawData("{\"error\": \"" + errorMsg + "\"}")
                .suggestion(suggestion)
                .isHandled(false)
                .build();
        return storageService.saveDiagnosisEvent(event);
    }

    /**
     * 根据异常类型判断严重级别。
     */
    String determineSeverity(String anomalyType, Map<String, Object> healthData, List<MetricsSnapshot> metrics) {
        return switch (anomalyType) {
            case "instance_unreachable", "persistence_failure" -> SEVERITY_CRITICAL;
            case "high_memory" -> {
                // 如果超过严重阈值则为 critical
                double maxmemory = findMetricValue(metrics, "memory.maxmemory");
                double used = findMetricValue(metrics, "memory.used_memory");
                if (maxmemory > 0) {
                    double usagePercent = (used / maxmemory) * 100;
                    yield usagePercent >= advisorProperties.getMemoryAdvisor().getMemoryUsageCriticalPercent()
                            ? SEVERITY_CRITICAL : SEVERITY_WARN;
                }
                yield SEVERITY_WARN;
            }
            case "replication_lag", "slowlog_spike" -> SEVERITY_WARN;
            case "fragmentation_warning", "memory_usage_warn", "slow_latency" -> SEVERITY_WARN;
            default -> SEVERITY_INFO;
        };
    }

    /**
     * 将故障上下文格式化为可读文本。
     */
    String formatFaultContext(String anomalyType, Map<String, Object> healthData,
                               List<SlowlogRecord> slowlogs, List<MetricsSnapshot> metrics) {
        StringBuilder sb = new StringBuilder();
        sb.append("## 异常类型\n").append(anomalyType).append("\n\n");

        // 健康检查数据
        sb.append("## 健康检查状态\n");
        healthData.forEach((key, value) -> {
            if (value != null) {
                sb.append("- ").append(key).append(": ").append(value).append("\n");
            }
        });

        // 慢查询数据
        if (slowlogs != null && !slowlogs.isEmpty()) {
            sb.append("\n## 慢查询记录（最近 ").append(slowlogs.size()).append(" 条）\n");
            for (SlowlogRecord sl : slowlogs) {
                sb.append(String.format("- [%s] 耗时 %d us | 命令: %s | 客户端: %s%n",
                        sl.getLoggedAt(), sl.getExecutionTimeUs(), sl.getCommand(), sl.getClientIp()));
            }
        }

        // 内存指标
        if (metrics != null && !metrics.isEmpty()) {
            sb.append("\n## 内存指标\n");
            for (MetricsSnapshot m : metrics) {
                sb.append(String.format("- %s = %s%n", m.getMetricName(), m.getMetricValue()));
            }
        }

        return sb.toString();
    }

    /**
     * 生成降级建议（基于异常类型的通用阈值建议）。
     */
    String generateFallbackSuggestion(String anomalyType) {
        return switch (anomalyType) {
            case "high_memory" -> "内存使用率过高，建议：1) 检查大 Key 并考虑拆分或删除；2) 设置合理的 maxmemory 和淘汰策略；3) 评估是否需要扩容。⚠️ 需人工确认";
            case "memory_usage_warn" -> "内存使用率偏高，建议：1) 关注内存增长趋势；2) 检查是否有 Key 过期策略配置；3) 评估扩容时机。";
            case "fragmentation_warning" -> "内存碎片率过高，建议：1) 如使用 Redis 4.0+，可启用主动碎片整理（activedefrag）；2) 评估是否需要重启实例进行碎片整理。⚠️ 需人工确认";
            case "slowlog_spike" -> "慢查询数量突增，建议：1) 检查是否有批量操作或大 Key 操作；2) 分析慢查询命令类型，优化相关业务代码；3) 考虑使用 Pipeline 减少网络开销。";
            case "slow_latency" -> "检测到慢查询，建议：1) 分析慢查询命令，评估是否需要优化；2) 检查 CPU 和内存使用情况；3) 考虑使用 Redis Cluster 分散负载。";
            case "replication_lag" -> "主从复制延迟过高，建议：1) 检查网络带宽和延迟；2) 检查从节点负载；3) 评估是否需要优化 repl-backlog-size。⚠️ 需人工确认";
            case "persistence_failure" -> "持久化失败，建议：1) 检查磁盘空间和权限；2) 检查 RDB/AOF 配置；3) 查看 Redis 日志了解详细错误。⚠️ 需人工确认";
            case "instance_unreachable" -> "Redis 实例不可达，建议：1) 检查 Redis 进程是否运行；2) 检查网络连通性和防火墙规则；3) 检查 Redis 绑定的 IP 和端口。⚠️ 需人工确认";
            default -> "建议人工检查相关指标和日志，确认异常原因。";
        };
    }

    /**
     * 序列化原始数据为 JSON 字符串。
     */
    private String serializeRawData(Map<String, Object> healthData,
                                     List<SlowlogRecord> slowlogs,
                                     List<MetricsSnapshot> metrics,
                                     String anomalyType) {
        try {
            Map<String, Object> raw = new LinkedHashMap<>();
            raw.put("anomalyType", anomalyType);
            raw.put("healthData", healthData);
            raw.put("slowlogCount", slowlogs != null ? slowlogs.size() : 0);
            raw.put("metricsCount", metrics != null ? metrics.size() : 0);
            return objectMapper.writeValueAsString(raw);
        } catch (Exception e) {
            log.warn("序列化原始数据失败: {}", e.getMessage());
            return "{}";
        }
    }

    // ==================== 热 Key 检测 ====================

    /**
     * 通过 SCAN 抽样 + OBJECT IDLETIME 检测热 Key。
     * <p>
     * 使用 SCAN 命令遍历 Redis Key（上限 {@link #HOTKEY_SCAN_LIMIT} 个），
     * 对每个 Key 执行 OBJECT IDLETIME 获取空闲时间。
     * 空闲时间越短表示访问越频繁，按空闲时间升序取 Top 10 作为热 Key。
     * 检测结果生成诊断事件写入 {@code diagnosis_events} 表。
     * </p>
     * <p>
     * 如果 Redis 不支持 OBJECT IDLETIME（如旧版本），单 Key 失败仅记录 debug 日志，
     * 不影响整体检测流程。
     * </p>
     *
     * @param instanceId Redis 实例标识
     */
    private void detectHotKeys(String instanceId) {
        log.info("开始热 Key 检测: instanceId={}, scanLimit={}", instanceId, HOTKEY_SCAN_LIMIT);

        List<Map.Entry<String, Long>> hotKeyCandidates = new ArrayList<>();
        int[] scannedCount = new int[1];

        try {
            redisTemplate.execute((RedisCallback<Void>) connection -> {
                try (Cursor<byte[]> cursor = connection.scan(
                        ScanOptions.scanOptions().count(100).build())) {
                    while (cursor.hasNext() && scannedCount[0] < HOTKEY_SCAN_LIMIT) {
                        byte[] keyBytes = cursor.next();
                        String key = new String(keyBytes);
                        scannedCount[0]++;

                        try {
                            Object idleResult = connection.execute("OBJECT", "IDLETIME".getBytes(), keyBytes);
                            Long idleTime = null;
                            if (idleResult instanceof byte[] bytes) {
                                try {
                                    idleTime = Long.parseLong(new String(bytes));
                                } catch (NumberFormatException ignored) {
                                    // ignore
                                }
                            } else if (idleResult instanceof Number num) {
                                idleTime = num.longValue();
                            }
                            if (idleTime != null) {
                                hotKeyCandidates.add(Map.entry(key, idleTime));
                            }
                        } catch (Exception e) {
                            log.debug("OBJECT IDLETIME 失败，跳过: key={}, error={}", key, e.getMessage());
                        }
                    }
                }
                return null;
            });
        } catch (Exception e) {
            log.warn("热 Key 检测 SCAN 失败: instanceId={}, error={}", instanceId, e.getMessage());
            return;
        }

        if (hotKeyCandidates.isEmpty()) {
            log.info("热 Key 检测完成，未找到有效 Key: instanceId={}, scanned={}", instanceId, scannedCount[0]);
            return;
        }

        // 按空闲时间升序排序（越小越热）
        hotKeyCandidates.sort(Map.Entry.comparingByValue());

        // 取 Top 10
        List<Map.Entry<String, Long>> topHotKeys = hotKeyCandidates.size() > 10
                ? hotKeyCandidates.subList(0, 10)
                : hotKeyCandidates;

        // 构建 rawData JSON
        StringBuilder hotKeysJson = new StringBuilder("[");
        for (int i = 0; i < topHotKeys.size(); i++) {
            if (i > 0) hotKeysJson.append(",");
            Map.Entry<String, Long> entry = topHotKeys.get(i);
            hotKeysJson.append(String.format("{\"key\":\"%s\",\"idleTime\":%d}",
                    escapeJson(entry.getKey()), entry.getValue()));
        }
        hotKeysJson.append("]");

        String rawData = String.format(
                "{\"hotKeys\":%s,\"totalScanned\":%d,\"timestamp\":\"%s\"}",
                hotKeysJson.toString(), scannedCount[0], LocalDateTime.now().toString());

        // 构建 aiDiagnosis
        StringBuilder diagnosis = new StringBuilder();
        diagnosis.append("检测到 ").append(topHotKeys.size())
                .append(" 个潜在热 Key（按访问频率排序，空闲时间越短越热）：\n\n");
        for (int i = 0; i < topHotKeys.size(); i++) {
            Map.Entry<String, Long> entry = topHotKeys.get(i);
            diagnosis.append(String.format("%d. **%s** — 空闲时间: %d 秒\n",
                    i + 1, entry.getKey(), entry.getValue()));
        }
        diagnosis.append("\n> 共扫描 ").append(scannedCount[0])
                .append(" 个 Key，以上为访问最频繁的 Key。");

        // 创建诊断事件
        DiagnosisEvent event = DiagnosisEvent.builder()
                .instanceId(instanceId)
                .eventType("hotkey_detected")
                .severity(SEVERITY_INFO)
                .aiDiagnosis(diagnosis.toString())
                .rawData(rawData)
                .suggestion("热 Key 可能导致负载不均衡。建议：1) 考虑将热 Key 拆分到多个 Key；"
                        + "2) 使用本地缓存减少对 Redis 的访问压力；"
                        + "3) 如果使用 Redis Cluster，评估是否需要调整 Key 分布。")
                .isHandled(false)
                .build();

        storageService.saveDiagnosisEvent(event);
        log.info("热 Key 检测完成: instanceId={}, scanned={}, hotKeys={}",
                instanceId, scannedCount[0], topHotKeys.size());
    }

    /**
     * 对 JSON 字符串值进行转义。
     */
    private String escapeJson(String value) {
        if (value == null) return "";
        return value.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                .replace("\t", "\\t");
    }
}