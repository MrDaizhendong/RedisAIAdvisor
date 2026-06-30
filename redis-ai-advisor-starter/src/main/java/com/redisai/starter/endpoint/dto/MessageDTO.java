package com.redisai.starter.endpoint.dto;

/**
 * 设计助手消息 DTO（Starter 模块）。
 */
public class MessageDTO {

    private String role;
    private String content;

    public MessageDTO() {
    }

    public String getRole() {
        return role;
    }

    public String getContent() {
        return content;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static class Builder {
        private String role;
        private String content;

        public Builder role(String role) {
            this.role = role;
            return this;
        }

        public Builder content(String content) {
            this.content = content;
            return this;
        }

        public MessageDTO build() {
            MessageDTO dto = new MessageDTO();
            dto.role = this.role;
            dto.content = this.content;
            return dto;
        }
    }
}