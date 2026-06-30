package com.redisai.core.ai.llm;

/**
 * LLM 调用选项，封装模型推理时常用的可调参数。
 * <p>
 * 使用 Java 21 Record 实现，天然不可变，适合作为参数对象传递。
 * </p>
 *
 * @param temperature     生成温度（0-2），值越低输出越确定，越高越随机，默认 0.3
 * @param maxTokens       单次生成的最大 Token 数，默认 4096
 * @param timeoutSeconds  请求超时时间（秒），默认 60
 */
public record LlmOptions(
        double temperature,
        int maxTokens,
        int timeoutSeconds
) {

    /**
     * 紧凑构造器，确保参数合法。
     */
    public LlmOptions {
        if (temperature < 0 || temperature > 2) {
            throw new IllegalArgumentException("temperature must be between 0 and 2, got: " + temperature);
        }
        if (maxTokens <= 0) {
            throw new IllegalArgumentException("maxTokens must be positive, got: " + maxTokens);
        }
        if (timeoutSeconds <= 0) {
            throw new IllegalArgumentException("timeoutSeconds must be positive, got: " + timeoutSeconds);
        }
    }

    /**
     * 返回全部默认值的 LlmOptions 实例。
     *
     * @return 默认选项（temperature=0.3, maxTokens=4096, timeoutSeconds=60）
     */
    public static LlmOptions defaultOptions() {
        return new LlmOptions(0.3, 4096, 60);
    }
}