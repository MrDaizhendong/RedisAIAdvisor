package com.redisai.core.ai;

import com.redisai.core.ai.llm.LlmOptions;
import com.redisai.core.ai.llm.LlmProvider;
import com.redisai.core.ai.llm.LlmProviderFactory;
import com.redisai.core.ai.llm.Message;
import com.redisai.core.config.RedisAiAdvisorProperties;
import com.redisai.core.storage.entity.DesignMessageEntity;
import com.redisai.core.storage.entity.DesignSessionEntity;
import com.redisai.core.storage.repository.DesignMessageRepository;
import com.redisai.core.storage.repository.DesignSessionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

/**
 * 数据结构设计助手服务。
 * <p>
 * 实现对话式业务场景分析与 Redis 数据结构推荐，支持多轮对话、
 * 多方案对比和代码示例生成。核心流程：维护会话历史 → RAG 检索 →
 * 构建上下文 → LLM 生成多方案推荐 → 返回 Markdown 格式结果。
 * 严格遵守"AI 只做顾问，不做决策"原则，只给出设计方案建议。
 * </p>
 * <p>
 * 会话和消息持久化到 MySQL 数据库（design_session / design_message 表），
 * 支持服务重启后恢复历史会话。
 * </p>
 */
@Service
public class DesignAdvisorService {

    private static final Logger log = LoggerFactory.getLogger(DesignAdvisorService.class);

    private final LlmProviderFactory llmProviderFactory;
    private final RagService ragService;
    private final PromptTemplates promptTemplates;
    private final RedisAiAdvisorProperties advisorProperties;
    private final DesignSessionRepository sessionRepository;
    private final DesignMessageRepository messageRepository;

    public DesignAdvisorService(LlmProviderFactory llmProviderFactory,
                                 RagService ragService,
                                 PromptTemplates promptTemplates,
                                 RedisAiAdvisorProperties advisorProperties,
                                 DesignSessionRepository sessionRepository,
                                 DesignMessageRepository messageRepository) {
        this.llmProviderFactory = llmProviderFactory;
        this.ragService = ragService;
        this.promptTemplates = promptTemplates;
        this.advisorProperties = advisorProperties;
        this.sessionRepository = sessionRepository;
        this.messageRepository = messageRepository;
    }

