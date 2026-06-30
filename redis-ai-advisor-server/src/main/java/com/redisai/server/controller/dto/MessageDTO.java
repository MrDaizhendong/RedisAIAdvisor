package com.redisai.server.controller.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 设计助手消息 DTO。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MessageDTO {

    /** 角色：user / assistant / system */
    private String role;

    /** 消息内容 */
    private String content;
}