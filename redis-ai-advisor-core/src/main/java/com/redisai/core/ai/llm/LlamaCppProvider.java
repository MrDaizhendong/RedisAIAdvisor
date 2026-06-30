package com.redisai.core.ai.llm;

/**
 * llama.cpp 提供者实现。
 * <p>
 * 调用 llama.cpp server 模式提供的 OpenAI 兼容 API，
 * 默认 baseUrl 为 {@code http://localhost:8081/v1}。
 * 继承 {@link AbstractOpenAiCompatibleProvider} 复用通用调用逻辑。
 * </p>
 * <p>
 * llama.cpp server 需以 {@code --api-key} 启动并配置 API Key 时，
 * 需在配置中提供对应的 apiKey；如未配置认证，apiKey 可为空字符串。
 * </p>
 */
public class LlamaCppProvider extends AbstractOpenAiCompatibleProvider {

    /**
     * 构造 llama.cpp 提供者。
     *
     * @param apiKey         API 密钥（llama.cpp 可能不需要，可为空字符串）
     * @param baseUrl        API 基础 URL（默认 {@code http://localhost:8081/v1}）
     * @param model          模型名称
     * @param defaultOptions 默认调用选项
     */
    public LlamaCppProvider(String apiKey, String baseUrl, String model, LlmOptions defaultOptions) {
        super(apiKey, baseUrl, model, defaultOptions);
    }

    /**
     * 返回提供者标识。
     *
     * @return 固定返回 "llamacpp"
     */
    @Override
    public String getProviderName() {
        return "llamacpp";
    }
}