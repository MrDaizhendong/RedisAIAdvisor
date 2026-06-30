package com.redisai.server.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Web MVC 配置。
 * <p>
 * 显式声明静态资源映射，确保 Swagger UI 和前端构建产物可被正确访问。
 * springdoc-openapi 自动配置已处理大部分资源路径，此处作为兜底显式声明。
 * </p>
 */
@Configuration
public class WebMvcConfig implements WebMvcConfigurer {

    /**
     * 添加静态资源处理器。
     * <p>
     * 映射 /swagger-ui/** 到 Swagger UI 的 webjars 资源目录，
     * 确保 Swagger UI 页面可正常加载。
     * </p>
     *
     * @param registry 资源处理器注册表
     */
    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler("/swagger-ui/**")
                .addResourceLocations("classpath:/META-INF/resources/webjars/swagger-ui/5.10.3/");
    }
}