package com.redisai.core.collector;

import com.redisai.core.config.RedisAiAdvisorProperties;
import com.redisai.core.storage.entity.MetricsSnapshot;
import com.redisai.core.storage.service.StorageService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Redis 内存指标采集器。
 * <p>
 * 通过 {@code INFO MEMORY} 和 {@code MEMORY STATS} 命令采集 Redis 实例的内存相关指标，
 * 解析后批量保存到 {@code redis_metrics_snapshot} 表，并检测是否触发告警阈值。
 * 本组件设计为被动调用，由上层定时任务触发。
 * </p>
 */
@Component
public class MetricsCollector {

    private static final Logger log = LoggerFactory.getLogger(MetricsCollector.class);

    private final RedisAiAdvisorProperties advisorProperties;
    private final StorageService storageService;
    private final StringRedisTemplate redisTemplate;

    public MetricsCollector(RedisAiAdvisorProperties advisorProperties,
                            StorageService storageService,
                            StringRedisTemplate redisTemplate) {
        this.advisorProperties = advisorProperties;
        this.storageService = storageService;
        this.redisTemplate = redisTemplate;
    }

    /**
     * 采集指定 Redis 实例的内存指标。
     * <p>
     * 执行 {@code INFO MEMORY} 获取基础内存信息，若 Redis 版本支持（4.0+），
     * 额外执行 {@code MEMORY STATS} 获取详细统计。配置了 {@code memoryDoctorEnabled}
     * 时也会执行 {@code MEMORY DOCTOR}（但结果仅记录日志，不写入指标表）。
     * 采集完成后进行阈值检测，若触发告警则记录警告日志。
     * </p>
     *
     * @param instanceId Redis 实例标识
     * @return 采集到的指标快照列表
     */
    public List<MetricsSnapshot> collectMemoryMetrics(String instanceId) {
        RedisAiAdvisorProperties.MemoryAdvisorConfig config = advisorProperties.getMemoryAdvisor();
        if (!config.isEnabled()) {
            log.debug("内存优化顾问未启用，跳过指标采集: instanceId={}", instanceId);
            return List.of();
        }

        log.info("开始采集 Redis 内存指标: instanceId={}", instanceId);
        List<MetricsSnapshot> snapshots = new ArrayList<>();
        LocalDateTime now = LocalDateTime.now();

        try {
            // 1. 执行 INFO MEMORY
            String infoMemory = redisTemplate.execute((RedisCallback<String>) connection -> {
                Object result = connection.execute("INFO", "MEMORY".getBytes());
                return result instanceof byte[] bytes ? new String(bytes) : String.valueOf(result);
            });

            if (infoMemory != null) {
                Map<String, String> memoryInfo = parseInfoResponse(infoMemory);
                for (Map.Entry<String, String> entry : memoryInfo.entrySet()) {
                    snapshots.add(createSnapshot(instanceId, "memory." + entry.getKey(), entry.getValue(), now));
                }
                log.debug("INFO MEMORY 解析完成，提取 {} 条指标", memoryInfo.size());
            }

            // 2. 执行 MEMORY STATS（Redis 4.0+）
            try {
                String memoryStats = redisTemplate.execute((RedisCallback<String>) connection -> {
                    Object result = connection.execute("MEMORY", "STATS".getBytes());
                    return result instanceof byte[] bytes ? new String(bytes) : null;
                });
                if (memoryStats != null) {
                    Map<String, String> stats = parseInfoResponse(memoryStats);
                    for (Map.Entry<String, String> entry : stats.entrySet()) {
                        snapshots.add(createSnapshot(instanceId, "memory.stats." + entry.getKey(), entry.getValue(), now));
                    }
                    log.debug("MEMORY STATS 解析完成，提取 {} 条指标", stats.size());
                }
            } catch (Exception e) {
                log.debug("MEMORY STATS 命令不可用（可能 Redis 版本 < 4.0）: {}", e.getMessage());
            }

            // 3. 可选执行 MEMORY DOCTOR
            if (config.isMemoryDoctorEnabled()) {
                try {
                    String memoryDoctor = redisTemplate.execute((RedisCallback<String>) connection -> {
                        Object result = connection.execute("MEMORY", "DOCTOR".getBytes());
                        return result instanceof byte[] bytes ? new String(bytes) : null;
                    });
                    if (memoryDoctor != null) {
                        log.debug("MEMORY DOCTOR 输出:\n{}", memoryDoctor);
                        snapshots.add(createSnapshot(instanceId, "memory.doctor", "1", now));
                    }
                } catch (Exception e) {
                    log.debug("MEMORY DOCTOR 命令不可用（可能 Redis 版本 < 4.0）: {}", e.getMessage());
                }
            }

            // 4. 批量保存
            if (!snapshots.isEmpty()) {
                storageService.saveMetricsSnapshots(snapshots);
                log.info("采集完成: instanceId={}, 指标数={}", instanceId, snapshots.size());
            }

            // 5. 阈值检测
            checkThresholds(snapshots, config);

        } catch (Exception e) {
            log.error("采集 Redis 内存指标失败: instanceId={}, error={}", instanceId, e.getMessage(), e);
        }

        return snapshots;
    }

