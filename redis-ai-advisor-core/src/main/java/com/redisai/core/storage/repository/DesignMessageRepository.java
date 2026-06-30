package com.redisai.core.storage.repository;

import com.redisai.core.storage.entity.DesignMessageEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 设计助手对话消息 Repository，对应 {@code design_message} 表。
 * <p>
 * 提供消息的创建、查询和删除操作，支持按会话 ID 和时间排序。
 * </p>
 */
@Repository
public interface DesignMessageRepository extends JpaRepository<DesignMessageEntity, Long> {

    /**
     * 查询指定会话的所有消息，按创建时间升序排列（还原对话顺序）。
     *
     * @param sessionId 会话标识
     * @return 消息列表（按时间升序）
     */
    List<DesignMessageEntity> findBySessionIdOrderByCreatedAtAsc(String sessionId);

    /**
     * 删除指定会话的所有消息。
     *
     * @param sessionId 会话标识
     */
    void deleteBySessionId(String sessionId);
}