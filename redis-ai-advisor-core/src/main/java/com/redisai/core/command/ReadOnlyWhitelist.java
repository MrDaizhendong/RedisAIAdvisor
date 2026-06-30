package com.redisai.core.command;

import com.redisai.core.config.RedisAiAdvisorProperties;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 只读命令白名单。
 * <p>
 * 从配置 {@code redis-ai-advisor.nl-query.read-only-commands} 中解析只读命令列表，
 * 提供命令安全性校验。所有 Redis 写命令在任意模式下都必须经过人工确认才能执行。
 * </p>
 * <p>
 * 配置格式支持逗号分隔的字符串列表，如 {@code "GET, MGET, HGET"} 会拆分为 3 个独立命令。
 * 所有命令统一转为大写存储，校验时大小写不敏感。
 * </p>
 */
@Component
public class ReadOnlyWhitelist {

    private static final Logger log = LoggerFactory.getLogger(ReadOnlyWhitelist.class);

    private final RedisAiAdvisorProperties advisorProperties;

    /** 只读命令白名单集合（大写） */
    private Set<String> readOnlyCommands = Collections.emptySet();

    public ReadOnlyWhitelist(RedisAiAdvisorProperties advisorProperties) {
        this.advisorProperties = advisorProperties;
    }

    /**
     * 初始化白名单集合。
     * <p>
     * 从 {@code NlQueryConfig.readOnlyCommands} 中读取配置，按逗号拆分并去除空白，
     * 统一转为大写后存入 HashSet。
     * </p>
     */
    @PostConstruct
    public void init() {
        List<String> configList = advisorProperties.getNlQuery().getReadOnlyCommands();
        if (configList == null || configList.isEmpty()) {
            log.warn("只读命令白名单为空，所有命令将被视为写命令");
            readOnlyCommands = Collections.emptySet();
            return;
        }

        Set<String> commands = new HashSet<>();
        for (String entry : configList) {
            if (entry == null || entry.isBlank()) {
                continue;
            }
            // 配置中可能是逗号分隔的字符串，如 "GET, MGET, HGET"
            for (String cmd : entry.split(",")) {
                String trimmed = cmd.trim().toUpperCase();
                if (!trimmed.isEmpty()) {
                    commands.add(trimmed);
                }
            }
        }

        readOnlyCommands = Collections.unmodifiableSet(commands);
        log.info("只读命令白名单初始化完成，共 {} 条命令", readOnlyCommands.size());
    }

    /**
     * 判断指定命令是否在只读白名单中。
     *
     * @param command Redis 命令（如 "GET", "LRANGE", "HGETALL"），大小写不敏感
     * @return true 表示是只读命令
     */
    public boolean isReadOnly(String command) {
        if (command == null || command.isBlank()) {
            return false;
        }
        return readOnlyCommands.contains(command.trim().toUpperCase());
    }

    /**
     * 获取所有支持的只读命令列表。
     * <p>
     * 可用于前端展示（用户可执行哪些命令）或注入 Prompt 告知 LLM 可用的只读命令范围。
     * </p>
     *
     * @return 只读命令集合（不可修改）
     */
    public Set<String> getAllReadOnlyCommands() {
        return readOnlyCommands;
    }
}