    /**
     * 采集指定 Redis 实例的客户端连接指标。
     * <p>
     * 执行 {@code INFO CLIENTS} 获取客户端连接相关指标，
     * 提取 connected_clients、blocked_clients 等关键字段。
     * 本方法仅采集并返回数据，不负责持久化存储。
     * </p>
     *
     * @param instanceId Redis 实例标识
     * @return 客户端连接指标 Map，键名以 {@code clients.} 为前缀
     */
    public Map<String, Double> collectClientMetrics(String instanceId) {
        log.info("开始采集 Redis 客户端连接指标: instanceId={}", instanceId);
        Map<String, Double> metrics = new LinkedHashMap<>();

        try {
            String infoClients = redisTemplate.execute((RedisCallback<String>) connection -> {
                Object result = connection.execute("INFO", "CLIENTS".getBytes());
                return result instanceof byte[] bytes ? new String(bytes) : String.valueOf(result);
            });

            if (infoClients != null) {
                Map<String, String> clientInfo = parseInfoResponse(infoClients);

                String[] keys = {
                        "connected_clients", "blocked_clients", "maxclients",
                        "client_recent_max_input_buffer", "client_recent_max_output_buffer"
                };

                for (String key : keys) {
                    String value = clientInfo.get(key);
                    if (value != null) {
                        metrics.put("clients." + key, parseDouble(value));
                    }
                }

                log.info("客户端连接指标采集完成: instanceId={}, connected_clients={}, 指标数={}",
                        instanceId, metrics.get("clients.connected_clients"), metrics.size());
            }
        } catch (Exception e) {
            log.warn("采集客户端连接指标失败: instanceId={}, error={}", instanceId, e.getMessage());
        }

        return metrics;
    }

    /**
     * 解析 INFO 命令返回的 key:value 格式文本。
     * <p>
     * 跳过以 # 开头的注释行和空行，将 key:value 行解析为 Map。
     * 若某行格式异常则跳过并记录警告。
     * </p>
     *
     * @param infoText INFO 命令返回的原始文本
     * @return 解析后的 key-value 映射
     */
    Map<String, String> parseInfoResponse(String infoText) {
        Map<String, String> result = new HashMap<>();
        if (infoText == null || infoText.isBlank()) {
            return result;
        }

        for (String line : infoText.split("\r?\n")) {
            line = line.trim();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            int colonIndex = line.indexOf(':');
            if (colonIndex < 0) {
                log.warn("INFO 行格式异常，跳过: {}", line);
                continue;
            }
            String key = line.substring(0, colonIndex).trim();
            String value = line.substring(colonIndex + 1).trim();
            result.put(key, value);
        }
        return result;
    }

    /**
     * 创建单条指标快照对象。
     */
    private MetricsSnapshot createSnapshot(String instanceId, String metricName, String valueStr, LocalDateTime now) {
        Double value = parseDouble(valueStr);
        return MetricsSnapshot.builder()
                .instanceId(instanceId)
                .metricName(metricName)
                .metricValue(value)
                .sampledAt(now)
                .build();
    }

    /**
     * 将字符串解析为 Double，解析失败时返回 0.0。
     */
    private Double parseDouble(String value) {
        try {
            return Double.parseDouble(value);
        } catch (NumberFormatException e) {
            return 0.0;
        }
    }

    /**
     * 检测采集到的指标是否触发告警阈值。
     * <p>
     * 当前仅记录警告日志，后续由故障解释器（FaultDiagnoserService）统一处理告警。
     * </p>
     *
     * @param snapshots 本次采集的指标快照列表
     * @param config    内存优化顾问配置
     */
    void checkThresholds(List<MetricsSnapshot> snapshots, RedisAiAdvisorProperties.MemoryAdvisorConfig config) {
        for (MetricsSnapshot snapshot : snapshots) {
            String metricName = snapshot.getMetricName();

            // 内存使用率告警
            if (metricName.equals("memory.used_memory_ratio") || metricName.contains("used_memory")) {
                // used_memory_ratio 在 INFO MEMORY 中可能为百分比浮点数
                if (metricName.equals("memory.used_memory_ratio") && snapshot.getMetricValue() != null) {
                    double percent = snapshot.getMetricValue();
                    if (percent >= config.getMemoryUsageCriticalPercent()) {
                        log.warn("严重告警: 内存使用率达到 {}%，超过临界阈值 {}%",
                                String.format("%.1f", percent), config.getMemoryUsageCriticalPercent());
                    } else if (percent >= config.getMemoryUsageWarnPercent()) {
                        log.warn("警告: 内存使用率达到 {}%，超过告警阈值 {}%",
                                String.format("%.1f", percent), config.getMemoryUsageWarnPercent());
                    }
                }
            }

            // 碎片率告警
            if (config.isFragmentationAlertEnabled() && "memory.mem_fragmentation_ratio".equals(metricName)) {
                if (snapshot.getMetricValue() != null && snapshot.getMetricValue() > config.getFragmentationThreshold()) {
                    log.warn("碎片率告警: 当前碎片率 {}，超过阈值 {}",
                            String.format("%.2f", snapshot.getMetricValue()), config.getFragmentationThreshold());
                }
            }
        }
    }
}