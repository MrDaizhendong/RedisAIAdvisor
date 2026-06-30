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
 * RAG 文档索引实体，对应 {@code rag_document_index} 表。
 * <p>
 * 记录已同步到向量数据库的文档索引信息，用于增量同步时对比本地文件
 * 与数据库记录，识别新增、修改和删除的文件。每条记录对应一个文档文件，
 * 通过 SHA-256 哈希值判断文件内容是否变化。
 * </p>
 *
 * <h3>同步状态</h3>
 * <ul>
 *   <li>{@code pending} — 待同步</li>
 *   <li>{@code syncing} — 同步中</li>
 *   <li>{@code synced} — 已同步</li>
 *   <li>{@code failed} — 同步失败</li>
 * </ul>
 *
 * @since 1.0.0
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "rag_document_index", indexes = {
        @Index(name = "idx_sync_status", columnList = "sync_status")
})
public class RagDocumentIndexEntity {

    /** 主键，自增 */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 文档绝对路径 */
    @Column(name = "file_path", columnDefinition = "TEXT", nullable = false)
    private String filePath;

    /** 文件内容 SHA-256 哈希值（64 字符十六进制字符串） */
    @Column(name = "file_hash", length = 64, nullable = false)
    private String fileHash;

    /** 文件大小（字节） */
    @Column(name = "file_size")
    @Builder.Default
    private Long fileSize = 0L;

    /** 切分后的块数量 */
    @Column(name = "chunk_count")
    @Builder.Default
    private Integer chunkCount = 0;

    /** 向量库中的文档 ID 列表（JSON 数组字符串） */
    @Column(name = "vector_ids", columnDefinition = "JSON")
    private String vectorIds;

    /** 同步状态：pending / syncing / synced / failed */
    @Column(name = "sync_status", length = 20)
    @Builder.Default
    private String syncStatus = "pending";

    /** 最后一次同步失败的错误信息 */
    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    /** 最后一次同步时间 */
    @Column(name = "last_sync_at")
    private LocalDateTime lastSyncAt;

    /** 创建时间 */
    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    /** 更新时间 */
    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}