package com.redisai.server.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import org.springdoc.core.models.GroupedOpenApi;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * SpringDoc OpenAPI / Swagger UI 配置。
 * <p>
 * 定义 API 文档的标题、描述、版本、联系人等基本信息，
 * 并将 API 按路径前缀分组展示。
 * </p>
 */
@Configuration
public class OpenApiConfig {

    /**
     * 自定义 OpenAPI 基本信息。
     *
     * @return OpenAPI 实例，包含标题、描述、版本、联系人
     */
    @Bean
    public OpenAPI customOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("Redis AI Advisor API")
                        .description("为 Redis 提供 AI 增强能力的智能运维与开发助手。"
                                + "包含内存优化顾问、自然语言查询、故障解释器、数据结构设计助手四大 AI 功能。")
                        .version("1.0.0")
                        .contact(new Contact()
                                .name("Redis AI Advisor Team")));
    }

    /**
     * API 分组：按路径前缀 /api/redis-ai/** 分组。
     * <p>
     * 将所有业务 API 归入 "redis-ai-advisor" 分组，
     * 与 Actuator 等 Spring 内置端点隔离。
     * </p>
     *
     * @return GroupedOpenApi 实例
     */
    @Bean
    public GroupedOpenApi publicApi() {
        return GroupedOpenApi.builder()
                .group("redis-ai-advisor")
                .displayName("Redis AI Advisor API")
                .pathsToMatch("/api/redis-ai/**")
                .build();
    }
}