package com.redisai.starter.endpoint;

import com.redisai.core.ai.NlQueryService;
import com.redisai.core.command.CommandResult;
import com.redisai.core.storage.entity.QueryHistory;
import com.redisai.starter.common.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 自然语言查询控制器（Starter 内嵌端点）。
 * <p>
 * 提供自然语言 → Redis 命令翻译、预览、执行和历史查询的 REST API。
 * 所有业务逻辑委托给 {@link NlQueryService}。
 * 只读命令自动执行，写命令需预览后调用 /execute 确认。
 * </p>
 */
@RestController
@RequestMapping("/api/redis-ai/query")
@Tag(name = "nl-query", description = "自然语言查询 API")
public class StarterNlQueryController {

    private static final Logger log = LoggerFactory.getLogger(StarterNlQueryController.class);

    private final NlQueryService nlQueryService;

    public StarterNlQueryController(NlQueryService nlQueryService) {
        this.nlQueryService = nlQueryService;
    }

    /**
     * 翻译自然语言为 Redis 命令（仅预览，不执行）。
     *
     * @param naturalQuery 自然语言查询文本
     * @return 翻译结果（含命令和预览信息）
     */
    @PostMapping("/translate")
    @Operation(summary = "翻译自然语言为命令", description = "将自然语言翻译为 Redis 命令，返回预览结果，不执行")
    public Result<CommandResult> translate(
            @Parameter(description = "自然语言查询文本") @RequestParam String naturalQuery) {
        log.info("翻译自然语言: {}", naturalQuery);
        try {
            CommandResult result = nlQueryService.translate(naturalQuery);
            return Result.success(result);
        } catch (Exception e) {
            log.error("翻译自然语言失败: {}, error={}", naturalQuery, e.getMessage(), e);
            return Result.error(500, "翻译失败: " + e.getMessage());
        }
    }

    /**
     * 确认执行写命令。
     *
     * @param command 用户确认的 Redis 命令
     * @return 执行结果
     */
    @PostMapping("/execute")
    @Operation(summary = "确认执行写命令", description = "用户确认后执行写命令，返回执行结果")
    public Result<CommandResult> execute(
            @Parameter(description = "用户确认的 Redis 命令") @RequestParam String command) {
        log.info("确认执行写命令: {}", command);
        try {
            CommandResult result = nlQueryService.confirmExecute(command);
            return Result.success(result);
        } catch (Exception e) {
            log.error("执行写命令失败: {}, error={}", command, e.getMessage(), e);
            return Result.error(500, "执行失败: " + e.getMessage());
        }
    }

    /**
     * 完整查询流程：翻译 + 执行（只读自动，写预览）。
     *
     * @param instanceId   Redis 实例标识（默认 "default"）
     * @param naturalQuery 自然语言查询文本
     * @return 查询结果
     */
    @PostMapping("/query")
    @Operation(summary = "完整查询流程", description = "翻译自然语言并执行：只读命令自动执行，写命令预览后需确认")
    public Result<CommandResult> query(
            @Parameter(description = "Redis 实例标识") @RequestParam(defaultValue = "default") String instanceId,
            @Parameter(description = "自然语言查询文本") @RequestParam String naturalQuery) {
        log.info("执行自然语言查询: instanceId={}, query={}", instanceId, naturalQuery);
        try {
            CommandResult result = nlQueryService.query(instanceId, naturalQuery);
            return Result.success(result);
        } catch (Exception e) {
            log.error("执行自然语言查询失败: instanceId={}, query={}, error={}",
                    instanceId, naturalQuery, e.getMessage(), e);
            return Result.error(500, "查询失败: " + e.getMessage());
        }
    }

    /**
     * 获取查询历史记录。
     *
     * @param instanceId Redis 实例标识（默认 "default"）
     * @param limit      返回条数上限（默认 20）
     * @return 查询历史列表
     */
    @GetMapping("/history")
    @Operation(summary = "获取查询历史", description = "返回指定实例的查询历史记录，按时间降序")
    public Result<List<QueryHistory>> getHistory(
            @Parameter(description = "Redis 实例标识") @RequestParam(defaultValue = "default") String instanceId,
            @Parameter(description = "返回条数上限") @RequestParam(defaultValue = "20") int limit) {
        log.info("查询历史: instanceId={}, limit={}", instanceId, limit);
        try {
            List<QueryHistory> history = nlQueryService.getHistory(instanceId, limit);
            return Result.success(history);
        } catch (Exception e) {
            log.error("查询历史失败: instanceId={}, error={}", instanceId, e.getMessage(), e);
            return Result.error(500, "查询历史失败: " + e.getMessage());
        }
    }
}