package com.redisai.core.storage.entity;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.Objects;

/**
 * 实时监控指标联合主键类。
 * <p>
 * 用于 {@link MonitorMetricEntity} 的 {@code @IdClass} 联合主键映射，
 * 由 {@code instanceId} 和 {@code metricName} 组成。
 * 必须实现 {@link Serializable} 并覆盖 {@code equals} / {@code hashCode}。
 * </p>
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class MonitorMetricId implements Serializable {

    /** Redis 实例标识 */
    private String instanceId;

    /** 指标名称 */
    private String metricName;

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof MonitorMetricId that)) return false;
        return Objects.equals(instanceId, that.instanceId)
                && Objects.equals(metricName, that.metricName);
    }

    @Override
    public int hashCode() {
        return Objects.hash(instanceId, metricName);
    }
}