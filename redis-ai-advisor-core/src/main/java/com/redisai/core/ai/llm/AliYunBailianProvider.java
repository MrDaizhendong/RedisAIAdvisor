package com.redisai.core.ai.llm;

/**
 * 阿里云百炼（通义千问）提供者实现。
 * <p>
 * 调用阿里云百炼兼容 OpenAI 协议的 API（{@code https://dashscope.aliyuncs.com/compatible-mode/v1}），
 * 默认模型为 {@code qwen-plus}。继承 {@link AbstractOpenAiCompatibleProvider}
 * 复用 OpenAI 兼容协议的通用调用逻辑。
 * </p>
 */
public class AliYunBailianProvider extends AbstractOpenAiCompatibleProvider {

    /**
     * 构造阿里云百炼提供者。
     *
     * @param apiKey         百炼 API 密钥（DashScope API Key）
     * @param baseUrl        API 基础 URL（默认 {@code https://dashscope.aliyuncs.com/compatible-mode/v1}）
     * @param model          模型名称（默认 {@code qwen-plus}）
     * @param defaultOptions 默认调用选项
     */
    public AliYunBailianProvider(String apiKey, String baseUrl, String model, LlmOptions defaultOptions) {
        super(apiKey, baseUrl, model, defaultOptions);
    }

    /**
     * 返回提供者标识。
     *
     * @return 固定返回 "bailian"
     */
    @Override
    public String getProviderName() {
        return "bailian";
    }
}