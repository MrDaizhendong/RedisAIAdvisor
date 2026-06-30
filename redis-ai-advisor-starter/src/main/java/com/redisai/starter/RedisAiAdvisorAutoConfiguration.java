package com.redisai.starter;

import com.redisai.core.config.RedisAiAdvisorProperties;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.ComponentScan;

/**
 * Redis AI Advisor Spring Boot 自动配置类。
 * <p>
 * 当用户引入 {@code redis-ai-advisor-starter} 依赖后，Spring Boot 自动加载本类，
 * 完成以下初始化工作：
 * </p>
 * <ol>
 *   <li>绑定 {@code application.yml} 中以 {@code redis-ai-advisor} 为前缀的配置项</li>
 *   <li>扫描 {@code com.redisai.core} 包下所有 Bean（LLM 提供者、AI 服务、采集器等）</li>
 *   <li>通过 {@code @ConditionalOnProperty} 控制全局开关，默认启用</li>
 * </ol>
 * <p>
 * 激活条件：
 * <ul>
 *   <li>Core 模块的类（如 {@code RedisAiAdvisorProperties}）在 classpath 上</li>
 *   <li>{@code redis-ai-advisor.enabled=true}（默认）</li>
 * </ul>
 * </p>
 * <p>
 * 用户无需任何额外代码即可使用所有 AI 增强能力。如需自定义配置，
 * 在 {@code application.yml} 中覆盖对应属性即可。
 * </p>
 *
 * @see RedisAiAdvisorProperties
 */
@AutoConfiguration
@ConditionalOnClass(RedisAiAdvisorProperties.class)
@ConditionalOnProperty(
    prefix = "redis-ai-advisor",
    name = "enabled",
    havingValue = "true",
    matchIfMissing = true
)
@EnableConfigurationProperties(RedisAiAdvisorProperties.class)
@ComponentScan(basePackages = "com.redisai.core")
public class RedisAiAdvisorAutoConfiguration {

    /**
     * 自动配置类本身无需定义额外 Bean。
     * <p>
     * Core 模块的所有 Bean 通过 {@code @ComponentScan("com.redisai.core")} 自动注册，
     * 包括：
     * <ul>
     *   <li>{@code LlmProviderFactory} — LLM 提供者工厂</li>
     *   <li>{@code RagService} — RAG 检索增强服务</li>
     *   <li>{@code MemoryAdvisorService} — 内存优化顾问</li>
     *   <li>{@code NlQueryService} — 自然语言查询服务</li>
     *   <li>{@code FaultDiagnoserService} — 故障解释器</li>
     *   <li>{@code DesignAdvisorService} — 数据结构设计助手</li>
     *   <li>{@code MetricsCollector}、{@code SlowlogCollector}、{@code HealthCheckCollector} — 指标采集器</li>
     *   <li>{@code SafeCommandExecutor}、{@code ReadOnlyWhitelist} — 安全命令执行</li>
     *   <li>{@code StorageService} — 数据持久化服务</li>
     * </ul>
     * </p>
     * <p>
     * 如需启用 Web 端点（REST API），用户需额外引入
     * {@code spring-boot-starter-web} 依赖，并参考 Server 模块的 Controller 实现。
     * </p>
     */
}