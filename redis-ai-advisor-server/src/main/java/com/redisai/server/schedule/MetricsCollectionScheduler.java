package com.redisai.server.schedule;

import com.redisai.core.collector.HealthCheckCollector;
import com.redisai.core.collector.MetricsCollector;
import com.redisai.core.collector.SlowlogCollector;
import com.redisai.core.storage.entity.MetricsSnapshot;
import com.redisai.core.storage.entity.MonitorMetricEntity;
import com.redisai.core.storage.repository.MonitorMetricRepository;
import com.redisai.core.storage.service.StorageService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 指标定时采集调度器。
 * <p>
 * 每分钟执行一次 Redis 指标采集，将结果同时写入：
 * <ul>
 *   <li>{@code redis_metrics_snapshot} — 历史快照表（用于绘制趋势图）</li>
 *   <li>{@code redis_monitor_metrics} — 实时指标表（用于仪表板高频查询）</li>
 * </ul>
 * 不调用 AI 诊断，仅负责数据采集与存储。
 * </p>
 */
@Component
public class MetricsCollectionScheduler {

    private static final Logger log = LoggerFactory.getLogger(MetricsCollectionScheduler.class);

    private static final String DEFAULT_INSTANCE = "default";

    private final MetricsCollector metricsCollector;
    private final HealthCheckCollector healthCheckCollector;
    private final SlowlogCollector slowlogCollector;
    private final StorageService storageService;
    private final MonitorMetricRepository monitorMetricRepo;

    public MetricsCollectionScheduler(MetricsCollector metricsCollector,
                                      HealthCheckCollector healthCheckCollector,
                                      SlowlogCollector slowlogCollector,
                                      StorageService storageService,
                                      MonitorMetricRepository monitorMetricRepo) {
        this.metricsCollector = metricsCollector;
        this.healthCheckCollector = healthCheckCollector;
        this.slowlogCollector = slowlogCollector;
        this.storageService = storageService;
        this.monitorMetricRepo = monitorMetricRepo;
    }

    /**
     * 每分钟执行一次指标采集与存储。
     * <p>
     * 采集内容包括：内存指标、客户端连接指标、健康检查结果、慢查询记录。
     * 历史快照通过 {@link StorageService#saveMetricsSnapshots} 存入快照表，
     * 实时指标通过 {@link MonitorMetricRepository#saveAll} 存入实时指标表（幂等覆盖）。
     * 不调用 AI 诊断。
     * </p>
     */
    @Scheduled(cron = "0 * * * * *")
    public void collectAndStoreMetrics() {
        log.debug("定时采集任务开始");

        try {
            // 1. 采集内存指标
            List<MetricsSnapshot> memorySnapshots = metricsCollector.collectMemoryMetrics(DEFAULT_INSTANCE);

            // 2. 采集健康检查
            Map<String, Object> healthData = healthCheckCollector.checkHealth(DEFAULT_INSTANCE);

            // 3. 采集慢查询
            var slowlogRecords = slowlogCollector.collectSlowlogs(DEFAULT_INSTANCE);

            // 4. 采集客户端连接指标
            Map<String, Double> clientMetrics = metricsCollector.collectClientMetrics(DEFAULT_INSTANCE);
            List<MetricsSnapshot> clientSnapshots = new ArrayList<>();
            LocalDateTime now = LocalDateTime.now();
            for (Map.Entry<String, Double> entry : clientMetrics.entrySet()) {
                clientSnapshots.add(MetricsSnapshot.builder()
                        .instanceId(DEFAULT_INSTANCE)
                        .metricName(entry.getKey())
                        .metricValue(entry.getValue())
                        .sampledAt(now)
                        .build());
            }
            if (!clientSnapshots.isEmpty()) {
                storageService.saveMetricsSnapshots(clientSnapshots);
            }

            // 5. 将内存指标写入实时指标表
            List<MonitorMetricEntity> realtimeMetrics = new ArrayList<>();

            for (MetricsSnapshot snapshot : memorySnapshots) {
                realtimeMetrics.add(MonitorMetricEntity.builder()
                        .instanceId(DEFAULT_INSTANCE)
                        .metricName(snapshot.getMetricName())
                        .metricValue(snapshot.getMetricValue())
                        .tags(snapshot.getTags())
                        .build());
            }

            // 6. 将客户端连接指标写入实时指标表
            for (Map.Entry<String, Double> entry : clientMetrics.entrySet()) {
                realtimeMetrics.add(MonitorMetricEntity.builder()
                        .instanceId(DEFAULT_INSTANCE)
                        .metricName(entry.getKey())
                        .metricValue(entry.getValue())
                        .build());
            }

            // 7. 将健康检查结果中的关键指标写入实时指标表
            if (healthData != null) {
                // 连通性状态（1=在线，0=离线）
                String ping = (String) healthData.getOrDefault("ping", "fail");
                realtimeMetrics.add(MonitorMetricEntity.builder()
                        .instanceId(DEFAULT_INSTANCE)
                        .metricName("health.ping")
                        .metricValue("ok".equals(ping) ? 1.0 : 0.0)
                        .build());

                // 复制延迟（秒）
                if (healthData.containsKey("replicationLagSeconds")) {
                    Object lag = healthData.get("replicationLagSeconds");
                    double lagValue = lag instanceof Number ? ((Number) lag).doubleValue() : 0.0;
                    realtimeMetrics.add(MonitorMetricEntity.builder()
                            .instanceId(DEFAULT_INSTANCE)
                            .metricName("replication.lag_seconds")
                            .metricValue(lagValue)
                            .build());
                }

                // 持久化状态（1=正常，0=异常）
                if (healthData.containsKey("persistenceWarning")) {
                    realtimeMetrics.add(MonitorMetricEntity.builder()
                            .instanceId(DEFAULT_INSTANCE)
                            .metricName("persistence.status")
                            .metricValue(0.0)
                            .build());
                } else {
                    realtimeMetrics.add(MonitorMetricEntity.builder()
                            .instanceId(DEFAULT_INSTANCE)
                            .metricName("persistence.status")
                            .metricValue(1.0)
                            .build());
                }

                // 命令统计
                if (healthData.containsKey("instantaneousOpsPerSec")) {
                    String ops = String.valueOf(healthData.get("instantaneousOpsPerSec"));
                    realtimeMetrics.add(MonitorMetricEntity.builder()
                            .instanceId(DEFAULT_INSTANCE)
                            .metricName("stats.instantaneous_ops_per_sec")
                            .metricValue(parseDouble(ops))
                            .build());
                }
            }

            // 8. 慢查询数量作为指标写入
            realtimeMetrics.add(MonitorMetricEntity.builder()
                    .instanceId(DEFAULT_INSTANCE)
                    .metricName("slowlog.count")
                    .metricValue((double) slowlogRecords.size())
                    .build());

            // 9. 批量写入实时指标表（幂等覆盖）
            if (!realtimeMetrics.isEmpty()) {
                monitorMetricRepo.saveAll(realtimeMetrics);
                log.debug("实时指标已更新: {} 条", realtimeMetrics.size());
            }

            log.debug("定时采集任务完成: memoryMetrics={}, slowlogCount={}, realtimeMetrics={}",
                    memorySnapshots.size(), slowlogRecords.size(), realtimeMetrics.size());

        } catch (Exception e) {
            log.error("定时采集任务执行失败: {}", e.getMessage(), e);
        }
    }

    /**
     * 将字符串安全解析为 Double，解析失败时返回 0.0。
     */
    private double parseDouble(String value) {
        try {
            return Double.parseDouble(value);
        } catch (NumberFormatException e) {
            return 0.0;
        }
    }
}