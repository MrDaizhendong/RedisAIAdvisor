package com.redisai.core.storage.repository;

import com.redisai.core.storage.entity.SlowlogRecord;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 慢查询记录 Repository，对应 {@code slowlog_records} 表。
 * <p>
 * 提供按实例、时间范围查询慢查询记录的能力，支持按耗时降序排列和分页。
 * </p>
 */
@Repository
public interface SlowlogRecordRepository extends JpaRepository<SlowlogRecord, Long> {

    /**
     * 查询指定实例在某个时间点之后的所有慢查询，按执行耗时降序排列。
     *
     * @param instanceId Redis 实例标识
     * @param after      起始时间（不含）
     * @return 按执行耗时降序排列的慢查询列表
     */
    List<SlowlogRecord> findByInstanceIdAndLoggedAtAfterOrderByExecutionTimeUsDesc(
            String instanceId, LocalDateTime after);

    /**
     * 分页查询指定实例的慢查询记录，按发生时间降序排列。
     *
     * @param instanceId Redis 实例标识
     * @param pageable   分页参数（page、size、sort）
     * @return 分页结果
     */
    List<SlowlogRecord> findByInstanceIdOrderByLoggedAtDesc(String instanceId, Pageable pageable);
}