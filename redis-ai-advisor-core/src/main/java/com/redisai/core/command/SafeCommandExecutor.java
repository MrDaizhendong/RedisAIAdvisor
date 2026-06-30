package com.redisai.core.command;

import com.redisai.core.config.RedisAiAdvisorProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.util.Collection;

/**
 * 安全命令执行代理。
 * <p>
 * 在 Redis 命令执行前进行白名单校验，确保：
 * <ul>
 *   <li>只读命令在 {@code auto} 和 {@code preview} 模式下自动执行</li>
 *   <li>写命令在任何模式下都绝不自动执行，必须返回预览等待用户确认</li>
 *   <li>{@code disabled} 模式下所有命令仅翻译不执行</li>
 * </ul>
 * 严格遵守"AI 只做顾问，不做决策"的核心原则。
 * </p>
 */
@Component
public class SafeCommandExecutor {

    private static final Logger log = LoggerFactory.getLogger(SafeCommandExecutor.class);

    private static final String MODE_AUTO = "auto";
    private static final String MODE_PREVIEW = "preview";
    private static final String MODE_DISABLED = "disabled";

    private final StringRedisTemplate redisTemplate;
    private final ReadOnlyWhitelist whitelist;
    private final RedisAiAdvisorProperties advisorProperties;

    public SafeCommandExecutor(StringRedisTemplate redisTemplate,
                               ReadOnlyWhitelist whitelist,
                               RedisAiAdvisorProperties advisorProperties) {
        this.redisTemplate = redisTemplate;
        this.whitelist = whitelist;
        this.advisorProperties = advisorProperties;
    }

    /**
     * 安全执行 Redis 命令。
     * <p>
     * 根据执行模式决定命令的处理方式：
     * <ul>
     *   <li>{@code disabled}：不执行，返回命令预览</li>
     *   <li>{@code preview}：只读命令自动执行，写命令返回预览待确认</li>
     *   <li>{@code auto}：只读命令自动执行，写命令也返回预览待确认（绝不自动执行写命令）</li>
     * </ul>
     * </p>
     *
     * @param instanceId    Redis 实例标识（预留，当前使用默认连接）
     * @param command       完整 Redis 命令字符串（如 "GET mykey"）
     * @param executionMode 执行模式：auto / preview / disabled
     * @return 执行结果（包含是否执行、命令、结果、是否只读等信息）
     */
    public CommandResult execute(String instanceId, String command, String executionMode) {
        if (command == null || command.isBlank()) {
            log.warn("命令为空，无法执行: instanceId={}", instanceId);
            return CommandResult.preview("", false, executionMode, "命令为空");
        }

        String commandName = parseCommand(command);
        boolean isReadOnly = whitelist.isReadOnly(commandName);

        log.debug("命令执行请求: instanceId={}, command={}, mode={}, readOnly={}",
                instanceId, commandName, executionMode, isReadOnly);

        // disabled 模式：仅翻译，不执行
        if (MODE_DISABLED.equalsIgnoreCase(executionMode)) {
            return CommandResult.preview(command, isReadOnly, executionMode, "执行模式为 disabled，命令仅翻译不执行");
        }

        // 只读命令：auto 和 preview 模式下都自动执行
        if (isReadOnly) {
            return executeInternal(command, executionMode);
        }

        // 写命令：任何模式下都不自动执行，返回预览
        String message = String.format("写命令 '%s' 需要人工确认后执行", commandName);
        log.info("写命令需确认: instanceId={}, command={}, mode={}", instanceId, commandName, executionMode);
        return CommandResult.preview(command, false, executionMode, message);
    }

    /**
     * 确认执行写命令。
     * <p>
     * 用户在前端点击确认后调用此方法，直接执行写命令（不做白名单校验）。
     * 调用方应在调用前确保用户已确认，并记录审计日志。
     * </p>
     *
     * @param command 待执行的写命令
     * @return 执行结果
     */
    public CommandResult confirmAndExecute(String command) {
        if (command == null || command.isBlank()) {
            return CommandResult.preview("", false, MODE_PREVIEW, "命令为空");
        }

        String commandName = parseCommand(command);
        log.warn("用户确认执行写命令: {}", commandName);
        return executeInternal(command, MODE_PREVIEW);
    }

