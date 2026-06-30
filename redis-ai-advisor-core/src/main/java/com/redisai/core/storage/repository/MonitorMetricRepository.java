package com.redisai.core.storage.repository;

import com.redisai.core.storage.entity.MonitorMetricEntity;
import com.redisai.core.storage.entity.MonitorMetricId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * Redis 实时监控指标 Repository。
 * <p>
 * 提供按实例 ID 查询所有实时指标的能力，支持仪表板高频查询。
 * </p>
 */
@Repository
public interface MonitorMetricRepository extends JpaRepository<MonitorMetricEntity, MonitorMetricId> {

    /**
     * 查询指定 Redis 实例的所有实时指标。
     *
     * @param instanceId Redis 实例标识
     * @return 该实例下所有指标的最新值列表
     */
    List<MonitorMetricEntity> findByInstanceId(String instanceId);
}