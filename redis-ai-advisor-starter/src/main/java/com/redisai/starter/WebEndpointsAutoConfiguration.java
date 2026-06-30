package com.redisai.starter;

import com.redisai.core.ai.MemoryAdvisorService;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication.Type;
import org.springframework.context.annotation.ComponentScan;

/**
 * Web 端点自动配置类。
 * <p>
 * 当用户项目满足以下条件时，自动注册 Starter 模块自带的 REST 控制器
 * 和 Swagger UI，实现"开箱即用"的 Web 访问：
 * </p>
 * <ol>
 *   <li>项目是 Servlet Web 应用（{@code @ConditionalOnWebApplication}）</li>
 *   <li>{@code spring-boot-starter-web} 在 classpath 上（{@code DispatcherServlet}）</li>
 *   <li>Core 模块的 AI 服务类存在（{@code MemoryAdvisorService}）</li>
 * </ol>
 * <p>
 * 本配置类在 {@link RedisAiAdvisorAutoConfiguration} 之后执行，
 * 确保核心业务 Bean 已就绪。
 * </p>
 * <p>
 * 注册内容：
 * <ul>
 *   <li>7 个 Starter 独立 REST 控制器（StarterDashboard、StarterMemoryAdvisor、
 *       StarterNlQuery、StarterFaultDiagnoser、StarterDesignAdvisor、
 *       StarterLlmConfig、StarterRag）— 通过 {@code @ComponentScan} 扫描
 *       {@code com.redisai.starter.endpoint} 包</li>
 *   <li>Swagger/OpenAPI 文档 — 由 springdoc-openapi 自动配置提供，
 *       默认扫描 {@code com.redisai.starter.endpoint} 包</li>
 * </ul>
 * </p>
 * <p>
 * 与 Server 模块的关系：Starter 模块独立提供自己的 REST 控制器，
 * 不依赖 {@code redis-ai-advisor-server} 模块。所有控制器直接委托
 * Core 模块的 AI 服务，与 Server 控制器路径完全一致。
 * </p>
 * <p>
 * 前端静态资源：如果 {@code META-INF/resources/redis-advisor/} 下存在前端
 * 构建产物（dist），Spring Boot 会自动映射为静态资源，用户可通过
 * {@code /redis-advisor/index.html} 访问前端界面。该功能由后续任务 9.3
 * 的构建脚本完成。
 * </p>
 * <p>
 * 禁用方式：如果用户不需要 Web 端点，可排除 Web 依赖或设置
 * {@code redis-ai-advisor.enabled=false} 全局关闭。
 * </p>
 *
 * @see RedisAiAdvisorAutoConfiguration
 * @see com.redisai.starter.endpoint.StarterDashboardController
 */
@AutoConfiguration(after = RedisAiAdvisorAutoConfiguration.class)
@ConditionalOnWebApplication(type = Type.SERVLET)
@ConditionalOnClass(name = "jakarta.servlet.DispatcherServlet", value = MemoryAdvisorService.class)
@ComponentScan(basePackages = "com.redisai.starter.endpoint")
public class WebEndpointsAutoConfiguration {

    /**
     * 本配置类通过注解自动注册所有 Web 端点，无需定义额外 Bean。
     * <p>
     * 注册的 REST API 端点（路径前缀 {@code /api/redis-ai/}）：
     * <ul>
     *   <li>GET /api/redis-ai/dashboard/overview — 仪表板总览</li>
     *   <li>GET /api/redis-ai/memory/snapshot — 内存快照</li>
     *   <li>GET /api/redis-ai/memory/trend — 内存趋势</li>
     *   <li>GET /api/redis-ai/memory/big-keys — 大 Key 检测</li>
     *   <li>POST /api/redis-ai/memory/report — 生成优化报告</li>
     *   <li>POST /api/redis-ai/query/translate — 自然语言翻译</li>
     *   <li>POST /api/redis-ai/query/execute — 确认执行写命令</li>
     *   <li>POST /api/redis-ai/query/query — 完整查询流程</li>
     *   <li>GET /api/redis-ai/query/history — 查询历史</li>
     *   <li>POST /api/redis-ai/fault/diagnose — 触发诊断</li>
     *   <li>GET /api/redis-ai/fault/events — 诊断事件列表</li>
     *   <li>PUT /api/redis-ai/fault/events/{eventId}/handle — 标记已处理</li>
     *   <li>GET /api/redis-ai/fault/unhandled-count — 未处理事件数</li>
     *   <li>POST /api/redis-ai/design/advise — 数据结构设计建议</li>
     *   <li>DELETE /api/redis-ai/design/conversation/{sessionId} — 结束会话</li>
     *   <li>GET /api/redis-ai/design/history/{sessionId} — 会话历史</li>
     *   <li>GET /api/redis-ai/llm/config — LLM 配置</li>
     *   <li>POST /api/redis-ai/llm/test-connection — 测试 LLM 连接</li>
     *   <li>GET /api/redis-ai/rag/status — RAG 状态</li>
     *   <li>POST /api/redis-ai/rag/sync — 触发知识同步</li>
     * </ul>
     * </p>
     * <p>
     * Swagger UI 访问路径：{@code /swagger-ui.html}（由 springdoc 自动配置提供）
     * </p>
     */
}