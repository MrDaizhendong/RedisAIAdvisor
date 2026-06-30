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
 * Ollama 本地模型提供者实现。
 * <p>
 * 调用 Ollama 本地 API（{@code {baseUrl}/api/chat}），
 * 使用 Ollama 原生 API 格式（非 OpenAI 兼容协议），
 * 因此不继承 {@link AbstractOpenAiCompatibleProvider}。
 * </p>
 * <p>
 * Ollama 是本地运行的 LLM 推理服务，无需 API Key，
 * 默认模型为 {@code qwen2.5:14b}。
 * </p>
 */
@Slf4j
public class OllamaProvider implements LlmProvider {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private final String baseUrl;
    private final String model;
    private final LlmOptions defaultOptions;
    private final RestClient restClient;

    /**
     * 构造 Ollama 提供者。
     *
     * @param baseUrl        Ollama 服务地址（默认 {@code http://localhost:11434}）
     * @param model          模型名称（默认 {@code qwen2.5:14b}）
     * @param defaultOptions 默认调用选项
     */
    public OllamaProvider(String baseUrl, String model, LlmOptions defaultOptions) {
        this.baseUrl = baseUrl;
        this.model = model;
        this.defaultOptions = defaultOptions;
        this.restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .defaultHeader("Content-Type", MediaType.APPLICATION_JSON_VALUE)
                .build();
    }

    /**
     * 同步聊天请求。
     * <p>
     * 调用 {@code POST {baseUrl}/api/chat} 发送消息，
     * 解析响应 JSON 中的 {@code message.content} 字段。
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

        log.debug("ollama: sending chat request to {}/api/chat, model={}", baseUrl, model);

        try {
            String response = restClient.post()
                    .uri("/api/chat")
                    .body(requestBody)
                    .retrieve()
                    .onStatus(status -> status.isError(), (req, resp) -> {
                        String errorBody = new String(resp.getBody().readAllBytes());
                        log.error("ollama: API error {}: {}", resp.getStatusCode().value(), errorBody);
                        throw new RuntimeException(
                                String.format("Ollama API 调用失败（HTTP %d）：%s", resp.getStatusCode().value(), errorBody));
                    })
                    .body(String.class);

            return extractContent(response);
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new RuntimeException("Ollama 网络请求异常：" + e.getMessage(), e);
        }
    }

    /**
     * 流式聊天请求（简化实现）。
     * <p>
     * 当前版本返回包含完整响应的单元素 Flux，非真流式。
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
     * 返回提供者标识。
     *
     * @return 固定返回 "ollama"
     */
    @Override
    public String getProviderName() {
        return "ollama";
    }

    /**
     * 构建 Ollama API 请求体。
     * <p>
     * Ollama 的请求格式为：
     * <pre>{@code
     * {
     *   "model": "qwen2.5:14b",
     *   "messages": [{"role": "user", "content": "..."}],
     *   "stream": false,
     *   "options": { "temperature": 0.3 }
     * }
     * }</pre>
     * </p>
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
                    "stream", false,
                    "options", Map.of("temperature", options.temperature())
            );

            return OBJECT_MAPPER.writeValueAsString(body);
        } catch (Exception e) {
            throw new RuntimeException("Ollama 构建请求体失败：" + e.getMessage(), e);
        }
    }

    /**
     * 从响应 JSON 中提取 AI 回复文本。
     * <p>
     * Ollama 响应格式：{@code {"message": {"content": "..."}}}
     * </p>
     *
     * @param responseBody JSON 响应字符串
     * @return AI 回复文本
     */
    private String extractContent(String responseBody) {
        try {
            JsonNode root = OBJECT_MAPPER.readTree(responseBody);
            JsonNode message = root.get("message");
            if (message == null) {
                throw new RuntimeException("Ollama 响应中未找到 message 字段");
            }
            JsonNode content = message.get("content");
            if (content == null) {
                throw new RuntimeException("Ollama 响应中未找到 content 字段");
            }
            return content.asText();
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new RuntimeException("Ollama 解析响应失败：" + e.getMessage(), e);
        }
    }
}