    /**
     * 开始新对话或继续已有对话。
     * <p>
     * 流程：
     * <ol>
     *   <li>获取或创建会话（新会话写入 design_session 表）</li>
     *   <li>从 design_message 表加载历史消息</li>
     *   <li>如果是新会话，添加系统 Prompt 消息</li>
     *   <li>调用 RAG 检索相关 Redis 知识</li>
     *   <li>将 RAG 上下文作为额外系统消息追加</li>
     *   <li>保存用户消息到 design_message 表</li>
     *   <li>检查并裁剪对话轮次</li>
     *   <li>调用 LLM 生成推荐</li>
     *   <li>保存 AI 回复到 design_message 表</li>
     *   <li>更新 design_session 的活跃时间和消息计数</li>
     * </ol>
     * 若 LLM 调用失败，返回包含用户原始输入和错误提示的简单 Markdown。
     * </p>
     *
     * @param sessionId 会话 ID（新会话使用 UUID）
     * @param userInput 用户输入的业务场景描述
     * @return AI 推荐结果（Markdown 文本）
     */
    @Transactional
    public String advise(String sessionId, String userInput) {
        final String effectiveSessionId = (sessionId == null || sessionId.isBlank())
                ? java.util.UUID.randomUUID().toString()
                : sessionId;

        RedisAiAdvisorProperties.DesignAdvisorConfig config = advisorProperties.getDesignAdvisor();
        if (!config.isEnabled()) {
            log.debug("数据结构设计助手未启用: sessionId={}", effectiveSessionId);
            return "# 数据结构设计助手\n\n> 该功能未启用，请在配置中启用 `redis-ai-advisor.design-advisor.enabled`。";
        }

        log.info("处理设计咨询: sessionId={}, input={}", effectiveSessionId,
                userInput.substring(0, Math.min(100, userInput.length())));

        // 1. 获取或创建会话
        boolean isNewSession = false;
        Optional<DesignSessionEntity> sessionOpt = sessionRepository.findBySessionId(effectiveSessionId);
        if (sessionOpt.isEmpty()) {
            isNewSession = true;
            DesignSessionEntity newSession = DesignSessionEntity.builder()
                    .sessionId(effectiveSessionId)
                    .title(truncateTitle(userInput))
                    .userId("default")
                    .messageCount(0)
                    .lastActiveAt(LocalDateTime.now())
                    .build();
            sessionRepository.save(newSession);
            log.info("创建新会话: sessionId={}", effectiveSessionId);
        }

        // 2. 从数据库加载历史消息
        List<Message> history = new ArrayList<>();
        List<DesignMessageEntity> dbMessages = messageRepository.findBySessionIdOrderByCreatedAtAsc(effectiveSessionId);

        if (dbMessages.isEmpty()) {
            // 新会话：添加系统 Prompt
            history.add(Message.system(promptTemplates.designAdvisorSystemPrompt()));
        } else {
            // 已有会话：还原消息列表
            for (DesignMessageEntity entity : dbMessages) {
                history.add(new Message(entity.getRole(), entity.getContent()));
            }
        }

        // 3. RAG 双检索增强：全局知识库 + 设计助手专属知识库
        try {
            String globalContext = ragService.retrieveContext(userInput, "redis_knowledge");
            String designContext = ragService.retrieveContext(userInput, "redis_design_knowledge");
            String ragContext = (globalContext + "\n" + designContext).trim();
            if (ragContext != null && !ragContext.isBlank()) {
                boolean hasRagContext = history.stream()
                        .anyMatch(m -> "system".equals(m.role()) && m.content().startsWith("参考知识："));
                if (!hasRagContext) {
                    history.add(Message.system("参考知识：\n" + ragContext));
                }
            }
        } catch (Exception e) {
            log.warn("RAG 检索失败，跳过: sessionId={}, error={}", sessionId, e.getMessage());
        }

        // 4. 保存用户消息到数据库
        DesignMessageEntity userMsg = DesignMessageEntity.builder()
                .sessionId(effectiveSessionId)
                .role("user")
                .content(userInput)
                .build();
        messageRepository.save(userMsg);

        // 5. 添加用户消息到历史
        history.add(Message.user(userInput));

        // 6. 裁剪历史
        int maxTurns = config.getConversationMaxTurns();
        trimHistory(history, maxTurns);

        // 7. 调用 LLM
        try {
            LlmProvider llmProvider = llmProviderFactory.getProvider();
            LlmOptions options = LlmOptions.defaultOptions();

            String response = llmProvider.chat(history, options);

            // 8. 保存 AI 回复到数据库
            DesignMessageEntity assistantMsg = DesignMessageEntity.builder()
                    .sessionId(effectiveSessionId)
                    .role("assistant")
                    .content(response)
                    .build();
            messageRepository.save(assistantMsg);

            // 9. 更新会话（活跃时间 + 消息计数）
            int totalMessages = dbMessages.size() + 2; // +2 = user + assistant
            sessionRepository.updateActivity(effectiveSessionId, LocalDateTime.now(), totalMessages);

            log.info("设计咨询成功: sessionId={}, 响应长度={}, 消息总数={}",
                    sessionId, response.length(), totalMessages);
            return response;

        } catch (Exception e) {
            log.error("LLM 调用失败: sessionId={}, error={}", sessionId, e.getMessage(), e);
            String fallback = "# 数据结构设计助手\n\n" +
                    "> ⚠️ AI 模型调用失败，请稍后重试。\n\n" +
                    "## 您的输入\n\n" + userInput + "\n\n" +
                    "## 错误信息\n\n" + e.getMessage() + "\n\n" +
                    "## 一般建议\n\n" +
                    "- 使用 String 存储简单的键值对数据\n" +
                    "- 使用 Hash 存储结构化对象（如用户信息）\n" +
                    "- 使用 List 作为消息队列或时间线\n" +
                    "- 使用 Sorted Set 实现排行榜\n" +
                    "- 使用 Set 处理唯一性集合（如标签、好友）\n\n" +
                    "请重新尝试或联系管理员。";

            // 降级回复也保存到数据库
            DesignMessageEntity fallbackMsg = DesignMessageEntity.builder()
                    .sessionId(effectiveSessionId)
                    .role("assistant")
                    .content(fallback)
                    .build();
            messageRepository.save(fallbackMsg);

            int totalMessages = dbMessages.size() + 2;
            sessionRepository.updateActivity(effectiveSessionId, LocalDateTime.now(), totalMessages);

            return fallback;
        }
    }

