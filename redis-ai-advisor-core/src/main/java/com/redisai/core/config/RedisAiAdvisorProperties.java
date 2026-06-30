package com.redisai.core.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

/**
 * Redis AI Advisor 全部配置属性类。
 * <p>
 * 使用 {@code @ConfigurationProperties(prefix = "redis-ai-advisor")} 绑定
 * application.yml 中所有以 {@code redis-ai-advisor} 为前缀的配置项。
 * 由 {@code @EnableConfigurationProperties} 或自动配置类激活。
 * </p>
 * <p>
 * 设计决策：LlmConfig 和 RagConfig 作为本类的静态内部类，而非独立文件，
 * 减少类文件数量，符合 Starter 轻量化原则，且配置集中便于管理。
 * </p>
 */
@Data
@ConfigurationProperties(prefix = "redis-ai-advisor")
public class RedisAiAdvisorProperties {

    /** 全局开关，关闭后所有 AI 功能停止 */
    private boolean enabled = true;

    /** Web 访问基础路径 */
    private String webBasePath = "/redis-advisor";

    /** LLM 大语言模型配置 */
    private LlmConfig llm = new LlmConfig();

    /** RAG 检索增强生成配置 */
    private RagConfig rag = new RagConfig();

    /** 数据存储配置 */
    private StorageConfig storage = new StorageConfig();

    /** 内存优化顾问配置 */
    private MemoryAdvisorConfig memoryAdvisor = new MemoryAdvisorConfig();

    /** 自然语言安全查询配置 */
    private NlQueryConfig nlQuery = new NlQueryConfig();

    /** 故障解释器配置 */
    private FaultDiagnoserConfig faultDiagnoser = new FaultDiagnoserConfig();

    /** 数据结构设计助手配置 */
    private DesignAdvisorConfig designAdvisor = new DesignAdvisorConfig();

    /** 安全与权限配置 */
    private SecurityConfig security = new SecurityConfig();

    // ==================== 内部配置类 ====================

    /**
     * LLM 大语言模型配置，包含云端和本地两种提供者类型。
     */
    @Data
    public static class LlmConfig {
        /** LLM 提供者类型：cloud（云端 API）或 local（本地部署） */
        private String provider = "cloud";

        /** 是否启用 LLM 响应缓存 */
        private boolean responseCacheEnabled = true;

        /** 响应缓存有效期（小时） */
        private int responseCacheTtlHours = 24;

        /** 云端 LLM 配置 */
        private CloudConfig cloud = new CloudConfig();

        /** 本地 LLM 配置 */
        private LocalConfig local = new LocalConfig();

        /**
         * 云端 LLM 配置。
         */
        @Data
        public static class CloudConfig {
            /** 云端模型提供者：openai / deepseek / bailian */
            private String modelProvider = "openai";

            /** OpenAI 配置 */
            private OpenAiConfig openai = new OpenAiConfig();

            /** DeepSeek 配置 */
            private DeepSeekConfig deepseek = new DeepSeekConfig();

            /** 阿里云百炼配置 */
            private BailianConfig bailian = new BailianConfig();

            /**
             * OpenAI 平台配置。
             */
            @Data
            public static class OpenAiConfig {
                /** API Key，通过环境变量 OPENAI_API_KEY 注入 */
                private String apiKey = "";

                /** API 基础地址 */
                private String baseUrl = "https://api.openai.com/v1";

                /** 模型名称 */
                private String model = "gpt-4o";

                /** 请求超时时间（秒） */
                private int timeoutSeconds = 60;

                /** 最大 Token 数 */
                private int maxTokens = 4096;

                /** 生成温度（0-2），越低越确定 */
                private double temperature = 0.3;
            }

            /**
             * DeepSeek 平台配置。
             */
            @Data
            public static class DeepSeekConfig {
                /** API Key，通过环境变量 DEEPSEEK_API_KEY 注入 */
                private String apiKey = "";

                /** API 基础地址 */
                private String baseUrl = "https://api.deepseek.com/v1";

