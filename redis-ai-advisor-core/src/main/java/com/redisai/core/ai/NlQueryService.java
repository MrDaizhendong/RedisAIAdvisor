package com.redisai.core.ai;

import com.redisai.core.ai.llm.LlmOptions;
import com.redisai.core.ai.llm.LlmProvider;
import com.redisai.core.ai.llm.LlmProviderFactory;
import com.redisai.core.ai.llm.Message;
import com.redisai.core.command.CommandResult;
import com.redisai.core.command.SafeCommandExecutor;
import com.redisai.core.config.RedisAiAdvisorProperties;
import com.redisai.core.storage.entity.QueryHistory;
import com.redisai.core.storage.service.StorageService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 自然语言查询服务。
 * <p>
 * 实现自然语言 → Redis 命令的翻译、预览、安全执行和历史记录。
 * 核心流程：LLM 翻译 → 命令解析 → 安全执行（只读自动/写预览）→ 记录历史。
 * 严格遵守"AI 只做顾问，不做决策"原则，写命令绝不自动执行。
 * </p>
 */
@Service
public class NlQueryService {

    private static final Logger log = LoggerFactory.getLogger(NlQueryService.class);

    private static final String TAG_NEED_CLARIFICATION = "##NEED_CLARIFICATION:";
    private static final String TAG_DANGEROUS = "##DANGEROUS:";
    private static final String DEFAULT_INSTANCE_ID = "default";

    private final LlmProviderFactory llmProviderFactory;
    private final SafeCommandExecutor safeCommandExecutor;
    private final StorageService storageService;
    private final PromptTemplates promptTemplates;
    private final RedisAiAdvisorProperties advisorProperties;
    private final RagService ragService;

    public NlQueryService(LlmProviderFactory llmProviderFactory,
                          SafeCommandExecutor safeCommandExecutor,
                          StorageService storageService,
                          PromptTemplates promptTemplates,
                          RedisAiAdvisorProperties advisorProperties,
                          RagService ragService) {
        this.llmProviderFactory = llmProviderFactory;
        this.safeCommandExecutor = safeCommandExecutor;
        this.storageService = storageService;
        this.promptTemplates = promptTemplates;
        this.advisorProperties = advisorProperties;
        this.ragService = ragService;
    }

    /**
     * 翻译自然语言为 Redis 命令（仅翻译，不执行）。
     * <p>
     * 调用 LLM 将用户自然语言描述翻译为 Redis 命令字符串，对命令进行解析：
     * <ul>
     *   <li>检测 {@code ##NEED_CLARIFICATION} 标记 → 返回需澄清的预览结果</li>
     *   <li>检测 {@code ##DANGEROUS} 标记 → 返回危险命令警告</li>
     *   <li>正常命令 → 返回纯翻译结果（不分类、不执行、不检查白名单）</li>
     * </ul>
     * 安全检查与命令执行由 {@link #query(String, String)} 方法负责。
     * </p>
     *
     * @param naturalQuery 用户输入的自然语言描述
     * @return 命令翻译结果（仅翻译，未执行）
     */
    public CommandResult translate(String naturalQuery) {
        log.info("开始翻译自然语言: {}", naturalQuery);

        String executionMode = advisorProperties.getNlQuery().getExecutionMode();

        try {
            // RAG 双检索增强：全局知识库 + 自然语言查询专属知识库
            String ragQuery = "Redis命令 " + naturalQuery;
            String globalContext = ragService.retrieveContext(ragQuery, "redis_knowledge");
            String nlQueryContext = ragService.retrieveContext(ragQuery, "redis_nl_query_knowledge");
            String ragContext = (globalContext + "\n" + nlQueryContext).trim();

            // 构建系统 Prompt（含 RAG 上下文）
            String systemPrompt = promptTemplates.nlQuerySystemPrompt();
            if (!ragContext.isBlank()) {
                systemPrompt = systemPrompt + "\n\n参考知识：\n" + ragContext;
            }

            // 构建消息列表
            LlmProvider llmProvider = llmProviderFactory.getProvider();
            LlmOptions options = LlmOptions.defaultOptions();
            List<Message> messages = List.of(
                    Message.system(systemPrompt),
                    Message.user(naturalQuery)
            );

            String llmResponse = llmProvider.chat(messages, options);
            String command = cleanCommand(llmResponse);
            log.info("LLM 翻译结果: raw={}, cleaned={}", llmResponse, command);

            // 检测特殊标记
            if (command.startsWith(TAG_NEED_CLARIFICATION)) {
                String clarification = command.substring(TAG_NEED_CLARIFICATION.length()).trim();
                return CommandResult.preview(command, false, executionMode,
                        "需要澄清: " + clarification);
            }

            if (command.startsWith(TAG_DANGEROUS)) {
                String dangerMsg = command.substring(TAG_DANGEROUS.length()).trim();
                return CommandResult.preview(command, false, executionMode,
                        "危险命令: " + dangerMsg);
            }

            // 正常命令：仅返回翻译结果，不进行安全检查，不执行
            return CommandResult.preview(command, true, executionMode, null);

        } catch (Exception e) {
            log.error("自然语言翻译失败: {}", e.getMessage(), e);
            return CommandResult.preview("", false, executionMode,
                    "LLM 翻译失败: " + e.getMessage());
        }
    }

