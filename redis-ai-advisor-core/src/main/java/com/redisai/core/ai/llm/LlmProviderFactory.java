package com.redisai.core.ai.llm;

import com.redisai.core.config.RedisAiAdvisorProperties;
import com.redisai.core.storage.entity.LlmConfigEntity;
import com.redisai.core.storage.repository.LlmConfigRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * LLM 提供者工厂类。
 * <p>
 * 根据配置 {@link RedisAiAdvisorProperties.LlmConfig} 动态创建和切换
 * LLM 提供者实例。内部使用 {@link ConcurrentHashMap} 缓存已创建的提供者，
 * 避免重复创建，支持惰性初始化。
 * </p>
 * <p>
 * 缓存 key 格式：{@code "cloud:openai"}、{@code "local:ollama"} 等，
 * 由 provider 类型（cloud/local）和 model-provider 拼接而成。
 * </p>
 */
@Slf4j
@Component
public class LlmProviderFactory {

    private final RedisAiAdvisorProperties properties;
    private final LlmConfigRepository llmConfigRepository;

    /** 提供者缓存，key 格式为 "cloud:openai" / "local:ollama" */
    private final Map<String, LlmProvider> providerCache = new ConcurrentHashMap<>();

    /** 标记数据库配置是否已加载到 properties 中 */
    private volatile boolean dbConfigLoaded = false;

    public LlmProviderFactory(RedisAiAdvisorProperties properties,
                              LlmConfigRepository llmConfigRepository) {
        this.properties = properties;
        this.llmConfigRepository = llmConfigRepository;
    }

    /**
     * 清空 LLM 提供者缓存。
     * <p>
     * 配置更新后调用此方法，同时重置数据库配置加载标记，
     * 使下次 {@link #getProvider()} 重新从数据库加载配置并创建新的提供者实例。
     * </p>
     */
    public void clearCache() {
        providerCache.clear();
        dbConfigLoaded = false;
        log.info("LLM Provider 缓存已清空");
    }

    /**
     * 确保数据库配置已加载到 properties 中，但不创建 Provider 实例。
     * <p>
     * 供 {@code LlmConfigController.getConfig()} 等读取配置的端点使用，
     * 避免因调用 {@link #getProvider()} 而产生不必要的 Provider 创建开销。
     * 如果数据库配置已加载，此方法为空操作。
     * </p>
     */
    public void ensureConfigLoaded() {
        if (!dbConfigLoaded) {
            loadConfigFromDatabase();
            dbConfigLoaded = true;
        }
    }

    /**
     * 获取当前配置对应的 LLM 提供者实例。
     * <p>
     * 优先从数据库加载用户自定义配置；若数据库无配置，则使用 application.yml 默认值。
     * 根据 {@code llm.provider} 和对应层级的 {@code model-provider} 拼接缓存 key，
     * 惰性创建并缓存。
     * </p>
     *
     * @return LlmProvider 实例
     */
    public LlmProvider getProvider() {
        if (!dbConfigLoaded) {
            loadConfigFromDatabase();
            dbConfigLoaded = true;
        }

        RedisAiAdvisorProperties.LlmConfig llmConfig = properties.getLlm();
        String providerType = llmConfig.getProvider(); // "cloud" or "local"
        String modelProvider;

        if ("cloud".equals(providerType)) {
            modelProvider = llmConfig.getCloud().getModelProvider();
        } else if ("local".equals(providerType)) {
            modelProvider = llmConfig.getLocal().getModelProvider();
        } else {
            throw new IllegalArgumentException("Unsupported LLM provider type: " + providerType);
        }

        String cacheKey = providerType + ":" + modelProvider;
        return providerCache.computeIfAbsent(cacheKey, this::createProvider);
    }