                /** 模型名称 */
                private String model = "deepseek-chat";

                /** 请求超时时间（秒） */
                private int timeoutSeconds = 60;

                /** 最大 Token 数 */
                private int maxTokens = 4096;

                /** 生成温度（0-2），越低越确定 */
                private double temperature = 0.3;
            }

            /**
             * 阿里云百炼平台配置。
             */
            @Data
            public static class BailianConfig {
                /** API Key，通过环境变量 BAILIAN_API_KEY 注入 */
                private String apiKey = "";

                /** API 基础地址 */
                private String baseUrl = "https://dashscope.aliyuncs.com/compatible-mode/v1";

                /** 模型名称 */
                private String model = "qwen-plus";

                /** 请求超时时间（秒） */
                private int timeoutSeconds = 60;

                /** 最大 Token 数 */
                private int maxTokens = 4096;

                /** 生成温度（0-2），越低越确定 */
                private double temperature = 0.3;
            }
        }

        /**
         * 本地 LLM 配置。
         */
        @Data
        public static class LocalConfig {
            /** 本地模型提供者：ollama / llamacpp */
            private String modelProvider = "ollama";

            /** Ollama 配置 */
            private OllamaConfig ollama = new OllamaConfig();

            /** llama.cpp 配置 */
            private LlamaCppConfig llamacpp = new LlamaCppConfig();

            /**
             * Ollama 本地部署配置。
             */
            @Data
            public static class OllamaConfig {
                /** Ollama 服务地址 */
                private String baseUrl = "http://localhost:11434";

                /** 模型名称 */
                private String model = "qwen2.5:14b";

                /** 请求超时时间（秒） */
                private int timeoutSeconds = 120;

                /** 生成温度（0-2），越低越确定 */
                private double temperature = 0.3;
            }

            /**
             * llama.cpp 本地部署配置。
             */
            @Data
            public static class LlamaCppConfig {
                /** llama.cpp 服务地址 */
                private String baseUrl = "http://localhost:8081/v1";

                /** 模型名称 */
                private String model = "local-model";

                /** 请求超时时间（秒） */
                private int timeoutSeconds = 120;

                /** 生成温度（0-2），越低越确定 */
                private double temperature = 0.3;
            }
        }
    }

    /**
     * RAG 检索增强生成配置。
     */
    @Data
    public static class RagConfig {
        /** 是否启用 RAG 检索增强 */
        private boolean enabled = true;

        /** 向量存储类型：milvus */
        private String vectorStore = "milvus";

        /** Milvus 向量存储配置 */
        private MilvusConfig milvus = new MilvusConfig();

        /**
         * Milvus 向量数据库连接配置。
         */
        @Data
        public static class MilvusConfig {
            /** Milvus 服务主机地址 */
            private String host = "localhost";

            /** Milvus 服务端口 */
            private int port = 19530;

            /** 向量集合名称 */
            private String collectionName = "redis_knowledge";

            /** 检索返回的文档片段数 */
            private int topK = 5;

            /** 相似度阈值，低于此值的结果将被丢弃 */
            private double similarityThreshold = 0.7;
        }
    }

    /**
     * 数据存储配置。
     */
    @Data
    public static class StorageConfig {
        /** 数据库类型：mysql / h2 / postgresql */
        private String databaseType = "mysql";

        /** 数据文件目录（H2 模式使用） */
        private String dataPath = "./.redis-ai-advisor-data";
    }

    /**
     * 内存优化顾问配置。
     */
    @Data
    public static class MemoryAdvisorConfig {
        /** 是否启用内存优化顾问 */
        private boolean enabled = true;

        /** 指标采集间隔（分钟） */
        private int collectionIntervalMinutes = 5;

        /** 指标数据保留天数 */
        private int retentionDays = 30;

        /** 大 Key 阈值（字节），默认 10MB */
        private long bigKeyThresholdBytes = 10485760;

        /** 是否启用碎片率告警 */
        private boolean fragmentationAlertEnabled = true;

        /** 碎片率告警阈值 */
        private double fragmentationThreshold = 1.5;

