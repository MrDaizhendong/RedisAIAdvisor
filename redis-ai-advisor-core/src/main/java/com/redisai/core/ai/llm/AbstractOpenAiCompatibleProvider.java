package com.redisai.core.ai.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.Map;

/**
 * OpenAI 兼容 API 的抽象基类。
 * <p>
 * 封装了 OpenAI 兼容协议（{@code /chat/completions}）的通用调用逻辑，
 * 包括请求构建、响应解析、异常处理等。OpenAI、DeepSeek、阿里云百炼、
 * llama.cpp 等兼容 OpenAI 协议的提供者均继承此类，仅需提供
 * apiKey、baseUrl、model 和 providerName。
 * </p>
 * <p>
 * 使用 Spring Boot 3.2+ 内置的 {@link RestClient} 进行 HTTP 调用。
 * </p>
 */
@Slf4j
public abstract class AbstractOpenAiCompatibleProvider implements LlmProvider {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    protected final String apiKey;
    protected final String baseUrl;
    protected final String model;
    protected final LlmOptions defaultOptions;
    protected final RestClient restClient;

    /**
     * 构造 OpenAI 兼容提供者。
     *
     * @param apiKey         API 密钥
     * @param baseUrl        API 基础 URL（如 {@code https://api.openai.com/v1}）
     * @param model          模型名称（如 {@code gpt-4o}）
     * @param defaultOptions 默认调用选项
     */
    protected AbstractOpenAiCompatibleProvider(String apiKey, String baseUrl, String model, LlmOptions defaultOptions) {
        this.apiKey = apiKey;
        this.baseUrl = baseUrl;
        this.model = model;
        this.defaultOptions = defaultOptions;
        this.restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .defaultHeader("Authorization", "Bearer " + apiKey)
                .defaultHeader("Content-Type", MediaType.APPLICATION_JSON_VALUE)
                .build();
    }

    /**
     * 同步聊天请求。
     * <p>
     * 调用 {@code POST {baseUrl}/chat/completions} 发送消息，
     * 解析响应 JSON 中的 {@code choices[0].message.content} 字段。
     * </p>
     *
     * @param messages 消息列表
     * @param options  调用选项，为 null 时使用默认选项
     * @return AI 响应文本
     */
    @Override
    public String chat(List<Message> messages, LlmOptions options) {
        LlmOptions opts = options != null ? options : defaultOptions;
        String requestBody = buildRequestBody(messages, opts);

        log.debug("{}: sending chat request to {}/chat/completions, model={}", getProviderName(), baseUrl, model);

        try {
            String response = restClient.post()
                    .uri("/chat/completions")
                    .body(requestBody)
                    .retrieve()
                    .onStatus(status -> status.isError(), (req, resp) -> {
                        String errorBody = new String(resp.getBody().readAllBytes());
                        log.error("{}: API error {}: {}", getProviderName(), resp.getStatusCode().value(), errorBody);
                        throw new RuntimeException(
                                String.format("%s API 调用失败（HTTP %d）：%s", getProviderName(), resp.getStatusCode().value(), errorBody));
                    })
                    .body(String.class);

            return extractContent(response);
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new RuntimeException(getProviderName() + " 网络请求异常：" + e.getMessage(), e);
        }
    }

    /**
     * 流式聊天请求（简化实现）。
     * <p>
     * 当前版本返回包含完整响应的单元素 Flux，非真流式。
     * 后续可优化为 SSE 解析实现真正的流式输出。
     * </p>
     *
     * @param messages 消息列表
     * @param options  调用选项
     * @return 包含完整响应的单元素 Flux
     */
    @Override
    public Flux<String> chatStream(List<Message> messages, LlmOptions options) {
        return Flux.just(chat(messages, options));
    }

    /**
     * 构建 JSON 请求体。
     *
     * @param messages 消息列表
     * @param options  调用选项
     * @return JSON 字符串
     */
    private String buildRequestBody(List<Message> messages, LlmOptions options) {
        try {
            List<Map<String, String>> messageList = messages.stream()
                    .map(m -> Map.of("role", m.role(), "content", m.content()))
                    .toList();

            Map<String, Object> body = Map.of(
                    "model", model,
                    "messages", messageList,
                    "temperature", options.temperature(),
                    "max_tokens", options.maxTokens()
            );

            return OBJECT_MAPPER.writeValueAsString(body);
        } catch (Exception e) {
            throw new RuntimeException(getProviderName() + " 构建请求体失败：" + e.getMessage(), e);
        }
    }

    /**
     * 从响应 JSON 中提取 AI 回复文本。
     * <p>
     * 解析路径：{@code choices[0].message.content}
     * </p>
     *
     * @param responseBody JSON 响应字符串
     * @return AI 回复文本
     */
    private String extractContent(String responseBody) {
        try {
            JsonNode root = OBJECT_MAPPER.readTree(responseBody);
            JsonNode choices = root.get("choices");
            if (choices == null || !choices.isArray() || choices.isEmpty()) {
                throw new RuntimeException(getProviderName() + " 响应中未找到 choices 字段");
            }
            JsonNode message = choices.get(0).get("message");
            if (message == null) {
                throw new RuntimeException(getProviderName() + " 响应中未找到 message 字段");
            }
            JsonNode content = message.get("content");
            if (content == null) {
                throw new RuntimeException(getProviderName() + " 响应中未找到 content 字段");
            }
            return content.asText();
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new RuntimeException(getProviderName() + " 解析响应失败：" + e.getMessage(), e);
        }
    }
}