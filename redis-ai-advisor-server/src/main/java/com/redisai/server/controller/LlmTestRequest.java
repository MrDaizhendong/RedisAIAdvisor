package com.redisai.server.controller;

/**
 * LLM 连接测试请求体。
 * <p>
 * 前端在测试连接时，将当前页面上的 LLM 配置参数通过此对象发送给后端。
 * 后端根据这些参数临时构造一个 LlmProvider 实例进行测试，不修改系统默认配置。
 * </p>
 *
 * @param provider       提供者类型（cloud / local）
 * @param modelProvider  模型提供者（openai / deepseek / bailian / ollama / llamacpp）
 * @param baseUrl        API 基础 URL
 * @param apiKey         API 密钥（本地 Ollama 可为空）
 * @param model          模型名称
 * @param temperature    生成温度（0-2）
 * @param maxTokens      最大 Token 数
 * @param timeoutSeconds 超时时间（秒）
 */
public record LlmTestRequest(
        String provider,
        String modelProvider,
        String baseUrl,
        String apiKey,
        String model,
        double temperature,
        int maxTokens,
        int timeoutSeconds
) {
}