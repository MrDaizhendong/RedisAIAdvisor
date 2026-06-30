package com.redisai.server.controller;

import com.redisai.core.ai.FaultDiagnoserService;
import com.redisai.core.storage.entity.DiagnosisEvent;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 故障解释器控制器。
 * <p>
 * 提供故障诊断触发、诊断事件查询、事件处理和统计的 REST API。
 * 所有业务逻辑委托给 {@link FaultDiagnoserService}。
 * </p>
 */
@RestController
@RequestMapping("/api/redis-ai/fault")
@Tag(name = "fault-diagnoser", description = "故障解释器 API")
public class FaultDiagnoserController {

    private static final Logger log = LoggerFactory.getLogger(FaultDiagnoserController.class);

    private final FaultDiagnoserService faultDiagnoserService;

    public FaultDiagnoserController(FaultDiagnoserService faultDiagnoserService) {
        this.faultDiagnoserService = faultDiagnoserService;
    }

    /**
     * 触发一次完整诊断。
     * <p>
     * 执行健康检查、慢查询采集、内存指标分析、异常检测、RAG 检索和 LLM 根因分析，
     * 为每个检测到的异常生成诊断事件并持久化。
     * </p>
     *
     * @param instanceId Redis 实例标识（默认 "default"）
     * @return 诊断事件列表
     */
    @PostMapping("/diagnose")
    @Operation(summary = "触发一次完整诊断", description = "执行健康检查、异常检测和 AI 根因分析，生成诊断事件")
    public Result<List<DiagnosisEvent>> diagnose(
            @Parameter(description = "Redis 实例标识") @RequestParam(defaultValue = "default") String instanceId) {
        log.info("触发故障诊断: instanceId={}", instanceId);
        try {
            List<DiagnosisEvent> events = faultDiagnoserService.runDiagnosis(instanceId);
            return Result.success(events);
        } catch (Exception e) {
            log.error("故障诊断失败: instanceId={}, error={}", instanceId, e.getMessage(), e);
            return Result.error(500, "故障诊断失败: " + e.getMessage());
        }
    }

    /**
     * 获取最近的诊断事件。
     *
     * @param instanceId Redis 实例标识（默认 "default"）
     * @param limit      返回条数上限（默认 20）
     * @return 诊断事件列表
     */
    @GetMapping("/events")
    @Operation(summary = "获取最近的诊断事件", description = "返回指定实例的诊断事件列表，按时间降序")
    public Result<List<DiagnosisEvent>> getEvents(
            @Parameter(description = "Redis 实例标识") @RequestParam(defaultValue = "default") String instanceId,
            @Parameter(description = "返回条数上限") @RequestParam(defaultValue = "20") int limit) {
        log.info("查询诊断事件: instanceId={}, limit={}", instanceId, limit);
        try {
            List<DiagnosisEvent> events = faultDiagnoserService.getRecentEvents(instanceId, limit);
            return Result.success(events);
        } catch (Exception e) {
            log.error("查询诊断事件失败: instanceId={}, error={}", instanceId, e.getMessage(), e);
            return Result.error(500, "查询诊断事件失败: " + e.getMessage());
        }
    }

    /**
     * 标记诊断事件为已处理。
     *
     * @param eventId   事件 ID
     * @param handledBy 处理人
     * @return 操作结果
     */
    @PutMapping("/events/{eventId}/handle")
    @Operation(summary = "标记事件已处理", description = "将诊断事件标记为已处理，记录处理人")
    public Result<Void> handleEvent(
            @Parameter(description = "事件 ID") @PathVariable Long eventId,
            @Parameter(description = "处理人") @RequestParam String handledBy) {
        log.info("标记诊断事件已处理: eventId={}, handledBy={}", eventId, handledBy);
        try {
            faultDiagnoserService.markEventHandled(eventId, handledBy);
            return Result.success();
        } catch (Exception e) {
            log.error("标记诊断事件已处理失败: eventId={}, error={}", eventId, e.getMessage(), e);
            return Result.error(500, "标记事件失败: " + e.getMessage());
        }
    }

    /**
     * 获取未处理事件数量。
     *
     * @return 未处理事件数
     */
    @GetMapping("/unhandled-count")
    @Operation(summary = "获取未处理事件数", description = "返回当前未处理的诊断事件数量")
    public Result<Long> getUnhandledCount() {
        log.debug("查询未处理事件数");
        try {
            long count = faultDiagnoserService.getUnhandledCount();
            return Result.success(count);
        } catch (Exception e) {
            log.error("查询未处理事件数失败: {}", e.getMessage(), e);
            return Result.error(500, "查询失败: " + e.getMessage());
        }
    }
}