    /**
     * 从数据库加载用户自定义 LLM 配置，合并到 properties 中。
     * <p>
     * 查询 llm_config 表中所有以 "llm." 为前缀的配置项，按 key 映射到
     * {@link RedisAiAdvisorProperties.LlmConfig} 的对应字段。
     * 如果数据库中没有配置，则不做任何修改，使用 application.yml 默认值。
     * </p>
     */
    private void loadConfigFromDatabase() {
        List<LlmConfigEntity> configs = llmConfigRepository.findByConfigKeyStartingWith("llm.");
        if (configs.isEmpty()) {
            log.debug("数据库中无 LLM 用户配置，使用 application.yml 默认值");
            return;
        }

        Map<String, String> map = configs.stream()
                .collect(Collectors.toMap(LlmConfigEntity::getConfigKey, LlmConfigEntity::getConfigValue));

        log.info("从数据库加载 LLM 配置: {} 条记录", map.size());

        RedisAiAdvisorProperties.LlmConfig llm = properties.getLlm();

        // 1. provider 类型
        if (map.containsKey("llm.provider")) {
            llm.setProvider(map.get("llm.provider"));
        }
        String provider = llm.getProvider();

        if ("cloud".equals(provider)) {
            mergeCloudConfig(llm, map);
        } else if ("local".equals(provider)) {
            mergeLocalConfig(llm, map);
        }
    }

    /**
     * 合并云端配置到 properties。
     */
    private void mergeCloudConfig(RedisAiAdvisorProperties.LlmConfig llm, Map<String, String> map) {
        if (map.containsKey("llm.cloud.model-provider")) {
            llm.getCloud().setModelProvider(map.get("llm.cloud.model-provider"));
        }
        String modelProvider = llm.getCloud().getModelProvider();
        String prefix = "llm.cloud." + modelProvider + ".";

        switch (modelProvider) {
            case "openai" -> {
                RedisAiAdvisorProperties.LlmConfig.CloudConfig.OpenAiConfig c = llm.getCloud().getOpenai();
                if (map.containsKey(prefix + "api-key")) c.setApiKey(map.get(prefix + "api-key"));
                if (map.containsKey(prefix + "base-url")) c.setBaseUrl(map.get(prefix + "base-url"));
                if (map.containsKey(prefix + "model")) c.setModel(map.get(prefix + "model"));
                if (map.containsKey(prefix + "temperature")) c.setTemperature(Double.parseDouble(map.get(prefix + "temperature")));
                if (map.containsKey(prefix + "max-tokens")) c.setMaxTokens(Integer.parseInt(map.get(prefix + "max-tokens")));
                if (map.containsKey(prefix + "timeout-seconds")) c.setTimeoutSeconds(Integer.parseInt(map.get(prefix + "timeout-seconds")));
            }
            case "deepseek" -> {
                RedisAiAdvisorProperties.LlmConfig.CloudConfig.DeepSeekConfig c = llm.getCloud().getDeepseek();
                if (map.containsKey(prefix + "api-key")) c.setApiKey(map.get(prefix + "api-key"));
                if (map.containsKey(prefix + "base-url")) c.setBaseUrl(map.get(prefix + "base-url"));
                if (map.containsKey(prefix + "model")) c.setModel(map.get(prefix + "model"));
                if (map.containsKey(prefix + "temperature")) c.setTemperature(Double.parseDouble(map.get(prefix + "temperature")));
                if (map.containsKey(prefix + "max-tokens")) c.setMaxTokens(Integer.parseInt(map.get(prefix + "max-tokens")));
                if (map.containsKey(prefix + "timeout-seconds")) c.setTimeoutSeconds(Integer.parseInt(map.get(prefix + "timeout-seconds")));
            }
            case "bailian" -> {
                RedisAiAdvisorProperties.LlmConfig.CloudConfig.BailianConfig c = llm.getCloud().getBailian();
                if (map.containsKey(prefix + "api-key")) c.setApiKey(map.get(prefix + "api-key"));
                if (map.containsKey(prefix + "base-url")) c.setBaseUrl(map.get(prefix + "base-url"));
                if (map.containsKey(prefix + "model")) c.setModel(map.get(prefix + "model"));
                if (map.containsKey(prefix + "temperature")) c.setTemperature(Double.parseDouble(map.get(prefix + "temperature")));
                if (map.containsKey(prefix + "max-tokens")) c.setMaxTokens(Integer.parseInt(map.get(prefix + "max-tokens")));
                if (map.containsKey(prefix + "timeout-seconds")) c.setTimeoutSeconds(Integer.parseInt(map.get(prefix + "timeout-seconds")));
            }
        }
    }

