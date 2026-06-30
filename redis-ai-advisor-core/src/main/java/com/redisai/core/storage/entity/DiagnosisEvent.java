package com.redisai.core.storage.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/**
 * 诊断事件实体，对应 {@code diagnosis_events} 表。
 * <p>
 * 记录 AI 故障解释器生成的诊断结论和处理建议，支持人工标记处理状态。
 * 严重级别分为 info（信息）、warn（警告）、critical（严重）。
 * </p>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "diagnosis_events", indexes = {
        @Index(name = "idx_instance_type_time", columnList = "instance_id, event_type, created_at"),
        @Index(name = "idx_severity", columnList = "severity"),
        @Index(name = "idx_is_handled", columnList = "is_handled")
})
public class DiagnosisEvent {

    /** 主键，自增 */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Redis 实例标识 */
    @Column(name = "instance_id", length = 100, nullable = false)
    private String instanceId;

    /** 事件类型：fragmentation_warning、oom、replication_lag、latency_spike 等 */
    @Column(name = "event_type", length = 50, nullable = false)
    private String eventType;

    /** 严重级别：info / warn / critical */
    @Column(name = "severity", length = 20, nullable = false)
    private String severity;

    /** AI 诊断结论（Markdown 格式） */
    @Column(name = "ai_diagnosis", columnDefinition = "TEXT")
    private String aiDiagnosis;

    /** 触发诊断的原始数据快照 JSON */
    @Column(name = "raw_data", columnDefinition = "JSON")
    private String rawData;

    /** AI 给出的处理建议 */
    @Column(name = "suggestion", columnDefinition = "TEXT")
    private String suggestion;

    /** 是否已人工标记处理 */
    @Column(name = "is_handled", nullable = false)
    @Builder.Default
    private Boolean isHandled = false;

    /** 处理人 */
    @Column(name = "handled_by", length = 50)
    private String handledBy;

    /** 处理时间 */
    @Column(name = "handled_at")
    private LocalDateTime handledAt;

    /** 记录创建时间，自动填充 */
    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}