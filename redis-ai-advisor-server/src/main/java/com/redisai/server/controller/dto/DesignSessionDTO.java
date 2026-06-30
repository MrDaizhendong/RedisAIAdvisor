package com.redisai.server.controller.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 设计助手会话列表 DTO。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DesignSessionDTO {

    /** 会话唯一标识 */
    private String sessionId;

    /** 会话标题 */
    private String title;

    /** 消息总数 */
    private Integer messageCount;

    /** 最后活跃时间 */
    private LocalDateTime lastActiveAt;
}