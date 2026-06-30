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
 * RAG 知识同步记录实体，对应 {@code rag_knowledge_sync} 表。
 * <p>
 * 记录 RAG 知识库的同步状态，追踪每次向 Milvus 向量数据库
 * 导入 Redis 知识文档的批次信息。同步状态包括：
 * pending（待同步）、syncing（同步中）、success（成功）、failed（失败）。
 * </p>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "rag_knowledge_sync")
public class RagKnowledgeSync {

    /** 主键，自增 */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 知识来源：redis-docs / internal-sop / community-faq */
    @Column(name = "knowledge_source", length = 100, nullable = false)
    private String knowledgeSource;

    /** 来源版本或日期标识 */
    @Column(name = "source_version", length = 50)
    private String sourceVersion;

    /** 已同步的文档片段数 */
    @Column(name = "documents_count", nullable = false)
    @Builder.Default
    private Integer documentsCount = 0;

    /** 最后同步时间 */
    @Column(name = "last_sync_at")
    private LocalDateTime lastSyncAt;

    /** 同步状态：pending / syncing / success / failed */
    @Column(name = "sync_status", length = 20)
    @Builder.Default
    private String syncStatus = "pending";

    /** 同步失败时的错误信息 */
    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    /** 记录创建时间，自动填充 */
    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    /** 记录更新时间，自动填充 */
    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}