package com.redisai.core.storage.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

/**
 * 设计助手会话实体，对应 {@code design_session} 表。
 * <p>
 * 记录数据结构设计助手的每一次对话会话，包含会话标识、标题、
 * 用户标识、消息计数和活跃时间。支持按用户查询历史会话列表。
 * </p>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "design_session", indexes = {
        @Index(name = "idx_session_id", columnList = "session_id", unique = true),
        @Index(name = "idx_user_id", columnList = "user_id"),
        @Index(name = "idx_last_active", columnList = "last_active_at")
})
public class DesignSessionEntity {

    /** 主键，自增 */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 会话唯一标识（UUID 格式） */
    @Column(name = "session_id", length = 100, nullable = false, unique = true)
    private String sessionId;

    /** 会话标题（取第一条用户消息前 30 字） */
    @Column(name = "title", length = 255)
    @Builder.Default
    private String title = "新会话";

    /** 用户标识（预留多用户扩展） */
    @Column(name = "user_id", length = 100)
    @Builder.Default
    private String userId = "default";

    /** 消息总数 */
    @Column(name = "message_count")
    @Builder.Default
    private Integer messageCount = 0;

    /** 最后活跃时间 */
    @Column(name = "last_active_at")
    @Builder.Default
    private LocalDateTime lastActiveAt = LocalDateTime.now();

    /** 创建时间 */
    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    /** 更新时间 */
    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}