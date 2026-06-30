package com.redisai.core.storage.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/**
 * Redis 指标快照实体，对应 {@code redis_metrics_snapshot} 表。
 * <p>
 * 采用行式存储（EAV 模式），每条记录存储一个指标的一次采样值，
 * 新增指标无需 DDL 变更。{@code tags} 字段以 JSON 字符串承载扩展维度。
 * </p>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "redis_metrics_snapshot", indexes = {
        @Index(name = "idx_instance_metric_time", columnList = "instance_id, metric_name, sampled_at"),
        @Index(name = "idx_sampled_at", columnList = "sampled_at")
})
public class MetricsSnapshot {

    /** 主键，自增 */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Redis 实例标识 */
    @Column(name = "instance_id", length = 100, nullable = false)
    private String instanceId;

    /** 指标名称，如 memory.used、fragmentation.ratio */
    @Column(name = "metric_name", length = 100, nullable = false)
    private String metricName;

    /** 指标数值 */
    @Column(name = "metric_value", nullable = false)
    private Double metricValue;

    /** 扩展标签 JSON 字符串，如 {"db":"0", "node":"master"} */
    @Column(name = "tags", columnDefinition = "JSON")
    private String tags;

    /** 采样时间 */
    @Column(name = "sampled_at", nullable = false)
    private LocalDateTime sampledAt;

    /** 记录创建时间，自动填充 */
    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}