    /**
     * 合并本地配置到 properties。
     */
    private void mergeLocalConfig(RedisAiAdvisorProperties.LlmConfig llm, Map<String, String> map) {
        if (map.containsKey("llm.local.model-provider")) {
            llm.getLocal().setModelProvider(map.get("llm.local.model-provider"));
        }
        String modelProvider = llm.getLocal().getModelProvider();
        String prefix = "llm.local." + modelProvider + ".";

        switch (modelProvider) {
            case "ollama" -> {
                RedisAiAdvisorProperties.LlmConfig.LocalConfig.OllamaConfig c = llm.getLocal().getOllama();
                if (map.containsKey(prefix + "base-url")) c.setBaseUrl(map.get(prefix + "base-url"));
                if (map.containsKey(prefix + "model")) c.setModel(map.get(prefix + "model"));
                if (map.containsKey(prefix + "temperature")) c.setTemperature(Double.parseDouble(map.get(prefix + "temperature")));
                if (map.containsKey(prefix + "timeout-seconds")) c.setTimeoutSeconds(Integer.parseInt(map.get(prefix + "timeout-seconds")));
            }
            case "llamacpp" -> {
                RedisAiAdvisorProperties.LlmConfig.LocalConfig.LlamaCppConfig c = llm.getLocal().getLlamacpp();
                if (map.containsKey(prefix + "base-url")) c.setBaseUrl(map.get(prefix + "base-url"));
                if (map.containsKey(prefix + "model")) c.setModel(map.get(prefix + "model"));
                if (map.containsKey(prefix + "temperature")) c.setTemperature(Double.parseDouble(map.get(prefix + "temperature")));
                if (map.containsKey(prefix + "timeout-seconds")) c.setTimeoutSeconds(Integer.parseInt(map.get(prefix + "timeout-seconds")));
            }
        }
    }

    /**
     * 根据缓存 key 创建对应的 LlmProvider 实例。
     * <p>
     * 解析 key 格式为 "providerType:modelProvider"，从中提取
     * 对应的配置信息（API Key、Base URL、Model 等）并构造 Provider。
     * 云端提供者（openai/deepseek/bailian）和 llama.cpp 复用
     * {@link AbstractOpenAiCompatibleProvider} 基类，
     * Ollama 使用独立实现。
     * </p>
     *
     * @param key 缓存 key，格式为 "cloud:openai" / "local:ollama"
     * @return 新创建的 LlmProvider 实例
     * @throws IllegalArgumentException 不支持的提供者类型
     */
    private LlmProvider createProvider(String key) {
        String[] parts = key.split(":", 2);
        if (parts.length != 2) {
            throw new IllegalArgumentException("Invalid provider cache key: " + key);
        }
        String providerType = parts[0];
        String modelProvider = parts[1];

        log.info("Creating LlmProvider for: {}", key);
        RedisAiAdvisorProperties.LlmConfig llmConfig = properties.getLlm();

        return switch (providerType) {
            case "cloud" -> createCloudProvider(llmConfig, modelProvider);
            case "local" -> createLocalProvider(llmConfig, modelProvider);
            default -> throw new IllegalArgumentException("不支持的 LLM 提供者类型: " + providerType);
        };
    }

    /**
     * 创建云端 LLM 提供者。
     *
     * @param llmConfig     LLM 配置
     * @param modelProvider 模型提供者名称（openai / deepseek / bailian）
     * @return LlmProvider 实例
     */
    private LlmProvider createCloudProvider(
            RedisAiAdvisorProperties.LlmConfig llmConfig, String modelProvider) {

        LlmOptions options = buildLlmOptions(llmConfig, "cloud", modelProvider);

        return switch (modelProvider) {
            case "openai" -> {
                RedisAiAdvisorProperties.LlmConfig.CloudConfig.OpenAiConfig c = llmConfig.getCloud().getOpenai();
                yield new OpenAiProvider(c.getApiKey(), c.getBaseUrl(), c.getModel(), options);
            }
            case "deepseek" -> {
                RedisAiAdvisorProperties.LlmConfig.CloudConfig.DeepSeekConfig c = llmConfig.getCloud().getDeepseek();
                yield new DeepSeekProvider(c.getApiKey(), c.getBaseUrl(), c.getModel(), options);
            }
            case "bailian" -> {
                RedisAiAdvisorProperties.LlmConfig.CloudConfig.BailianConfig c = llmConfig.getCloud().getBailian();
                yield new AliYunBailianProvider(c.getApiKey(), c.getBaseUrl(), c.getModel(), options);
            }
            default ->
                throw new IllegalArgumentException("不支持的云端模型提供者: " + modelProvider);
        };
    }

