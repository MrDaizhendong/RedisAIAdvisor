package com.redisai.core.collector;

import com.redisai.core.config.RedisAiAdvisorProperties;
import com.redisai.core.storage.entity.DiagnosisEvent;
import com.redisai.core.storage.entity.SlowlogRecord;
import com.redisai.core.storage.service.StorageService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Redis 慢查询采集器。
 * <p>
 * 通过 {@code SLOWLOG GET} 命令采集 Redis 实例的慢查询日志，
 * 过滤出超过阈值的记录后保存到 {@code slowlog_records} 表。
 * 本组件设计为被动调用，由上层定时任务触发。
 * </p>
 */
@Component
public class SlowlogCollector {

    private static final Logger log = LoggerFactory.getLogger(SlowlogCollector.class);

    /**
     * 危险命令黑名单（大写）。
     * <p>
     * 当慢查询中的命令命中此黑名单时，生成诊断事件告警。
     * 包含可能造成数据丢失、服务降级或安全风险的高危命令。
     * </p>
     */
    private static final Set<String> DANGEROUS_COMMANDS = Set.of(
            "FLUSHDB", "FLUSHALL", "CONFIG", "KEYS", "SHUTDOWN", "DEBUG",
            "RENAME", "BGREWRITEAOF", "BGSAVE", "SAVE", "SLAVEOF", "REPLICAOF",
            "MODULE", "SCRIPT KILL", "SCRIPT FLUSH", "CLUSTER", "ACL"
    );

    private final RedisAiAdvisorProperties advisorProperties;
    private final StorageService storageService;
    private final StringRedisTemplate redisTemplate;

    public SlowlogCollector(RedisAiAdvisorProperties advisorProperties,
                            StorageService storageService,
                            StringRedisTemplate redisTemplate) {
        this.advisorProperties = advisorProperties;
        this.storageService = storageService;
        this.redisTemplate = redisTemplate;
    }

    /**
     * 采集指定 Redis 实例的慢查询日志。
     * <p>
     * 执行 {@code SLOWLOG GET 128} 获取最近 128 条慢查询记录，
     * 过滤出执行耗时超过 {@code slowlogThresholdUs} 的记录，
     * 逐条保存到数据库。
     * </p>
     *
     * @param instanceId Redis 实例标识
     * @return 采集到的慢查询记录列表
     */
    public List<SlowlogRecord> collectSlowlogs(String instanceId) {
        RedisAiAdvisorProperties.FaultDiagnoserConfig config = advisorProperties.getFaultDiagnoser();
        if (!config.isEnabled() || !config.isSlowlogAnalysisEnabled()) {
            log.debug("慢查询分析未启用，跳过采集: instanceId={}", instanceId);
            return List.of();
        }

        log.info("开始采集 Redis 慢查询: instanceId={}", instanceId);
        List<SlowlogRecord> records = new ArrayList<>();

        try {
            List<Object> rawEntries = redisTemplate.execute((RedisCallback<List<Object>>) connection -> {
                List<byte[]> args = new ArrayList<>();
                args.add("GET".getBytes());
                args.add("128".getBytes());
                Object result = connection.execute("SLOWLOG", args.toArray(new byte[0][]));
                return (List<Object>) result;
            });

            if (rawEntries == null || rawEntries.isEmpty()) {
                log.debug("无慢查询记录: instanceId={}", instanceId);
                return records;
            }

            int threshold = config.getSlowlogThresholdUs();
            for (Object rawEntry : rawEntries) {
                try {
                    SlowlogRecord record = parseSlowlogEntry(rawEntry, instanceId, threshold);
                    if (record != null) {
                        storageService.saveSlowlogRecord(record);
                        records.add(record);
                    }
                } catch (Exception e) {
                    log.warn("解析慢查询条目失败，跳过: instanceId={}, error={}", instanceId, e.getMessage());
                }
            }

            log.info("慢查询采集完成: instanceId={}, 采集数={}", instanceId, records.size());

            // 危险命令检测
            if (!records.isEmpty()) {
                List<DiagnosisEvent> dangerousEvents = checkDangerousCommands(records, instanceId);
                for (DiagnosisEvent event : dangerousEvents) {
                    storageService.saveDiagnosisEvent(event);
                }
                if (!dangerousEvents.isEmpty()) {
                    log.warn("检测到 {} 条危险命令执行: instanceId={}", dangerousEvents.size(), instanceId);
                }
            }

        } catch (Exception e) {
            log.error("采集 Redis 慢查询失败: instanceId={}, error={}", instanceId, e.getMessage(), e);
        }

        return records;
    }

