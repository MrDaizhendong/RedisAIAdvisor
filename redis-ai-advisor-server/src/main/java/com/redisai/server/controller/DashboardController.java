package com.redisai.server.controller;

import com.redisai.core.storage.entity.DiagnosisEvent;
import com.redisai.core.storage.entity.MetricsSnapshot;
import com.redisai.core.storage.entity.MonitorMetricEntity;
import com.redisai.core.storage.repository.DiagnosisEventRepository;
import com.redisai.core.storage.repository.MetricsSnapshotRepository;
import com.redisai.core.storage.repository.MonitorMetricRepository;
import com.redisai.core.storage.service.StorageService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 仪表板总览控制器。
 * <p>
 * 提供实例总览数据聚合查询，包括实例数、总内存、总 Key 数、
 * 健康评分和未处理事件数等摘要信息。
 * </p>
 */
@RestController
@RequestMapping("/api/redis-ai/dashboard")
@Tag(name = "dashboard", description = "仪表板总览 API")
public class DashboardController {

    private static final Logger log = LoggerFactory.getLogger(DashboardController.class);

    private final StorageService storageService;
    private final MetricsSnapshotRepository metricsSnapshotRepo;
    private final DiagnosisEventRepository diagnosisEventRepo;
    private final MonitorMetricRepository monitorMetricRepo;

    public DashboardController(StorageService storageService,
                               MetricsSnapshotRepository metricsSnapshotRepo,
                               DiagnosisEventRepository diagnosisEventRepo,
                               MonitorMetricRepository monitorMetricRepo) {
        this.storageService = storageService;
        this.metricsSnapshotRepo = metricsSnapshotRepo;
        this.diagnosisEventRepo = diagnosisEventRepo;
        this.monitorMetricRepo = monitorMetricRepo;
    }

    /**
     * 获取仪表板总览数据。
     * <p>
     * 聚合最近 24 小时内的指标快照和诊断事件统计，
     * 返回实例数、总内存、总 Key 数、健康评分、未处理事件数等摘要信息。
     * </p>
     *
     * @return 仪表板总览数据
     */
    @GetMapping("/overview")
    @Operation(summary = "获取仪表板总览", description = "返回实例数、总内存、总 Key 数、健康评分、未处理事件数等摘要信息")
    public Result<Map<String, Object>> getOverview() {
        log.info("获取仪表板总览");
        Map<String, Object> overview = new HashMap<>();

        try {
            // 查询最近 24 小时内的指标快照
            LocalDateTime since = LocalDateTime.now().minusHours(24);
            List<MetricsSnapshot> recentMetrics = metricsSnapshotRepo.findByInstanceIdAndSampledAtAfter("default", since);

            // 统计实例数（去重）
            long instanceCount = recentMetrics.stream()
                    .map(MetricsSnapshot::getInstanceId)
                    .distinct()
                    .count();

            // 计算总内存（取最近一次 used_memory 值）
            double totalMemory = recentMetrics.stream()
                    .filter(m -> "memory.used_memory".equals(m.getMetricName()))
                    .mapToDouble(MetricsSnapshot::getMetricValue)
                    .max()
                    .orElse(0);

            // 计算总 Key 数（取最近一次 total_keys 值）
            double totalKeys = recentMetrics.stream()
                    .filter(m -> "keyspace.total_keys".equals(m.getMetricName()))
                    .mapToDouble(MetricsSnapshot::getMetricValue)
                    .max()
                    .orElse(0);

            // 计算健康评分（基于内存使用率、碎片率等）
            double healthScore = calculateHealthScore(recentMetrics);

            // 未处理诊断事件数
            long unhandledEvents = storageService.getUnhandledEventsCount();

            overview.put("instanceCount", instanceCount);
            overview.put("totalMemory", totalMemory);
            overview.put("totalMemoryFormatted", formatBytes((long) totalMemory));
            overview.put("totalKeys", (long) totalKeys);
            overview.put("healthScore", Math.round(healthScore * 100.0) / 100.0);
            overview.put("unhandledEvents", unhandledEvents);

            // 最近诊断事件摘要
            List<DiagnosisEvent> recentEvents = diagnosisEventRepo
                    .findByInstanceIdOrderByCreatedAtDesc("default", PageRequest.of(0, 5));
            overview.put("recentEvents", recentEvents.stream()
                    .map(e -> Map.of(
                            "id", e.getId(),
                            "eventType", e.getEventType() != null ? e.getEventType() : "",
                            "severity", e.getSeverity() != null ? e.getSeverity() : "info",
                            "aiDiagnosis", e.getAiDiagnosis() != null
                                    ? e.getAiDiagnosis().substring(0, Math.min(100, e.getAiDiagnosis().length())) + "..."
                                    : "",
                            "createdAt", e.getCreatedAt() != null ? e.getCreatedAt().toString() : ""
                    ))
                    .toList());

            log.info("仪表板总览获取成功: instances={}, healthScore={}", instanceCount, healthScore);
            return Result.success(overview);

        } catch (Exception e) {
            log.error("获取仪表板总览失败: {}", e.getMessage(), e);
            return Result.error(500, "获取仪表板总览失败: " + e.getMessage());
        }
    }

