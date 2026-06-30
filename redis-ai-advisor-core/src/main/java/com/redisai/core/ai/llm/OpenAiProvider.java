package com.redisai.core.ai.llm;

/**
 * OpenAI 提供者实现。
 * <p>
 * 调用 OpenAI 官方 API（{@code https://api.openai.com/v1}），
 * 默认模型为 {@code gpt-4o}。继承 {@link AbstractOpenAiCompatibleProvider}
 * 复用 OpenAI 兼容协议的通用调用逻辑。
 * </p>
 * <p>
 * 差异点：仅需在构造时指定 apiKey、baseUrl、model 和 defaultOptions，
 * 调用逻辑完全由基类提供。
 * </p>
 */
public class OpenAiProvider extends AbstractOpenAiCompatibleProvider {

    /**
     * 构造 OpenAI 提供者。
     *
     * @param apiKey         OpenAI API 密钥
     * @param baseUrl        API 基础 URL
     * @param model          模型名称
     * @param defaultOptions 默认调用选项
     */
    public OpenAiProvider(String apiKey, String baseUrl, String model, LlmOptions defaultOptions) {
        super(apiKey, baseUrl, model, defaultOptions);
    }

    /**
     * 返回提供者标识。
     *
     * @return 固定返回 "openai"
     */
    @Override
    public String getProviderName() {
        return "openai";
    }
}