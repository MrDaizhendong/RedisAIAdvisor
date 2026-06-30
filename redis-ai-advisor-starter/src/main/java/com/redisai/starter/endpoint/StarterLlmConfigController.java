package com.redisai.starter.endpoint;

import com.redisai.core.ai.llm.LlmOptions;
import com.redisai.core.ai.llm.LlmProvider;
import com.redisai.core.ai.llm.LlmProviderFactory;
import com.redisai.core.ai.llm.Message;
import com.redisai.core.config.RedisAiAdvisorProperties;
import com.redisai.core.storage.entity.LlmConfigEntity;
import com.redisai.core.storage.repository.LlmConfigRepository;
import com.redisai.starter.common.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * LLM 配置控制器（Starter 内嵌端点）。
 * <p>
 * 提供当前 LLM 配置查询和连接测试的 REST API。
 * 返回配置时自动屏蔽 API Key 等敏感信息（仅显示后 4 位）。
 * </p>
 */
@RestController
@RequestMapping("/api/redis-ai/llm")
@Tag(name = "llm-config", description = "LLM 配置 API")
public class StarterLlmConfigController {

    private static final Logger log = LoggerFactory.getLogger(StarterLlmConfigController.class);

    private final RedisAiAdvisorProperties advisorProperties;
    private final LlmProviderFactory llmProviderFactory;
    private final LlmConfigRepository llmConfigRepository;

    public StarterLlmConfigController(RedisAiAdvisorProperties advisorProperties,
                                      LlmProviderFactory llmProviderFactory,
                                      LlmConfigRepository llmConfigRepository) {
        this.advisorProperties = advisorProperties;
        this.llmProviderFactory = llmProviderFactory;
        this.llmConfigRepository = llmConfigRepository;
    }

    /**
     * 获取当前 LLM 配置（已屏蔽敏感信息）。
     *
     * @return LLM 配置信息
     */
    @GetMapping("/config")
    @Operation(summary = "获取当前 LLM 配置", description = "返回当前 LLM 配置（API Key 已屏蔽）")
    public Result<Map<String, Object>> getConfig() {
        log.info("查询 LLM 配置");
        try {
            RedisAiAdvisorProperties.LlmConfig llmConfig = advisorProperties.getLlm();
            Map<String, Object> config = new HashMap<>();

            config.put("provider", llmConfig.getProvider());
            config.put("responseCacheEnabled", llmConfig.isResponseCacheEnabled());
            config.put("responseCacheTtlHours", llmConfig.getResponseCacheTtlHours());

            if ("cloud".equals(llmConfig.getProvider())) {
                RedisAiAdvisorProperties.LlmConfig.CloudConfig cloud = llmConfig.getCloud();
                config.put("modelProvider", cloud.getModelProvider());
                config.put("cloud", buildCloudConfig(cloud));
            }

            if ("local".equals(llmConfig.getProvider())) {
                RedisAiAdvisorProperties.LlmConfig.LocalConfig local = llmConfig.getLocal();
                config.put("modelProvider", local.getModelProvider());
                config.put("local", buildLocalConfig(local));
            }

            return Result.success(config);
        } catch (Exception e) {
            log.error("查询 LLM 配置失败: {}", e.getMessage(), e);
            return Result.error(500, "查询 LLM 配置失败: " + e.getMessage());
        }
    }

    /**
     * 保存 LLM 配置到数据库。
     * <p>
     * 支持两种请求格式：
     * <ul>
     *   <li><b>LLM 配置</b>：包含 {@code provider} 字段，按原有逻辑映射为
     *       {@code llm.} 前缀的键存入 {@code llm_config} 表。</li>
     *   <li><b>通用键值对配置</b>：键名直接作为 {@code configKey}（如
     *       {@code rag.enabled}、{@code rag.local-docs-path}），值作为
     *       {@code configValue} 存入 {@code llm_config} 表。</li>
     * </ul>
     * 保存完成后清空 {@link LlmProviderFactory} 的 Provider 缓存，
     * 使下次 AI 调用时重新加载配置。
     * </p>
     *
     * @param requestBody 前端传入的配置参数（LLM 配置或通用键值对）
     * @return 保存结果
     */
    @PostMapping("/config")
    @Operation(summary = "保存配置", description = "支持 LLM 配置和通用键值对配置（如 RAG 配置），存入数据库并清空 Provider 缓存")
    public Result<String> saveConfig(@RequestBody Map<String, Object> requestBody) {
        log.info("保存配置: 收到 {} 个字段", requestBody.size());

        try {
            if (requestBody.containsKey("provider")) {
                return saveLlmConfig(requestBody);
            } else {
                return saveKeyValueConfigs(requestBody);
            }
        } catch (Exception e) {
            log.error("保存配置失败: {}", e.getMessage(), e);
            return Result.error(500, "保存配置失败: " + e.getMessage());
        }
    }

