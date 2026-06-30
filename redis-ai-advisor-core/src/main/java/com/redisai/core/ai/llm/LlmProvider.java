package com.redisai.core.ai.llm;

import reactor.core.publisher.Flux;

import java.util.List;

/**
 * LLM 提供者统一接口。
 * <p>
 * 所有 LLM 平台（OpenAI、DeepSeek、阿里云百炼、Ollama、llama.cpp）
 * 均需实现此接口，向上层 AI 服务屏蔽具体平台的差异。
 * 遵循"AI 只做顾问，不做决策"原则，调用方通过此接口获取 AI 建议。
 * </p>
 */
public interface LlmProvider {

    /**
     * 同步聊天请求，发送消息列表并获取 AI 响应。
     *
     * @param messages 消息列表，通常包含 system/user/assistant 角色
     * @param options  调用选项（temperature、maxTokens、timeoutSeconds 等）
     * @return AI 响应的完整文本
     */
    String chat(List<Message> messages, LlmOptions options);

    /**
     * 流式聊天请求，用于前端打字机效果。
     * <p>
     * 返回 Project Reactor 的 {@link Flux}，每次推送一个文本片段，
     * 前端可逐步渲染，提升用户体验。
     * </p>
     *
     * @param messages 消息列表
     * @param options  调用选项
     * @return 流式响应，每个元素为一段文本增量
     */
    Flux<String> chatStream(List<Message> messages, LlmOptions options);

    /**
     * 获取提供者标识名称。
     *
     * @return 提供者名称，如 "openai"、"deepseek"、"ollama" 等
     */
    String getProviderName();
}