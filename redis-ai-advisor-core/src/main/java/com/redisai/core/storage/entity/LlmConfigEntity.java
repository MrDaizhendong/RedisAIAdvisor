package com.redisai.core.storage.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

/**
 * LLM 用户自定义配置实体，对应 {@code llm_config} 表。
 * <p>
 * 使用 key-value 结构存储用户通过前端设置页面保存的 LLM 配置项。
 * 配置键命名规则与 application.yml 中的路径保持一致（如 {@code llm.provider}、
 * {@code llm.local.ollama.model}），便于理解和维护。
 * 当数据库中存在用户配置时，{@link com.redisai.core.ai.llm.LlmProviderFactory}
 * 优先使用数据库配置；否则回退到 application.yml 默认值。
 * </p>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "llm_config", indexes = {
        @Index(name = "idx_config_key", columnList = "config_key", unique = true)
})
public class LlmConfigEntity {

    /** 主键，自增 */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 配置键，如 llm.provider、llm.local.ollama.model */
    @Column(name = "config_key", length = 100, nullable = false, unique = true)
    private String configKey;

    /** 配置类型：global（全局配置）/ design-advisor / memory-advisor / fault-diagnoser / nl-query（模块专属配置） */
    @Builder.Default
    @Column(name = "config_type", length = 50)
    private String configType = "global";

    /** 配置值 */
    @Column(name = "config_value", columnDefinition = "TEXT", nullable = false)
    private String configValue;

    /** 配置项说明 */
    @Column(name = "description", length = 255)
    private String description;

    /** 创建时间 */
    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    /** 更新时间 */
    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}