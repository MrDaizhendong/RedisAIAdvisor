package com.redisai.core.storage.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/**
 * 设计助手对话消息实体，对应 {@code design_message} 表。
 * <p>
 * 记录数据结构设计助手每次对话中的单条消息，包含角色（user/assistant/system）、
 * 消息内容（Markdown 格式）和创建时间。按会话 ID 和时间排序可还原完整对话。
 * </p>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "design_message", indexes = {
        @Index(name = "idx_session_id", columnList = "session_id"),
        @Index(name = "idx_session_time", columnList = "session_id, created_at")
})
public class DesignMessageEntity {

    /** 主键，自增 */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 关联会话标识 */
    @Column(name = "session_id", length = 100, nullable = false)
    private String sessionId;

    /** 角色：user / assistant / system */
    @Column(name = "role", length = 20, nullable = false)
    private String role;

    /** 消息内容（Markdown 格式） */
    @Column(name = "content", columnDefinition = "MEDIUMTEXT", nullable = false)
    private String content;

    /** 创建时间 */
    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}