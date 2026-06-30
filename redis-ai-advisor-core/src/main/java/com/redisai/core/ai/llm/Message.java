package com.redisai.core.ai.llm;

/**
 * 聊天消息，表示 LLM 对话中的单条消息。
 * <p>
 * 使用 Java 21 Record 实现，不可变且线程安全。
 * 提供静态工厂方法快速创建 system/user/assistant 三种角色的消息。
 * </p>
 *
 * @param role    消息角色：system（系统提示词）、user（用户输入）、assistant（AI 回复）
 * @param content 消息内容文本
 */
public record Message(String role, String content) {

    /**
     * 创建系统提示词消息。
     *
     * @param content 系统提示词内容
     * @return 角色为 system 的消息
     */
    public static Message system(String content) {
        return new Message("system", content);
    }

    /**
     * 创建用户消息。
     *
     * @param content 用户输入内容
     * @return 角色为 user 的消息
     */
    public static Message user(String content) {
        return new Message("user", content);
    }

    /**
     * 创建 AI 助手消息（通常用于填充对话历史）。
     *
     * @param content AI 回复内容
     * @return 角色为 assistant 的消息
     */
    public static Message assistant(String content) {
        return new Message("assistant", content);
    }
}