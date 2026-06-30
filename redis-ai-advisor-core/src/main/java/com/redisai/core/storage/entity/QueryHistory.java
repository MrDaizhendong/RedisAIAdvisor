package com.redisai.core.storage.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/**
 * 自然语言查询历史实体，对应 {@code query_history} 表。
 * <p>
 * 记录用户通过自然语言发起的 Redis 查询请求，包括 AI 生成的命令、
 * 执行状态、结果摘要和用户反馈。支持三种执行模式：
 * auto（只读自动执行）、preview（预览确认）、disabled（仅翻译）。
 * </p>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "query_history", indexes = {
        @Index(name = "idx_instance_time", columnList = "instance_id, created_at")
})
public class QueryHistory {

    /** 主键，自增 */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Redis 实例标识 */
    @Column(name = "instance_id", length = 100, nullable = false)
    private String instanceId;

    /** 用户输入的自然语言查询 */
    @Column(name = "natural_query", columnDefinition = "TEXT", nullable = false)
    private String naturalQuery;

    /** AI 生成的 Redis 命令 */
    @Column(name = "generated_command", columnDefinition = "TEXT")
    private String generatedCommand;

    /** 是否已执行 */
    @Column(name = "executed", nullable = false)
    @Builder.Default
    private Boolean executed = false;

    /** 执行模式：auto / preview / disabled */
    @Column(name = "execution_mode", length = 20)
    private String executionMode;

    /** 执行结果摘要 */
    @Column(name = "result_summary", columnDefinition = "TEXT")
    private String resultSummary;

    /** 用户反馈：useful / inaccurate / dangerous */
    @Column(name = "user_feedback", length = 20)
    private String userFeedback;

    /** 记录创建时间，自动填充 */
    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}