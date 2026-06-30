package com.redisai.core.storage.repository;

import com.redisai.core.storage.entity.DiagnosisEvent;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 诊断事件 Repository，对应 {@code diagnosis_events} 表。
 * <p>
 * 提供按实例、严重级别、处理状态、时间范围等维度的诊断事件查询能力，
 * 支持告警面板的统计和筛选。
 * </p>
 */
@Repository
public interface DiagnosisEventRepository extends JpaRepository<DiagnosisEvent, Long> {

    /**
     * 分页查询指定实例的诊断事件，按创建时间降序排列。
     *
     * @param instanceId Redis 实例标识
     * @param pageable   分页参数
     * @return 分页结果
     */
    List<DiagnosisEvent> findByInstanceIdOrderByCreatedAtDesc(String instanceId, Pageable pageable);

    /**
     * 按严重级别和处理状态筛选诊断事件。
     *
     * @param severity  严重级别（info / warn / critical）
     * @param isHandled 是否已处理
     * @return 匹配的事件列表
     */
    List<DiagnosisEvent> findBySeverityAndIsHandled(String severity, Boolean isHandled);

    /**
     * 查询指定实例在某个时间点之后产生的诊断事件。
     *
     * @param instanceId Redis 实例标识
     * @param after      起始时间（不含）
     * @return 事件列表
     */
    List<DiagnosisEvent> findByInstanceIdAndCreatedAtAfter(String instanceId, LocalDateTime after);

    /**
     * 统计未处理或已处理的事件数量。
     *
     * @param isHandled true 统计已处理，false 统计未处理
     * @return 事件数量
     */
    long countByIsHandled(Boolean isHandled);
}