    /**
     * 获取 Redis 实例实时指标数据。
     * <p>
     * 从 {@code redis_monitor_metrics} 表查询所有实时指标，
     * 转换为键值对 Map 返回，供前端仪表板动态展示。
     * 键为指标名称，值为指标数值。
     * </p>
     *
     * @return 实时指标键值对 Map
     */
    @GetMapping("/realtime")
    @Operation(summary = "获取实时指标", description = "返回 Redis 实例所有实时监控指标的最新值（键值对格式）")
    public Result<Map<String, Object>> getRealtimeMetrics() {
        log.debug("获取实时指标");
        Map<String, Object> result = new HashMap<>();

        try {
            List<MonitorMetricEntity> metrics = monitorMetricRepo.findByInstanceId("default");

            Map<String, Double> metricsMap = new HashMap<>();
            for (MonitorMetricEntity metric : metrics) {
                metricsMap.put(metric.getMetricName(), metric.getMetricValue());
            }

            result.put("instanceId", "default");
            result.put("metrics", metricsMap);
            result.put("metricCount", metrics.size());
            result.put("timestamp", LocalDateTime.now().toString());

            log.debug("实时指标获取成功: {} 条", metrics.size());
            return Result.success(result);

        } catch (Exception e) {
            log.error("获取实时指标失败: {}", e.getMessage(), e);
            return Result.error(500, "获取实时指标失败: " + e.getMessage());
        }
    }

    /**
     * 计算健康评分（0-100 分）。
     * <p>
     * 基于内存使用率扣分，使用率超过 80% 扣 20 分，超过 95% 扣 40 分；
     * 碎片率超过 1.5 扣 10 分。
     * </p>
     */
    private double calculateHealthScore(List<MetricsSnapshot> metrics) {
        double score = 100.0;

        double memoryUsage = metrics.stream()
                .filter(m -> "memory.used_memory_rss".equals(m.getMetricName()))
                .mapToDouble(MetricsSnapshot::getMetricValue)
                .max()
                .orElse(0);

        double maxMemory = metrics.stream()
                .filter(m -> "memory.maxmemory".equals(m.getMetricName()))
                .mapToDouble(MetricsSnapshot::getMetricValue)
                .max()
                .orElse(0);

        if (maxMemory > 0) {
            double usagePercent = (memoryUsage / maxMemory) * 100;
            if (usagePercent > 95) {
                score -= 40;
            } else if (usagePercent > 80) {
                score -= 20;
            } else if (usagePercent > 60) {
                score -= 5;
            }
        }

        double fragmentation = metrics.stream()
                .filter(m -> "memory.mem_fragmentation_ratio".equals(m.getMetricName()))
                .mapToDouble(MetricsSnapshot::getMetricValue)
                .max()
                .orElse(1.0);

        if (fragmentation > 2.0) {
            score -= 15;
        } else if (fragmentation > 1.5) {
            score -= 10;
        }

        return Math.max(0, score);
    }

    private String formatBytes(long bytes) {
        if (bytes <= 0) return "0 B";
        String[] units = {"B", "KB", "MB", "GB", "TB"};
        int digitGroups = (int) (Math.log10(bytes) / Math.log10(1024));
        if (digitGroups >= units.length) digitGroups = units.length - 1;
        return String.format("%.2f %s", bytes / Math.pow(1024, digitGroups), units[digitGroups]);
    }
}