    /**
     * 确认执行写命令。
     * <p>
     * 用户在前端点击确认后调用此方法，直接执行待确认的写命令。
     * 调用方应在调用前确保用户已确认操作。
     * </p>
     *
     * @param command 待执行的 Redis 命令
     * @return 执行结果
     */
    public CommandResult confirmExecute(String command) {
        log.info("用户确认执行写命令: {}", command);
        return safeCommandExecutor.confirmAndExecute(command);
    }

    /**
     * 执行自然语言查询（翻译 + 预览，不自动执行，与 translate 行为一致）。
     * <p>
     * 流程：
     * <ol>
     *   <li>调用 {@link #translate(String)} 获取翻译结果</li>
     *   <li>若命令为 ##DANGEROUS 或 ##NEED_CLARIFICATION 标记 → 直接返回预览</li>
     *   <li>正常命令 → 返回命令预览（不执行），等待用户通过"确认执行"按钮触发</li>
     *   <li>将查询记录写入 query_history 表</li>
     * </ol>
     * 无论只读还是写命令，统一走"翻译预览 → 二次确认"流程。
     * </p>
     *
     * @param instanceId    Redis 实例标识（当前使用默认值 "default"）
     * @param naturalQuery  用户输入的自然语言描述
     * @return 命令预览结果
     */
    public CommandResult query(String instanceId, String naturalQuery) {
        String effectiveInstanceId = (instanceId != null && !instanceId.isBlank()) ? instanceId : DEFAULT_INSTANCE_ID;
        String executionMode = advisorProperties.getNlQuery().getExecutionMode();
        log.info("执行自然语言查询: instanceId={}, query={}, mode={}",
                effectiveInstanceId, naturalQuery, executionMode);

        // 1. 翻译
        CommandResult translateResult = translate(naturalQuery);

        // 2. 统一返回翻译预览，不自动执行（由用户通过"确认执行"按钮触发）
        CommandResult finalResult = translateResult;

        // 3. 记录到 query_history
        try {
            String generatedCommand = finalResult.getCommand();
            String resultSummary = finalResult.getMessage();

            QueryHistory history = QueryHistory.builder()
                    .instanceId(effectiveInstanceId)
                    .naturalQuery(naturalQuery)
                    .generatedCommand(generatedCommand)
                    .executed(false)
                    .executionMode(executionMode)
                    .resultSummary(resultSummary)
                    .build();

            storageService.saveQueryHistory(history);
            log.info("查询历史已保存: id={}", history.getId());
        } catch (Exception e) {
            log.warn("保存查询历史失败: {}", e.getMessage());
        }

        return finalResult;
    }

    /**
     * 获取查询历史。
     * <p>
     * 返回指定实例最近 N 条自然语言查询记录，按创建时间降序排列。
     * </p>
     *
     * @param instanceId Redis 实例标识
     * @param limit      返回条数上限
     * @return 查询历史列表
     */
    public List<QueryHistory> getHistory(String instanceId, int limit) {
        String effectiveInstanceId = (instanceId != null && !instanceId.isBlank()) ? instanceId : DEFAULT_INSTANCE_ID;
        log.info("查询历史: instanceId={}, limit={}", effectiveInstanceId, limit);
        return storageService.getRecentQueries(effectiveInstanceId, limit);
    }

    /**
     * 清理 LLM 返回的命令字符串。
     * <p>
     * 去除首尾空白、Markdown 代码块标记（```redis / ``` / ```）、行首行尾空格。
     * 保留 {@code ##NEED_CLARIFICATION} 和 {@code ##DANGEROUS} 标记。
     * </p>
     *
     * @param llmResponse LLM 原始返回文本
     * @return 清理后的命令字符串
     */
    private String cleanCommand(String llmResponse) {
        if (llmResponse == null) {
            return "";
        }

        String cleaned = llmResponse.trim();

        // 去除 Markdown 代码块标记
        if (cleaned.startsWith("```")) {
            // 找到第一行结束
            int firstNewline = cleaned.indexOf('\n');
            if (firstNewline > 0) {
                cleaned = cleaned.substring(firstNewline + 1);
            } else {
                // 只有 ``` 没有内容
                cleaned = cleaned.substring(3);
            }
        }
        if (cleaned.endsWith("```")) {
            cleaned = cleaned.substring(0, cleaned.length() - 3);
        }

        return cleaned.trim();
    }
}