    /**
     * 解析单条 SLOWLOG GET 返回的条目。
     * <p>
     * SLOWLOG GET 返回格式为 List，每条记录包含：
     * [0] 慢查询 ID（Long）
     * [1] 时间戳（Long，Unix 秒）
     * [2] 执行耗时（Long，微秒）
     * [3] 命令数组（List of byte[] 或 List of String）
     * [4] 客户端 IP（String）
     * [5] 客户端名称（String）
     * </p>
     *
     * @param rawEntry  SLOWLOG 返回的单条记录
     * @param instanceId Redis 实例标识
     * @param threshold  慢查询阈值（微秒），低于此值的记录将被过滤
     * @return 解析后的 SlowlogRecord，若低于阈值则返回 null
     */
    @SuppressWarnings("unchecked")
    SlowlogRecord parseSlowlogEntry(Object rawEntry, String instanceId, int threshold) {
        if (!(rawEntry instanceof List<?> entryList) || entryList.size() < 5) {
            log.warn("SLOWLOG 条目格式异常，期望 List 至少 5 个元素，实际: {}", rawEntry);
            return null;
        }

        // [0] ID
        Object idObj = entryList.get(0);
        long id = (idObj instanceof Number) ? ((Number) idObj).longValue() : 0L;

        // [1] 时间戳（Unix 秒）
        Object tsObj = entryList.get(1);
        long timestamp = (tsObj instanceof Number) ? ((Number) tsObj).longValue() : 0L;
        LocalDateTime loggedAt = LocalDateTime.ofInstant(Instant.ofEpochSecond(timestamp), ZoneId.systemDefault());

        // [2] 执行耗时（微秒）
        Object execTimeObj = entryList.get(2);
        long executionTimeUs = (execTimeObj instanceof Number) ? ((Number) execTimeObj).longValue() : 0L;

        // 过滤低于阈值的记录
        if (executionTimeUs < threshold) {
            return null;
        }

        // [3] 命令数组
        String command = "";
        String argsSummary = "";
        if (entryList.size() > 3 && entryList.get(3) instanceof List<?> cmdList) {
            if (!cmdList.isEmpty()) {
                Object firstCmd = cmdList.get(0);
                command = firstCmd instanceof byte[] ? new String((byte[]) firstCmd) : String.valueOf(firstCmd);
                // 拼接参数摘要
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < Math.min(cmdList.size(), 10); i++) {
                    if (i > 0) sb.append(" ");
                    Object arg = cmdList.get(i);
                    String argStr = arg instanceof byte[] ? new String((byte[]) arg) : String.valueOf(arg);
                    // 截断过长的参数
                    if (argStr.length() > 100) {
                        argStr = argStr.substring(0, 100) + "...";
                    }
                    sb.append(argStr);
                }
                argsSummary = sb.toString();
            }
        }

        // [4] 客户端 IP
        String clientIp = "";
        if (entryList.size() > 4 && entryList.get(4) != null) {
            Object ipObj = entryList.get(4);
            clientIp = ipObj instanceof byte[] ? new String((byte[]) ipObj) : String.valueOf(ipObj);
        }

        return SlowlogRecord.builder()
                .instanceId(instanceId)
                .command(command)
                .executionTimeUs(executionTimeUs)
                .clientIp(clientIp)
                .argsSummary(argsSummary)
                .loggedAt(loggedAt)
                .build();
    }

    /**
     * 检查慢查询记录中是否包含危险命令。
     * <p>
     * 遍历采集到的慢查询记录，提取完整命令字符串（优先使用 {@code argsSummary}，
     * 回退到 {@code command}），转为大写后与 {@link #DANGEROUS_COMMANDS} 黑名单匹配。
     * 命中则生成诊断事件，事件类型为 {@code dangerous_command}，严重级别为 {@code warn}。
     * 单条记录命中多个黑名单条目时仅生成一条事件。
     * </p>
     *
     * @param records    本次采集的慢查询记录列表
     * @param instanceId Redis 实例标识
     * @return 命中的诊断事件列表，无命中时返回空列表
     */
    private List<DiagnosisEvent> checkDangerousCommands(List<SlowlogRecord> records, String instanceId) {
        List<DiagnosisEvent> events = new ArrayList<>();

        for (SlowlogRecord record : records) {
            String fullCommand = (record.getArgsSummary() != null && !record.getArgsSummary().isBlank())
                    ? record.getArgsSummary().toUpperCase()
                    : record.getCommand().toUpperCase();

            for (String dangerousCmd : DANGEROUS_COMMANDS) {
                if (fullCommand.startsWith(dangerousCmd)) {
                    String rawData = String.format(
                            "{\"command\":\"%s\",\"argsSummary\":\"%s\",\"executionTimeUs\":%d,\"clientIp\":\"%s\",\"loggedAt\":\"%s\"}",
                            record.getCommand() != null ? record.getCommand() : "",
                            record.getArgsSummary() != null ? record.getArgsSummary() : "",
                            record.getExecutionTimeUs() != null ? record.getExecutionTimeUs() : 0,
                            record.getClientIp() != null ? record.getClientIp() : "",
                            record.getLoggedAt() != null ? record.getLoggedAt().toString() : ""
                    );

                    DiagnosisEvent event = DiagnosisEvent.builder()
                            .instanceId(instanceId)
                            .eventType("dangerous_command")
                            .severity("warn")
                            .aiDiagnosis(String.format(
                                    "检测到危险命令执行: **%s**，执行时间: %s，耗时: %d 微秒",
                                    record.getCommand(),
                                    record.getLoggedAt() != null ? record.getLoggedAt().toString() : "未知",
                                    record.getExecutionTimeUs() != null ? record.getExecutionTimeUs() : 0))
                            .suggestion(String.format(
                                    "该命令属于高危操作，建议人工审查执行原因和影响范围。命令详情: %s",
                                    record.getArgsSummary() != null ? record.getArgsSummary() : record.getCommand()))
                            .rawData(rawData)
                            .build();

                    events.add(event);
                    log.warn("检测到危险命令: instanceId={}, command={}, argsSummary={}",
                            instanceId, record.getCommand(), record.getArgsSummary());
                    break;
                }
            }
        }

        return events;
    }
}