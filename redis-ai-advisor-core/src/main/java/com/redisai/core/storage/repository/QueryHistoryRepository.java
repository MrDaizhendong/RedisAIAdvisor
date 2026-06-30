package com.redisai.core.storage.repository;

import com.redisai.core.storage.entity.QueryHistory;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 自然语言查询历史 Repository，对应 {@code query_history} 表。
 * <p>
 * 提供按实例、时间范围查询和统计查询历史的能力。
 * </p>
 */
@Repository
public interface QueryHistoryRepository extends JpaRepository<QueryHistory, Long> {

    /**
     * 分页查询指定实例的查询历史，按创建时间降序排列。
     *
     * @param instanceId Redis 实例标识
     * @param pageable   分页参数
     * @return 分页结果
     */
    List<QueryHistory> findByInstanceIdOrderByCreatedAtDesc(String instanceId, Pageable pageable);

    /**
     * 查询指定实例在某个时间点之后的查询历史。
     *
     * @param instanceId Redis 实例标识
     * @param after      起始时间（不含）
     * @return 查询历史列表
     */
    List<QueryHistory> findByInstanceIdAndCreatedAtAfter(String instanceId, LocalDateTime after);

    /**
     * 统计指定实例在某个时间点之后的查询次数，用于监控查询频率。
     *
     * @param instanceId Redis 实例标识
     * @param after      起始时间（不含）
     * @return 查询次数
     */
    long countByInstanceIdAndCreatedAtAfter(String instanceId, LocalDateTime after);
}