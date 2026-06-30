package com.redisai.starter.endpoint;

import com.redisai.core.ai.MemoryAdvisorService;
import com.redisai.core.ai.BigKeyInfo;
import com.redisai.core.storage.entity.MetricsSnapshot;
import com.redisai.starter.common.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 内存优化顾问控制器（Starter 内嵌端点）。
 * <p>
 * 提供内存快照、历史趋势、大 Key 检测和 AI 优化报告生成的 REST API。
 * 所有业务逻辑委托给 {@link MemoryAdvisorService}。
 * </p>
 */
@RestController
@RequestMapping("/api/redis-ai/memory")
@Tag(name = "memory-advisor", description = "内存优化顾问 API")
public class StarterMemoryAdvisorController {

    private static final Logger log = LoggerFactory.getLogger(StarterMemoryAdvisorController.class);

    private final MemoryAdvisorService memoryAdvisorService;

    public StarterMemoryAdvisorController(MemoryAdvisorService memoryAdvisorService) {
        this.memoryAdvisorService = memoryAdvisorService;
    }

    /**
     * 获取当前内存快照。
     *
     * @param instanceId Redis 实例标识（默认 "default"）
     * @return 内存指标快照数据
     */
    @GetMapping("/snapshot")
    @Operation(summary = "获取当前内存快照", description = "实时采集并返回 Redis 实例的内存指标快照")
    public Result<List<MetricsSnapshot>> getSnapshot(
            @Parameter(description = "Redis 实例标识") @RequestParam(defaultValue = "default") String instanceId) {
        log.info("获取内存快照: instanceId={}", instanceId);
        try {
            List<MetricsSnapshot> snapshots = memoryAdvisorService.getMemorySnapshot(instanceId);
            return Result.success(snapshots);
        } catch (Exception e) {
            log.error("获取内存快照失败: instanceId={}, error={}", instanceId, e.getMessage(), e);
            return Result.error(500, "获取内存快照失败: " + e.getMessage());
        }
    }

    /**
     * 获取历史内存趋势。
     *
     * @param instanceId Redis 实例标识（默认 "default"）
     * @param from       开始时间（ISO 格式）
     * @param to         结束时间（ISO 格式）
     * @return 历史指标趋势数据
     */
    @GetMapping("/trend")
    @Operation(summary = "获取历史趋势", description = "查询指定时间范围内的内存使用量趋势数据")
    public Result<List<MetricsSnapshot>> getTrend(
            @Parameter(description = "Redis 实例标识") @RequestParam(defaultValue = "default") String instanceId,
            @Parameter(description = "开始时间（ISO 格式）") @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime from,
            @Parameter(description = "结束时间（ISO 格式）") @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime to) {
        log.info("查询内存趋势: instanceId={}, from={}, to={}", instanceId, from, to);
        try {
            List<MetricsSnapshot> trend = memoryAdvisorService.getMemoryTrend(instanceId, from, to);
            return Result.success(trend);
        } catch (Exception e) {
            log.error("查询内存趋势失败: instanceId={}, error={}", instanceId, e.getMessage(), e);
            return Result.error(500, "查询内存趋势失败: " + e.getMessage());
        }
    }

    /**
     * 获取大 Key 列表。
     *
     * @param instanceId Redis 实例标识（默认 "default"）
     * @return 大 Key 信息列表
     */
    @GetMapping("/big-keys")
    @Operation(summary = "获取大 Key 列表", description = "扫描并返回超过阈值的大 Key 信息")
    public Result<List<BigKeyInfo>> getBigKeys(
            @Parameter(description = "Redis 实例标识") @RequestParam(defaultValue = "default") String instanceId) {
        log.info("检测大 Key: instanceId={}", instanceId);
        try {
            List<BigKeyInfo> bigKeys = memoryAdvisorService.detectBigKeys(instanceId);
            return Result.success(bigKeys);
        } catch (Exception e) {
            log.error("检测大 Key 失败: instanceId={}, error={}", instanceId, e.getMessage(), e);
            return Result.error(500, "检测大 Key 失败: " + e.getMessage());
        }
    }

    /**
     * 生成 AI 内存优化报告。
     *
     * @param instanceId Redis 实例标识（默认 "default"）
     * @return Markdown 格式的优化报告
     */
    @PostMapping("/report")
    @Operation(summary = "生成 AI 优化报告", description = "采集指标、检测大 Key，结合 RAG 和 LLM 生成内存优化报告")
    public Result<String> generateReport(
            @Parameter(description = "Redis 实例标识") @RequestParam(defaultValue = "default") String instanceId) {
        log.info("生成内存优化报告: instanceId={}", instanceId);
        try {
            String report = memoryAdvisorService.generateOptimizationReport(instanceId);
            return Result.success(report);
        } catch (Exception e) {
            log.error("生成内存优化报告失败: instanceId={}, error={}", instanceId, e.getMessage(), e);
            return Result.error(500, "生成内存优化报告失败: " + e.getMessage());
        }
    }
}