    /**
     * 实际执行 Redis 命令。
     * <p>
     * 通过 {@code RedisTemplate.execute(RedisCallback)} 执行原始命令，
     * 结果会根据 {@code maxResultSize} 配置进行截断。
     * </p>
     */
    private CommandResult executeInternal(String command, String executionMode) {
        String commandName = parseCommand(command);
        byte[][] args = parseArgs(command);
        try {
            String result = redisTemplate.execute((RedisCallback<String>) connection -> {
                Object resultObj = connection.execute(commandName, args);
                return convertResultToString(resultObj);
            });

            // 截断过长结果
            if (result != null) {
                int maxSize = advisorProperties.getNlQuery().getMaxResultSize();
                if (result.length() > maxSize) {
                    result = result.substring(0, maxSize) + "\n... (结果已截断，共 " + result.length() + " 字符)";
                }
            }

            return CommandResult.executed(command, result, executionMode);

        } catch (Exception e) {
            boolean isReadOnly = whitelist.isReadOnly(commandName);
            log.error("Redis 命令执行失败: command={}, error={}", command, e.getMessage());
            return CommandResult.preview(command, isReadOnly, executionMode,
                    "命令执行失败: " + e.getMessage());
        }
    }

    /**
     * 将 Redis 连接返回的原始结果转换为人类可读的字符串。
     * <p>
     * 处理以下类型：
     * <ul>
     *   <li>{@code byte[]} → 转为 String</li>
     *   <li>{@code Collection<?>} (如 KEYS * 返回的 List) → 逐元素转为 String，换行分隔</li>
     *   <li>其他类型 → 调用 {@code String.valueOf()}</li>
     * </ul>
     * </p>
     *
     * @param resultObj Redis 连接返回的原始结果
     * @return 可读的字符串
     */
    private String convertResultToString(Object resultObj) {
        if (resultObj == null) {
            return "";
        }
        if (resultObj instanceof byte[] bytes) {
            return new String(bytes);
        }
        if (resultObj instanceof Collection<?> collection) {
            StringBuilder sb = new StringBuilder();
            for (Object item : collection) {
                if (sb.length() > 0) {
                    sb.append("\n");
                }
                if (item instanceof byte[] itemBytes) {
                    sb.append(new String(itemBytes));
                } else {
                    sb.append(String.valueOf(item));
                }
            }
            return sb.toString();
        }
        return String.valueOf(resultObj);
    }

    /**
     * 解析命令字符串，提取命令名（第一个空格前的词）。
     *
     * @param commandStr 完整命令字符串
     * @return 命令名（大写）
     */
    String parseCommand(String commandStr) {
        String trimmed = commandStr.trim();
        int spaceIndex = trimmed.indexOf(' ');
        if (spaceIndex > 0) {
            return trimmed.substring(0, spaceIndex).toUpperCase();
        }
        return trimmed.toUpperCase();
    }

    /**
     * 解析命令字符串，将命令名后的参数拆分为 byte[][] 数组。
     * <p>
     * 例如 "KEYS *" 拆分为 [byte[]("*")]，"GET mykey" 拆分为 [byte[]("mykey")]。
     * 若命令无参数（如 "PING"），返回空数组。
     * </p>
     *
     * @param commandStr 完整命令字符串
     * @return 命令参数的 byte 数组
     */
    byte[][] parseArgs(String commandStr) {
        String trimmed = commandStr.trim();
        int spaceIndex = trimmed.indexOf(' ');
        if (spaceIndex <= 0) {
            return new byte[0][0];
        }
        String argsPart = trimmed.substring(spaceIndex + 1).trim();
        if (argsPart.isEmpty()) {
            return new byte[0][0];
        }
        String[] args = argsPart.split("\\s+");
        byte[][] result = new byte[args.length][];
        for (int i = 0; i < args.length; i++) {
            result[i] = args[i].getBytes();
        }
        return result;
    }
}