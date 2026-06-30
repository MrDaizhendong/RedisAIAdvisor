package com.redisai.core.storage.repository;

import com.redisai.core.storage.entity.DesignSessionEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * 设计助手会话 Repository，对应 {@code design_session} 表。
 * <p>
 * 提供会话的创建、查询、更新和删除操作，支持按用户和时间排序。
 * </p>
 */
@Repository
public interface DesignSessionRepository extends JpaRepository<DesignSessionEntity, Long> {

    /**
     * 按会话唯一标识查找。
     *
     * @param sessionId 会话标识（UUID 格式）
     * @return 会话实体
     */
    Optional<DesignSessionEntity> findBySessionId(String sessionId);

    /**
     * 查询指定用户的所有会话，按最后活跃时间降序排列。
     *
     * @param userId 用户标识
     * @return 会话列表
     */
    List<DesignSessionEntity> findByUserIdOrderByLastActiveAtDesc(String userId);

    /**
     * 删除指定会话。
     *
     * @param sessionId 会话标识
     */
    void deleteBySessionId(String sessionId);

    /**
     * 更新会话的最后活跃时间和消息计数。
     *
     * @param sessionId 会话标识
     * @param time      最后活跃时间
     * @param count     消息总数
     */
    @Modifying
    @Query("UPDATE DesignSessionEntity s SET s.lastActiveAt = :time, s.messageCount = :count WHERE s.sessionId = :sessionId")
    void updateActivity(@Param("sessionId") String sessionId,
                        @Param("time") LocalDateTime time,
                        @Param("count") int count);

    /**
     * 更新会话标题。
     *
     * @param sessionId 会话标识
     * @param title     新标题
     */
    @Modifying
    @Query("UPDATE DesignSessionEntity s SET s.title = :title WHERE s.sessionId = :sessionId")
    void updateTitle(@Param("sessionId") String sessionId, @Param("title") String title);
}