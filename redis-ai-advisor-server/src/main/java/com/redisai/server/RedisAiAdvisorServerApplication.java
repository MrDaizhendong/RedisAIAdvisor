package com.redisai.server;

import com.redisai.core.config.RedisAiAdvisorProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Redis AI Advisor Server 启动类。
 * <p>
 * 独立部署 Web 应用入口，激活 {@link RedisAiAdvisorProperties} 配置属性绑定，
 * 扫描 core 模块和 server 模块的全部 Spring Bean。
 * 启动后可通过 http://localhost:8080/swagger-ui/index.html 访问 Swagger 文档。
 * </p>
 */
@SpringBootApplication(scanBasePackages = "com.redisai")
@EnableJpaRepositories(basePackages = "com.redisai.core.storage.repository")
@EntityScan(basePackages = "com.redisai.core.storage.entity")
@EnableConfigurationProperties(RedisAiAdvisorProperties.class)
@EnableScheduling
public class RedisAiAdvisorServerApplication {

    public static void main(String[] args) {
        SpringApplication.run(RedisAiAdvisorServerApplication.class, args);
    }
}