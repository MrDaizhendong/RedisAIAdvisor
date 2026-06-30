package com.redisai.core.storage.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/**
 * 慢查询记录实体，对应 {@code slowlog_records} 表。
 * <p>
 * 记录 Redis 实例中执行耗时超过阈值的命令，用于故障诊断和性能分析。
 * </p>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "slowlog_records", indexes = {
        @Index(name = "idx_instance_time", columnList = "instance_id, logged_at"),
        @Index(name = "idx_execution_time", columnList = "execution_time_us")
})
public class SlowlogRecord {

    /** 主键，自增 */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Redis 实例标识 */
    @Column(name = "instance_id", length = 100, nullable = false)
    private String instanceId;

    /** 执行的 Redis 命令 */
    @Column(name = "command", length = 200, nullable = false)
    private String command;

    /** 执行耗时（微秒） */
    @Column(name = "execution_time_us")
    private Long executionTimeUs;

    /** 客户端 IP 地址 */
    @Column(name = "client_ip", length = 50)
    private String clientIp;

    /** 命令参数摘要 */
    @Column(name = "args_summary", columnDefinition = "TEXT")
    private String argsSummary;

    /** 慢查询发生时间 */
    @Column(name = "logged_at", nullable = false)
    private LocalDateTime loggedAt;

    /** 记录创建时间，自动填充 */
    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}