    /**
     * 创建本地 LLM 提供者。
     *
     * @param llmConfig     LLM 配置
     * @param modelProvider 模型提供者名称（ollama / llamacpp）
     * @return LlmProvider 实例
     */
    private LlmProvider createLocalProvider(
            RedisAiAdvisorProperties.LlmConfig llmConfig, String modelProvider) {

        LlmOptions options = buildLlmOptions(llmConfig, "local", modelProvider);

        return switch (modelProvider) {
            case "ollama" -> {
                RedisAiAdvisorProperties.LlmConfig.LocalConfig.OllamaConfig c = llmConfig.getLocal().getOllama();
                yield new OllamaProvider(c.getBaseUrl(), c.getModel(), options);
            }
            case "llamacpp" -> {
                RedisAiAdvisorProperties.LlmConfig.LocalConfig.LlamaCppConfig c = llmConfig.getLocal().getLlamacpp();
                yield new LlamaCppProvider("", c.getBaseUrl(), c.getModel(), options);
            }
            default ->
                throw new IllegalArgumentException("不支持的本地模型提供者: " + modelProvider);
        };
    }

    /**
     * 根据配置构建 LlmOptions。
     * <p>
     * 从对应的配置子节点中读取 temperature、maxTokens、timeoutSeconds
     * 并封装为 LlmOptions 实例。
     * </p>
     *
     * @param llmConfig     LLM 配置
     * @param providerType  提供者类型（cloud/local）
     * @param modelProvider 模型提供者（openai/deepseek/bailian/ollama/llamacpp）
     * @return LlmOptions 实例
     */
    private LlmOptions buildLlmOptions(
            RedisAiAdvisorProperties.LlmConfig llmConfig,
            String providerType,
            String modelProvider) {

        if ("cloud".equals(providerType)) {
            return switch (modelProvider) {
                case "openai" -> {
                    RedisAiAdvisorProperties.LlmConfig.CloudConfig.OpenAiConfig c = llmConfig.getCloud().getOpenai();
                    yield new LlmOptions(c.getTemperature(), c.getMaxTokens(), c.getTimeoutSeconds());
                }
                case "deepseek" -> {
                    RedisAiAdvisorProperties.LlmConfig.CloudConfig.DeepSeekConfig c = llmConfig.getCloud().getDeepseek();
                    yield new LlmOptions(c.getTemperature(), c.getMaxTokens(), c.getTimeoutSeconds());
                }
                case "bailian" -> {
                    RedisAiAdvisorProperties.LlmConfig.CloudConfig.BailianConfig c = llmConfig.getCloud().getBailian();
                    yield new LlmOptions(c.getTemperature(), c.getMaxTokens(), c.getTimeoutSeconds());
                }
                default -> throw new IllegalArgumentException("Unsupported cloud model provider: " + modelProvider);
            };
        } else if ("local".equals(providerType)) {
            return switch (modelProvider) {
                case "ollama" -> {
                    RedisAiAdvisorProperties.LlmConfig.LocalConfig.OllamaConfig c = llmConfig.getLocal().getOllama();
                    yield new LlmOptions(c.getTemperature(), 4096, c.getTimeoutSeconds());
                }
                case "llamacpp" -> {
                    RedisAiAdvisorProperties.LlmConfig.LocalConfig.LlamaCppConfig c = llmConfig.getLocal().getLlamacpp();
                    yield new LlmOptions(c.getTemperature(), 4096, c.getTimeoutSeconds());
                }
                default -> throw new IllegalArgumentException("Unsupported local model provider: " + modelProvider);
            };
        }
        throw new IllegalArgumentException("Unsupported provider type: " + providerType);
    }
}