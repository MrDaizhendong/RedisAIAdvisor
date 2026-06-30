package com.redisai.core.command;

import java.time.LocalDateTime;

/**
 * 命令执行结果封装。
 * <p>
 * 包含命令内容、是否已执行、执行结果、是否为只读命令等信息，
 * 用于在前端展示命令执行状态或返回预览给用户确认。
 * </p>
 */
public class CommandResult {

    /** 执行的命令 */
    private final String command;

    /** 是否已执行 */
    private final boolean executed;

    /** 执行结果（若已执行）或 null */
    private final String result;

    /** 是否为只读命令 */
    private final boolean readOnly;

    /** 执行模式：auto / preview / disabled */
    private final String executionMode;

    /** 附加消息（如"写命令需要确认"） */
    private final String message;

    /** 时间戳 */
    private final LocalDateTime timestamp;

    private CommandResult(String command, boolean executed, String result, boolean readOnly,
                          String executionMode, String message) {
        this.command = command;
        this.executed = executed;
        this.result = result;
        this.readOnly = readOnly;
        this.executionMode = executionMode;
        this.message = message;
        this.timestamp = LocalDateTime.now();
    }

    /**
     * 创建预览结果（未执行）。
     * <p>
     * 用于写命令在 preview 模式下返回给用户确认，或 disabled 模式下仅展示命令翻译。
     * </p>
     *
     * @param command       命令字符串
     * @param readOnly      是否为只读命令
     * @param executionMode 执行模式
     * @param message       附加消息
     * @return 预览结果
     */
    public static CommandResult preview(String command, boolean readOnly, String executionMode, String message) {
        return new CommandResult(command, false, null, readOnly, executionMode, message);
    }

    /**
     * 创建已执行结果。
     * <p>
     * 用于只读命令在 auto 或 preview 模式下自动执行后返回。
     * </p>
     *
     * @param command       命令字符串
     * @param result        执行结果
     * @param executionMode 执行模式
     * @return 已执行结果
     */
    public static CommandResult executed(String command, String result, String executionMode) {
        return new CommandResult(command, true, result, true, executionMode, null);
    }

    // ==================== Getters ====================

    public String getCommand() {
        return command;
    }

    public boolean isExecuted() {
        return executed;
    }

    public String getResult() {
        return result;
    }

    public boolean isReadOnly() {
        return readOnly;
    }

    public String getExecutionMode() {
        return executionMode;
    }

    public String getMessage() {
        return message;
    }

    public LocalDateTime getTimestamp() {
        return timestamp;
    }

    @Override
    public String toString() {
        return "CommandResult{" +
                "command='" + command + '\'' +
                ", executed=" + executed +
                ", readOnly=" + readOnly +
                ", executionMode='" + executionMode + '\'' +
                ", message='" + message + '\'' +
                ", timestamp=" + timestamp +
                '}';
    }
}