package com.redisai.core.storage.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

/**
 * Redis 实时监控指标实体，对应 {@code redis_monitor_metrics} 表。
 * <p>
 * 行式存储每个指标的最新值，联合主键 {@code (instance_id, metric_name)} 保证幂等更新。
 * 专为仪表板高频查询优化，定时采集任务每次写入时覆盖同一指标的上一条记录。
 * </p>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "redis_monitor_metrics")
@IdClass(MonitorMetricId.class)
public class MonitorMetricEntity {

    /** Redis 实例标识（联合主键之一） */
    @Id
    @Column(name = "instance_id", length = 100, nullable = false)
    private String instanceId;

    /** 指标名称，如 memory.used、slowlog.count、replication.lag（联合主键之一） */
    @Id
    @Column(name = "metric_name", length = 100, nullable = false)
    private String metricName;

    /** 指标数值 */
    @Column(name = "metric_value", nullable = false)
    private Double metricValue;

    /** 扩展标签 JSON 字符串 */
    @Column(name = "tags", columnDefinition = "JSON")
    private String tags;

    /** 记录更新时间，自动填充 */
    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}