    /**
     * 保存 LLM 配置（原有逻辑提取）。
     * <p>
     * 将 Map 中的字段映射为 {@code llm.} 前缀的键存入数据库，
     * 先删除所有已有的 LLM 配置再全量替换。
     * </p>
     *
     * @param requestBody LLM 配置键值对
     * @return 保存结果
     */
    private Result<String> saveLlmConfig(Map<String, Object> requestBody) {
        String provider = String.valueOf(requestBody.get("provider"));
        String modelProvider = String.valueOf(requestBody.getOrDefault("modelProvider", ""));
        String baseUrl = String.valueOf(requestBody.getOrDefault("baseUrl", ""));
        String apiKey = String.valueOf(requestBody.getOrDefault("apiKey", ""));
        String model = String.valueOf(requestBody.getOrDefault("model", ""));
        double temperature = toDouble(requestBody.get("temperature"), 0.3);
        int maxTokens = toInt(requestBody.get("maxTokens"), 4096);
        int timeoutSeconds = toInt(requestBody.get("timeoutSeconds"), 60);

        log.info("保存 LLM 配置: provider={}, modelProvider={}, baseUrl={}, model={}",
                provider, modelProvider, baseUrl, model);

        List<LlmConfigEntity> entities = new ArrayList<>();

        entities.add(buildConfig("llm.provider", provider, "LLM 提供者类型"));

        if ("cloud".equals(provider)) {
            entities.add(buildConfig("llm.cloud.model-provider", modelProvider, "云端模型提供者"));
            String prefix = "llm.cloud." + modelProvider;
            entities.add(buildConfig(prefix + ".api-key", apiKey, "API Key"));
            entities.add(buildConfig(prefix + ".base-url", baseUrl, "API 基础 URL"));
            entities.add(buildConfig(prefix + ".model", model, "模型名称"));
            entities.add(buildConfig(prefix + ".temperature", String.valueOf(temperature), "生成温度"));
            entities.add(buildConfig(prefix + ".max-tokens", String.valueOf(maxTokens), "最大 Token 数"));
            entities.add(buildConfig(prefix + ".timeout-seconds", String.valueOf(timeoutSeconds), "超时时间(秒)"));
        } else if ("local".equals(provider)) {
            entities.add(buildConfig("llm.local.model-provider", modelProvider, "本地模型提供者"));
            String prefix = "llm.local." + modelProvider;
            entities.add(buildConfig(prefix + ".base-url", baseUrl, "API 基础 URL"));
            entities.add(buildConfig(prefix + ".model", model, "模型名称"));
            entities.add(buildConfig(prefix + ".temperature", String.valueOf(temperature), "生成温度"));
            entities.add(buildConfig(prefix + ".timeout-seconds", String.valueOf(timeoutSeconds), "超时时间(秒)"));
        }

        List<LlmConfigEntity> existing = llmConfigRepository.findByConfigKeyStartingWith("llm.");
        if (!existing.isEmpty()) {
            llmConfigRepository.deleteAll(existing);
            log.info("已清除 {} 条旧的 LLM 配置", existing.size());
        }
        llmConfigRepository.saveAll(entities);

        llmProviderFactory.clearCache();

        log.info("LLM 配置保存成功: {} 条记录", entities.size());
        return Result.success("配置已保存");
    }

    /**
     * 保存通用键值对配置（如 RAG 配置）。
     *
     * @param requestBody 通用键值对配置
     * @return 保存结果
     */
    private Result<String> saveKeyValueConfigs(Map<String, Object> requestBody) {
        String prefix = null;
        for (String key : requestBody.keySet()) {
            int dotIndex = key.indexOf('.');
            if (dotIndex > 0) {
                prefix = key.substring(0, dotIndex + 1);
                break;
            }
        }

        if (prefix == null) {
            log.warn("无法识别配置键前缀，请求体: {}", requestBody);
            return Result.error(400, "无法识别配置键前缀，请使用带前缀的键名（如 rag.xxx）");
        }

        log.info("保存 {} 配置: {} 个字段", prefix, requestBody.size());

        List<LlmConfigEntity> entities = new ArrayList<>();
        for (Map.Entry<String, Object> entry : requestBody.entrySet()) {
            String value = entry.getValue() != null ? String.valueOf(entry.getValue()) : "";
            entities.add(buildConfig(entry.getKey(), value, prefix + "配置项"));
        }

        List<LlmConfigEntity> existing = llmConfigRepository.findByConfigKeyStartingWith(prefix);
        if (!existing.isEmpty()) {
            llmConfigRepository.deleteAll(existing);
            log.info("已清除 {} 条旧的 {} 配置", existing.size(), prefix);
        }
        llmConfigRepository.saveAll(entities);

        llmProviderFactory.clearCache();

        log.info("{} 配置保存成功: {} 条记录", prefix, entities.size());
        return Result.success("配置已保存");
    }

