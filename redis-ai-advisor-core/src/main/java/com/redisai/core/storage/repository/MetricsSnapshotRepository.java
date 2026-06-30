package com.redisai.core.storage.repository;

import com.redisai.core.storage.entity.MetricsSnapshot;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Redis 指标快照 Repository，对应 {@code redis_metrics_snapshot} 表。
 * <p>
 * 提供按实例、指标名称、时间范围等维度的指标查询能力，
 * 支持数据保留清理操作。
 * </p>
 */
@Repository
public interface MetricsSnapshotRepository extends JpaRepository<MetricsSnapshot, Long> {

    /**
     * 查询指定实例、指定指标在时间范围内的所有快照。
     *
     * @param instanceId Redis 实例标识
     * @param metricName 指标名称
     * @param start      开始时间（含）
     * @param end        结束时间（含）
     * @return 按采样时间升序排列的快照列表
     */
    List<MetricsSnapshot> findByInstanceIdAndMetricNameAndSampledAtBetween(
            String instanceId, String metricName, LocalDateTime start, LocalDateTime end);

    /**
     * 查询指定实例在某个时间点之后的所有指标快照。
     *
     * @param instanceId Redis 实例标识
     * @param after      起始时间（不含）
     * @return 快照列表
     */
    List<MetricsSnapshot> findByInstanceIdAndSampledAtAfter(String instanceId, LocalDateTime after);

    /**
     * 删除指定时间之前的过期数据，用于数据保留策略。
     *
     * @param before 截止时间（删除该时间之前的数据）
     */
    void deleteBySampledAtBefore(LocalDateTime before);
}