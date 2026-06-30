package com.redisai.core.collector;

import com.redisai.core.config.RedisAiAdvisorProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Redis 健康检查采集器。
 * <p>
 * 通过执行 {@code PING}、{@code INFO REPLICATION}、{@code INFO STATS}、
 * {@code INFO PERSISTENCE} 等命令检查 Redis 实例的运行状态，
 * 汇总各项指标并检测异常。本组件设计为被动调用，由上层定时任务触发。
 * </p>
 */
@Component
public class HealthCheckCollector {

    private static final Logger log = LoggerFactory.getLogger(HealthCheckCollector.class);

    private final RedisAiAdvisorProperties advisorProperties;
    private final StringRedisTemplate redisTemplate;

    public HealthCheckCollector(RedisAiAdvisorProperties advisorProperties,
                                StringRedisTemplate redisTemplate) {
        this.advisorProperties = advisorProperties;
        this.redisTemplate = redisTemplate;
    }

    /**
     * 执行 Redis 实例健康检查。
     * <p>
     * 检查项包括：
     * <ul>
     *   <li>连通性（PING）</li>
     *   <li>主从复制状态（INFO REPLICATION）</li>
     *   <li>命令统计（INFO STATS）</li>
     *   <li>持久化状态（INFO PERSISTENCE）</li>
     * </ul>
     * 若检测到异常（如复制延迟、连接拒绝、持久化失败），记录警告日志。
     * </p>
     *
     * @param instanceId Redis 实例标识
     * @return 健康检查结果 Map，包含各检查项的状态
     */
    public Map<String, Object> checkHealth(String instanceId) {
        RedisAiAdvisorProperties.FaultDiagnoserConfig config = advisorProperties.getFaultDiagnoser();
        if (!config.isEnabled()) {
            log.debug("故障解释器未启用，跳过健康检查: instanceId={}", instanceId);
            return Map.of("instanceId", instanceId, "status", "disabled");
        }

        log.info("开始执行 Redis 健康检查: instanceId={}", instanceId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("instanceId", instanceId);
        result.put("checkTime", java.time.LocalDateTime.now().toString());

        // 1. 连通性检查
        boolean pingOk = checkPing(result);
        if (!pingOk) {
            result.put("overall", "unreachable");
            log.warn("Redis 实例不可达: instanceId={}", instanceId);
            return result;
        }

        // 2. 主从复制检查
        if (config.isReplicationMonitorEnabled()) {
            checkReplication(result, config);
        }

        // 3. 命令统计检查
        checkStats(result);

        // 4. 持久化检查
        if (config.isPersistenceAlertEnabled()) {
            checkPersistence(result);
        }

        // 汇总整体状态
        boolean hasWarning = result.containsKey("replicationWarning")
                || result.containsKey("persistenceWarning")
                || result.containsKey("statsWarning");
        if (hasWarning) {
            result.put("overall", "warning");
        } else {
            result.put("overall", "healthy");
        }

        log.info("健康检查完成: instanceId={}, overall={}", instanceId, result.get("overall"));
        return result;
    }

    /**
     * 执行 PING 命令检查连通性。
     */
    private boolean checkPing(Map<String, Object> result) {
        try {
            String pong = redisTemplate.execute((RedisCallback<String>) connection -> {
                return connection.ping();
            });
            result.put("ping", "PONG".equals(pong) ? "ok" : "fail");
            return "PONG".equals(pong);
        } catch (Exception e) {
            result.put("ping", "fail");
            result.put("pingError", e.getMessage());
            return false;
        }
    }

    /**
     * 执行 INFO REPLICATION 检查主从复制状态。
     */
    private void checkReplication(Map<String, Object> result, RedisAiAdvisorProperties.FaultDiagnoserConfig config) {
        try {
            String infoReplication = redisTemplate.execute((RedisCallback<String>) connection -> {
                Object rawResult = connection.execute("INFO", "REPLICATION".getBytes());
                return rawResult instanceof byte[] bytes ? new String(bytes) : null;
            });

            if (infoReplication == null) {
                result.put("replication", "unavailable");
                return;
            }

            Map<String, String> replInfo = parseInfoResponse(infoReplication);
            String role = replInfo.getOrDefault("role", "unknown");
            result.put("replicationRole", role);

            if ("slave".equals(role)) {
                String masterLinkStatus = replInfo.get("master_link_status");
                result.put("masterLinkStatus", masterLinkStatus != null ? masterLinkStatus : "unknown");

                if (!"up".equals(masterLinkStatus)) {
                    result.put("replicationWarning", "主从连接断开");
                    log.warn("主从复制异常: master_link_status={}", masterLinkStatus);
                }

                String lagSeconds = replInfo.get("master_last_io_seconds_ago");
                if (lagSeconds != null) {
                    try {
                        int lag = Integer.parseInt(lagSeconds);
                        result.put("replicationLagSeconds", lag);
                        if (lag > config.getReplicationLagWarnSeconds()) {
                            result.put("replicationWarning", "主从复制延迟 " + lag + " 秒");
                            log.warn("主从复制延迟告警: lag={}s, threshold={}s",
                                    lag, config.getReplicationLagWarnSeconds());
                        }
                    } catch (NumberFormatException ignored) {
                    }
                }
            }

            result.put("connectedSlaves", replInfo.getOrDefault("connected_slaves", "0"));

        } catch (Exception e) {
            result.put("replication", "error");
            result.put("replicationError", e.getMessage());
            log.warn("INFO REPLICATION 执行失败: {}", e.getMessage());
        }
    }

    /**
     * 执行 INFO STATS 检查命令统计。
     */
    private void checkStats(Map<String, Object> result) {
        try {
            String infoStats = redisTemplate.execute((RedisCallback<String>) connection -> {
                Object rawResult = connection.execute("INFO", "STATS".getBytes());
                return rawResult instanceof byte[] bytes ? new String(bytes) : null;
            });

            if (infoStats == null) {
                result.put("stats", "unavailable");
                return;
            }

            Map<String, String> statsInfo = parseInfoResponse(infoStats);

            String rejectedConnections = statsInfo.get("rejected_connections");
            if (rejectedConnections != null) {
                int rejected = Integer.parseInt(rejectedConnections);
                result.put("rejectedConnections", rejected);
                if (rejected > 0) {
                    result.put("statsWarning", "存在 " + rejected + " 次被拒绝的连接");
                    log.warn("存在被拒绝的连接: rejected_connections={}", rejected);
                }
            }

            result.put("totalConnectionsReceived", statsInfo.getOrDefault("total_connections_received", "0"));
            result.put("totalCommandsProcessed", statsInfo.getOrDefault("total_commands_processed", "0"));
            result.put("instantaneousOpsPerSec", statsInfo.getOrDefault("instantaneous_ops_per_sec", "0"));

        } catch (Exception e) {
            result.put("stats", "error");
            result.put("statsError", e.getMessage());
            log.warn("INFO STATS 执行失败: {}", e.getMessage());
        }
    }

    /**
     * 执行 INFO PERSISTENCE 检查持久化状态。
     */
    private void checkPersistence(Map<String, Object> result) {
        try {
            String infoPersistence = redisTemplate.execute((RedisCallback<String>) connection -> {
                Object rawResult = connection.execute("INFO", "PERSISTENCE".getBytes());
                return rawResult instanceof byte[] bytes ? new String(bytes) : null;
            });

            if (infoPersistence == null) {
                result.put("persistence", "unavailable");
                return;
            }

            Map<String, String> persistInfo = parseInfoResponse(infoPersistence);

            // RDB 状态
            String rdbStatus = persistInfo.get("rdb_last_bgsave_status");
            result.put("rdbLastBgsaveStatus", rdbStatus != null ? rdbStatus : "unknown");
            if ("err".equals(rdbStatus)) {
                result.put("persistenceWarning", "RDB 持久化失败");
                log.warn("RDB 持久化异常: rdb_last_bgsave_status=err");
            }

            // AOF 状态
            String aofEnabled = persistInfo.get("aof_enabled");
            result.put("aofEnabled", "1".equals(aofEnabled) ? true : false);

            if ("1".equals(aofEnabled)) {
                String aofStatus = persistInfo.get("aof_last_write_status");
                result.put("aofLastWriteStatus", aofStatus != null ? aofStatus : "unknown");
                if ("err".equals(aofStatus)) {
                    result.put("persistenceWarning", "AOF 持久化失败");
                    log.warn("AOF 持久化异常: aof_last_write_status=err");
                }
            }

            result.put("rdbLastSaveTime", persistInfo.getOrDefault("rdb_last_save_time", "0"));

        } catch (Exception e) {
            result.put("persistence", "error");
            result.put("persistenceError", e.getMessage());
            log.warn("INFO PERSISTENCE 执行失败: {}", e.getMessage());
        }
    }

    /**
     * 解析 INFO 命令返回的 key:value 格式文本。
     */
    private Map<String, String> parseInfoResponse(String infoText) {
        Map<String, String> result = new HashMap<>();
        if (infoText == null || infoText.isBlank()) {
            return result;
        }

        for (String line : infoText.split("\r?\n")) {
            line = line.trim();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            int colonIndex = line.indexOf(':');
            if (colonIndex < 0) {
                continue;
            }
            String key = line.substring(0, colonIndex).trim();
            String value = line.substring(colonIndex + 1).trim();
            result.put(key, value);
        }
        return result;
    }
}