    /**
     * 安全地将 Object 转换为 double。
     */
    private double toDouble(Object value, double defaultValue) {
        if (value == null) return defaultValue;
        try {
            return Double.parseDouble(String.valueOf(value));
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }

    /**
     * 安全地将 Object 转换为 int。
     */
    private int toInt(Object value, int defaultValue) {
        if (value == null) return defaultValue;
        try {
            String s = String.valueOf(value);
            if (s.contains(".")) {
                return (int) Double.parseDouble(s);
            }
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }

    /**
     * 构建单条配置实体。
     *
     * @param key         配置键
     * @param value       配置值
     * @param description 配置说明
     * @return LlmConfigEntity 实例
     */
    private LlmConfigEntity buildConfig(String key, String value, String description) {
        return LlmConfigEntity.builder()
                .configKey(key)
                .configValue(value != null ? value : "")
                .description(description)
                .build();
    }

    /**
     * 测试 LLM 连接。
     *
     * @return 测试结果
     */
    @PostMapping("/test-connection")
    @Operation(summary = "测试 LLM 连接", description = "发送 Ping 消息验证 API Key 和网络连接是否正常")
    public Result<Map<String, String>> testConnection() {
        log.info("测试 LLM 连接");
        try {
            LlmProvider provider = llmProviderFactory.getProvider();
            LlmOptions options = LlmOptions.defaultOptions();
            List<Message> messages = List.of(Message.user("Hello, please reply with 'OK'."));

            long startTime = System.currentTimeMillis();
            String response = provider.chat(messages, options);
            long elapsed = System.currentTimeMillis() - startTime;

            Map<String, String> result = new HashMap<>();
            result.put("status", "success");
            result.put("provider", provider.getProviderName());
            result.put("response", response);
            result.put("latencyMs", String.valueOf(elapsed));

            log.info("LLM 连接测试成功: provider={}, latency={}ms", provider.getProviderName(), elapsed);
            return Result.success(result);

        } catch (Exception e) {
            log.error("LLM 连接测试失败: {}", e.getMessage(), e);
            return Result.error(500, "LLM 连接测试失败: " + e.getMessage());
        }
    }

    /**
     * 构建云端配置（屏蔽 API Key）。
     */
    private Map<String, Object> buildCloudConfig(RedisAiAdvisorProperties.LlmConfig.CloudConfig cloud) {
        Map<String, Object> config = new HashMap<>();
        String modelProvider = cloud.getModelProvider();

        if ("openai".equals(modelProvider)) {
            RedisAiAdvisorProperties.LlmConfig.CloudConfig.OpenAiConfig openai = cloud.getOpenai();
            config.put("model", openai.getModel());
            config.put("baseUrl", openai.getBaseUrl());
            config.put("apiKey", maskApiKey(openai.getApiKey()));
            config.put("timeoutSeconds", openai.getTimeoutSeconds());
            config.put("maxTokens", openai.getMaxTokens());
            config.put("temperature", openai.getTemperature());
        } else if ("deepseek".equals(modelProvider)) {
            RedisAiAdvisorProperties.LlmConfig.CloudConfig.DeepSeekConfig deepseek = cloud.getDeepseek();
            config.put("model", deepseek.getModel());
            config.put("baseUrl", deepseek.getBaseUrl());
            config.put("apiKey", maskApiKey(deepseek.getApiKey()));
            config.put("timeoutSeconds", deepseek.getTimeoutSeconds());
            config.put("maxTokens", deepseek.getMaxTokens());
            config.put("temperature", deepseek.getTemperature());
        } else if ("bailian".equals(modelProvider)) {
            RedisAiAdvisorProperties.LlmConfig.CloudConfig.BailianConfig bailian = cloud.getBailian();
            config.put("model", bailian.getModel());
            config.put("baseUrl", bailian.getBaseUrl());
            config.put("apiKey", maskApiKey(bailian.getApiKey()));
            config.put("timeoutSeconds", bailian.getTimeoutSeconds());
            config.put("maxTokens", bailian.getMaxTokens());
            config.put("temperature", bailian.getTemperature());
        }

        return config;
    }

    /**
     * 构建本地配置。
     */
    private Map<String, Object> buildLocalConfig(RedisAiAdvisorProperties.LlmConfig.LocalConfig local) {
        Map<String, Object> config = new HashMap<>();
        String modelProvider = local.getModelProvider();

        if ("ollama".equals(modelProvider)) {
            RedisAiAdvisorProperties.LlmConfig.LocalConfig.OllamaConfig ollama = local.getOllama();
            config.put("model", ollama.getModel());
            config.put("baseUrl", ollama.getBaseUrl());
            config.put("timeoutSeconds", ollama.getTimeoutSeconds());
            config.put("temperature", ollama.getTemperature());
        } else if ("llamacpp".equals(modelProvider)) {
            RedisAiAdvisorProperties.LlmConfig.LocalConfig.LlamaCppConfig llamacpp = local.getLlamacpp();
            config.put("model", llamacpp.getModel());
            config.put("baseUrl", llamacpp.getBaseUrl());
            config.put("timeoutSeconds", llamacpp.getTimeoutSeconds());
            config.put("temperature", llamacpp.getTemperature());
        }

        return config;
    }

    /**
     * 屏蔽 API Key，仅显示后 4 位。
     */
    private String maskApiKey(String apiKey) {
        if (apiKey == null || apiKey.isBlank()) {
            return "未配置";
        }
        if (apiKey.length() <= 4) {
            return "***";
        }
        return "***" + apiKey.substring(apiKey.length() - 4);
    }
}