        /** 内存使用率告警百分比 */
        private int memoryUsageWarnPercent = 80;

        /** 内存使用率严重告警百分比 */
        private int memoryUsageCriticalPercent = 95;

        /** 是否启用 MEMORY DOCTOR（可能影响性能） */
        private boolean memoryDoctorEnabled = false;

        /** 优化报告生成频率：daily / weekly / monthly */
        private String reportFrequency = "weekly";
    }

    /**
     * 自然语言安全查询配置。
     */
    @Data
    public static class NlQueryConfig {
        /** 是否启用自然语言查询 */
        private boolean enabled = true;

        /**
         * 执行模式：auto（只读自动执行）、preview（预览确认）、disabled（仅翻译不执行）
         */
        private String executionMode = "preview";

        /** 只读命令白名单 */
        private List<String> readOnlyCommands = List.of(
                "GET", "MGET", "HGET", "HGETALL", "HMGET", "LRANGE", "LINDEX", "LLEN",
                "SMEMBERS", "SCARD", "SISMEMBER", "ZRANGE", "ZRANGEBYSCORE",
                "ZCARD", "ZSCORE", "ZRANK", "STRLEN", "TTL", "PTTL", "TYPE", "EXISTS",
                "SCAN", "HSCAN", "SSCAN", "ZSCAN", "KEYS"
        );

        /** 最大返回结果数量 */
        private int maxResultSize = 1000;

        /** 查询超时时间（毫秒） */
        private int queryTimeoutMs = 5000;

        /** 查询历史最大保留条数 */
        private int historyMaxEntries = 200;

        /** 是否允许在生产环境执行查询 */
        private boolean allowProduction = true;
    }

    /**
     * 故障解释器配置。
     */
    @Data
    public static class FaultDiagnoserConfig {
        /** 是否启用故障解释器 */
        private boolean enabled = true;

        /** 健康检查间隔（分钟） */
        private int healthCheckIntervalMinutes = 1;

        /** Redis 日志文件路径 */
        private String redisLogPath = "/var/log/redis/redis-server.log";

        /** 是否启用慢查询分析 */
        private boolean slowlogAnalysisEnabled = true;

        /** 慢查询阈值（微秒），超过此值进行诊断 */
        private int slowlogThresholdUs = 10000;

        /** 延迟尖刺告警阈值（毫秒） */
        private int latencySpikeThresholdMs = 100;

        /** 是否启用主从复制监控 */
        private boolean replicationMonitorEnabled = true;

        /** 主从复制延迟告警阈值（秒） */
        private int replicationLagWarnSeconds = 10;

        /** 是否启用持久化状态告警 */
        private boolean persistenceAlertEnabled = true;

        /** 诊断事件历史最大保留条数 */
        private int diagnosisHistoryMaxEntries = 500;

        /** 是否启用桌面通知（需要浏览器支持） */
        private boolean desktopNotificationEnabled = false;
    }

    /**
     * 数据结构设计助手配置。
     */
    @Data
    public static class DesignAdvisorConfig {
        /** 是否启用数据结构设计助手 */
        private boolean enabled = true;

        /** 对话最大轮次 */
        private int conversationMaxTurns = 20;

        /** 是否在建议中包含代码示例 */
        private boolean includeCodeSnippets = true;

        /** 代码示例语言 */
        private String codeLanguage = "java";

        /** 是否启用多方案对比模式 */
        private boolean multiProposalMode = true;
    }

    /**
     * 安全与权限配置。
     */
    @Data
    public static class SecurityConfig {
        /** 是否启用 Web UI 认证 */
        private boolean uiAuthEnabled = false;

        /** Web UI 登录用户名 */
        private String uiUsername = "admin";

        /** Web UI 登录密码，通过环境变量 REDIS_AI_ADVISOR_UI_PASSWORD 注入 */
        private String uiPassword = "";

        /** 是否允许远程访问 */
        private boolean allowRemoteAccess = false;

        /** 是否启用操作审计日志 */
        private boolean auditLogEnabled = true;
    }
}