    /**
     * 获取指定会话的所有消息。
     *
     * @param sessionId 会话 ID
     * @return 消息列表（按时间升序），若会话不存在则返回空列表
     */
    public List<Message> getSessionMessages(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return Collections.emptyList();
        }
        List<DesignMessageEntity> entities = messageRepository.findBySessionIdOrderByCreatedAtAsc(sessionId);
        List<Message> messages = new ArrayList<>();
        for (DesignMessageEntity entity : entities) {
            messages.add(new Message(entity.getRole(), entity.getContent()));
        }
        return Collections.unmodifiableList(messages);
    }

    /**
     * 删除指定会话及其所有消息。
     *
     * @param sessionId 会话 ID
     */
    @Transactional
    public void deleteSession(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return;
        }
        messageRepository.deleteBySessionId(sessionId);
        sessionRepository.deleteBySessionId(sessionId);
        log.info("会话已删除: sessionId={}", sessionId);
    }

    /**
     * 结束并清理指定会话。
     * <p>
     * 委托 {@link #deleteSession(String)} 删除数据库中的会话和消息记录。
     * </p>
     *
     * @param sessionId 会话 ID
     */
    public void endConversation(String sessionId) {
        deleteSession(sessionId);
    }

    /**
     * 获取指定会话的对话历史。
     * <p>
     * 委托 {@link #getSessionMessages(String)} 从数据库查询。
     * </p>
     *
     * @param sessionId 会话 ID
     * @return 消息列表（按时间顺序），若会话不存在则返回空列表
     */
    public List<Message> getHistory(String sessionId) {
        return getSessionMessages(sessionId);
    }

    /**
     * 获取指定用户的所有历史会话列表，按最后活跃时间降序排列。
     *
     * @param userId 用户标识
     * @return 会话列表
     */
    public List<DesignSessionEntity> getSessions(String userId) {
        String effectiveUserId = (userId == null || userId.isBlank()) ? "default" : userId;
        return sessionRepository.findByUserIdOrderByLastActiveAtDesc(effectiveUserId);
    }

    /**
     * 裁剪对话历史，保留系统消息 + 最近 N 轮对话。
     * <p>
     * 系统消息（role=system）始终保留，用户/助手消息对按轮次裁剪，
     * 超过 maxTurns 的最早对话将被移除。一轮对话 = 一条用户消息 + 一条助手消息。
     * </p>
     *
     * @param history  消息列表（会被原地修改）
     * @param maxTurns 最大保留轮次
     */
    void trimHistory(List<Message> history, int maxTurns) {
        if (history == null || history.isEmpty() || maxTurns <= 0) {
            return;
        }

        List<Message> systemMessages = new ArrayList<>();
        List<Message> conversationMessages = new ArrayList<>();

        for (Message msg : history) {
            if ("system".equals(msg.role())) {
                systemMessages.add(msg);
            } else {
                conversationMessages.add(msg);
            }
        }

        int totalTurns = 0;
        for (Message msg : conversationMessages) {
            if ("user".equals(msg.role())) {
                totalTurns++;
            }
        }

        if (totalTurns <= maxTurns) {
            return;
        }

        int turnsToRemove = totalTurns - maxTurns;
        int userCount = 0;
        int removeIndex = 0;

        for (int i = 0; i < conversationMessages.size(); i++) {
            if ("user".equals(conversationMessages.get(i).role())) {
                userCount++;
                if (userCount == turnsToRemove + 1) {
                    removeIndex = i;
                    break;
                }
            }
        }

        List<Message> recent = conversationMessages.subList(removeIndex, conversationMessages.size());

        history.clear();
        history.addAll(systemMessages);
        history.addAll(recent);

        log.debug("对话历史已裁剪: 保留 {} 轮，移除 {} 轮", maxTurns, turnsToRemove);
    }

    /**
     * 计算当前对话轮次（用户消息数）。
     *
     * @param history 消息列表
     * @return 轮次计数
     */
    int getTurnCount(List<Message> history) {
        int count = 0;
        for (Message msg : history) {
            if ("user".equals(msg.role())) {
                count++;
            }
        }
        return count;
    }

    /**
     * 截取标题（取前 30 字）。
     *
     * @param text 原始文本
     * @return 截取后的标题
     */
    private String truncateTitle(String text) {
        if (text == null || text.isBlank()) {
            return "新会话";
        }
        return text.length() > 30 ? text.substring(0, 30) : text;
    }
}