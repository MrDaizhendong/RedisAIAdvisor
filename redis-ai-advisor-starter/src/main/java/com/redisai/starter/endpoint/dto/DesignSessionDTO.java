package com.redisai.starter.endpoint.dto;

import java.time.LocalDateTime;

/**
 * 设计助手会话列表 DTO（Starter 模块）。
 */
public class DesignSessionDTO {

    private String sessionId;
    private String title;
    private Integer messageCount;
    private LocalDateTime lastActiveAt;

    public DesignSessionDTO() {
    }

    public String getSessionId() {
        return sessionId;
    }

    public String getTitle() {
        return title;
    }

    public Integer getMessageCount() {
        return messageCount;
    }

    public LocalDateTime getLastActiveAt() {
        return lastActiveAt;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static class Builder {
        private String sessionId;
        private String title;
        private Integer messageCount;
        private LocalDateTime lastActiveAt;

        public Builder sessionId(String sessionId) {
            this.sessionId = sessionId;
            return this;
        }

        public Builder title(String title) {
            this.title = title;
            return this;
        }

        public Builder messageCount(Integer messageCount) {
            this.messageCount = messageCount;
            return this;
        }

        public Builder lastActiveAt(LocalDateTime lastActiveAt) {
            this.lastActiveAt = lastActiveAt;
            return this;
        }

        public DesignSessionDTO build() {
            DesignSessionDTO dto = new DesignSessionDTO();
            dto.sessionId = this.sessionId;
            dto.title = this.title;
            dto.messageCount = this.messageCount;
            dto.lastActiveAt = this.lastActiveAt;
            return dto;
        }
    }
}