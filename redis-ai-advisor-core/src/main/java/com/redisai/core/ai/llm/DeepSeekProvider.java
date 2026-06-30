package com.redisai.core.ai.llm;

/**
 * DeepSeek 提供者实现。
 * <p>
 * 调用 DeepSeek 官方 API（{@code https://api.deepseek.com/v1}），
 * 默认模型为 {@code deepseek-chat}。DeepSeek 兼容 OpenAI API 协议，
 * 继承 {@link AbstractOpenAiCompatibleProvider} 复用通用调用逻辑。
 * </p>
 * <p>
 * 与 {@link OpenAiProvider} 的差异仅在于 baseUrl 和 model 默认值不同，
 * API 协议完全兼容。
 * </p>
 */
public class DeepSeekProvider extends AbstractOpenAiCompatibleProvider {

    /**
     * 构造 DeepSeek 提供者。
     *
     * @param apiKey         DeepSeek API 密钥
     * @param baseUrl        API 基础 URL（默认 {@code https://api.deepseek.com/v1}）
     * @param model          模型名称（默认 {@code deepseek-chat}）
     * @param defaultOptions 默认调用选项
     */
    public DeepSeekProvider(String apiKey, String baseUrl, String model, LlmOptions defaultOptions) {
        super(apiKey, baseUrl, model, defaultOptions);
    }

    /**
     * 返回提供者标识。
     *
     * @return 固定返回 "deepseek"
     */
    @Override
    public String getProviderName() {
        return "deepseek";
    }
}