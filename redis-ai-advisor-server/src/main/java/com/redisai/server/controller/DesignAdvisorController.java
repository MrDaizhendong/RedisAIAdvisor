package com.redisai.server.controller;

import com.redisai.core.ai.DesignAdvisorService;
import com.redisai.core.ai.llm.Message;
import com.redisai.core.storage.entity.DesignSessionEntity;
import com.redisai.server.controller.dto.DesignSessionDTO;
import com.redisai.server.controller.dto.MessageDTO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.stream.Collectors;

/**
 * 数据结构设计助手控制器。
 * <p>
 * 提供对话式数据结构设计建议的 REST API。
 * 支持多轮对话、会话管理（列表、查询、删除）和消息查询。
 * 所有业务逻辑委托给 {@link DesignAdvisorService}。
 * </p>
 */
@RestController
@RequestMapping("/api/redis-ai/design")
@Tag(name = "design-advisor", description = "数据结构设计助手 API")
public class DesignAdvisorController {

    private static final Logger log = LoggerFactory.getLogger(DesignAdvisorController.class);

    private final DesignAdvisorService designAdvisorService;

    public DesignAdvisorController(DesignAdvisorService designAdvisorService) {
        this.designAdvisorService = designAdvisorService;
    }

    /**
     * 数据结构设计建议（多轮对话）。
     * <p>
     * 如果 sessionId 为空或不存在，自动创建新会话；
     * 如果 sessionId 已存在，继续已有对话。
     * </p>
     *
     * @param sessionId 会话 ID（可选，新会话自动生成 UUID）
     * @param userInput 用户输入的业务场景描述
     * @return AI 推荐结果（Markdown 文本）
     */
    @PostMapping("/advise")
    @Operation(summary = "数据结构设计建议", description = "输入业务场景，AI 返回多方案推荐和代码示例。支持多轮对话")
    public Result<String> advise(
            @Parameter(description = "会话 ID（可选，新会话自动生成）") @RequestParam(required = false) String sessionId,
            @Parameter(description = "用户输入的业务场景描述") @RequestParam String userInput) {
        log.info("设计咨询: sessionId={}, input={}", sessionId, userInput);
        try {
            String response = designAdvisorService.advise(sessionId, userInput);
            return Result.success(response);
        } catch (Exception e) {
            log.error("设计咨询失败: sessionId={}, error={}", sessionId, e.getMessage(), e);
            return Result.error(500, "设计咨询失败: " + e.getMessage());
        }
    }

    /**
     * 获取当前用户的所有历史会话列表。
     *
     * @param userId 用户标识（默认 "default"）
     * @return 会话列表，按最后活跃时间降序
     */
    @GetMapping("/sessions")
    @Operation(summary = "获取历史会话列表", description = "返回当前用户的所有历史会话，按最后活跃时间降序排列")
    public Result<List<DesignSessionDTO>> getSessions(
            @Parameter(description = "用户标识") @RequestParam(defaultValue = "default") String userId) {
        log.info("查询会话列表: userId={}", userId);
        try {
            List<DesignSessionEntity> entities = designAdvisorService.getSessions(userId);
            List<DesignSessionDTO> dtos = entities.stream()
                    .map(entity -> DesignSessionDTO.builder()
                            .sessionId(entity.getSessionId())
                            .title(entity.getTitle())
                            .messageCount(entity.getMessageCount())
                            .lastActiveAt(entity.getLastActiveAt())
                            .build())
                    .collect(Collectors.toList());
            return Result.success(dtos);
        } catch (Exception e) {
            log.error("查询会话列表失败: userId={}, error={}", userId, e.getMessage(), e);
            return Result.error(500, "查询会话列表失败: " + e.getMessage());
        }
    }

    /**
     * 获取指定会话的所有消息。
     *
     * @param sessionId 会话 ID
     * @return 消息列表（按时间升序）
     */
    @GetMapping("/sessions/{sessionId}/messages")
    @Operation(summary = "获取会话消息", description = "返回指定会话的所有消息，按时间升序排列")
    public Result<List<MessageDTO>> getSessionMessages(
            @Parameter(description = "会话 ID") @PathVariable String sessionId) {
        log.info("查询会话消息: sessionId={}", sessionId);
        try {
            List<Message> messages = designAdvisorService.getSessionMessages(sessionId);
            List<MessageDTO> dtos = messages.stream()
                    .map(msg -> MessageDTO.builder()
                            .role(msg.role())
                            .content(msg.content())
                            .build())
                    .collect(Collectors.toList());
            return Result.success(dtos);
        } catch (Exception e) {
            log.error("查询会话消息失败: sessionId={}, error={}", sessionId, e.getMessage(), e);
            return Result.error(500, "查询会话消息失败: " + e.getMessage());
        }
    }

    /**
     * 删除指定会话及其所有消息。
     *
     * @param sessionId 会话 ID
     * @return 操作结果
     */
    @DeleteMapping("/sessions/{sessionId}")
    @Operation(summary = "删除会话", description = "删除指定会话及其所有消息")
    public Result<Void> deleteSession(
            @Parameter(description = "会话 ID") @PathVariable String sessionId) {
        log.info("删除会话: sessionId={}", sessionId);
        try {
            designAdvisorService.deleteSession(sessionId);
            return Result.success();
        } catch (Exception e) {
            log.error("删除会话失败: sessionId={}, error={}", sessionId, e.getMessage(), e);
            return Result.error(500, "删除会话失败: " + e.getMessage());
        }
    }

    /**
     * 结束并清理指定会话。
     *
     * @param sessionId 会话 ID
     * @return 操作结果
     */
    @DeleteMapping("/conversation/{sessionId}")
    @Operation(summary = "结束并清理会话", description = "结束指定会话，清理对话历史")
    public Result<Void> endConversation(
            @Parameter(description = "会话 ID") @PathVariable String sessionId) {
        log.info("结束会话: sessionId={}", sessionId);
        try {
            designAdvisorService.endConversation(sessionId);
            return Result.success();
        } catch (Exception e) {
            log.error("结束会话失败: sessionId={}, error={}", sessionId, e.getMessage(), e);
            return Result.error(500, "结束会话失败: " + e.getMessage());
        }
    }

    /**
     * 获取指定会话的对话历史。
     *
     * @param sessionId 会话 ID
     * @return 消息列表（按时间顺序）
     */
    @GetMapping("/history/{sessionId}")
    @Operation(summary = "获取会话历史", description = "返回指定会话的完整对话历史")
    public Result<List<Message>> getHistory(
            @Parameter(description = "会话 ID") @PathVariable String sessionId) {
        log.info("查询会话历史: sessionId={}", sessionId);
        try {
            List<Message> history = designAdvisorService.getHistory(sessionId);
            return Result.success(history);
        } catch (Exception e) {
            log.error("查询会话历史失败: sessionId={}, error={}", sessionId, e.getMessage(), e);
            return Result.error(500, "查询会话历史失败: " + e.getMessage());
        }
    }
}