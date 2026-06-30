package com.redisai.core.storage.repository;

import com.redisai.core.storage.entity.RagKnowledgeSync;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * RAG 知识同步记录 Repository，对应 {@code rag_knowledge_sync} 表。
 * <p>
 * 提供按知识来源和同步状态查询的能力，支撑知识库同步的幂等管理。
 * </p>
 */
@Repository
public interface RagKnowledgeSyncRepository extends JpaRepository<RagKnowledgeSync, Long> {

    /**
     * 按知识来源查找同步记录，用于幂等更新。
     *
     * @param knowledgeSource 知识来源标识（redis-docs / internal-sop / community-faq）
     * @return 同步记录（可能为空）
     */
    Optional<RagKnowledgeSync> findByKnowledgeSource(String knowledgeSource);

    /**
     * 按同步状态筛选记录。
     *
     * @param syncStatus 同步状态（pending / syncing / success / failed）
     * @return 匹配的记录列表
     */
    List<RagKnowledgeSync> findBySyncStatus(String syncStatus);

    /**
     * 直接更新已有同步记录的 last_sync_at 等字段，绕过 JPA 实体状态管理。
     * <p>
     * 使用 JPQL UPDATE 语句直接操作数据库，避免实体脱离持久化上下文后
     * merge 可能不生效的问题。当 knowledgeSource 匹配的记录不存在时返回 0。
     * </p>
     *
     * @param knowledgeSource 知识来源标识
     * @param lastSyncAt      最后同步时间
     * @param syncStatus      同步状态
     * @param documentsCount  文档数量
     * @param errorMessage    错误信息
     * @return 受影响的行数（0 表示无匹配记录，1 表示更新成功）
     */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE RagKnowledgeSync r SET r.lastSyncAt = :lastSyncAt, r.syncStatus = :syncStatus, "
            + "r.documentsCount = :documentsCount, r.errorMessage = :errorMessage "
            + "WHERE r.knowledgeSource = :knowledgeSource")
    int updateSyncRecord(@Param("knowledgeSource") String knowledgeSource,
                         @Param("lastSyncAt") LocalDateTime lastSyncAt,
                         @Param("syncStatus") String syncStatus,
                         @Param("documentsCount") int documentsCount,
                         @Param("errorMessage") String errorMessage);
}