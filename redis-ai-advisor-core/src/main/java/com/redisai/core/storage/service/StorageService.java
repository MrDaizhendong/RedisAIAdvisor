package com.redisai.core.storage.service;

import com.redisai.core.storage.entity.*;
import com.redisai.core.storage.repository.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * 基础存储服务，统一封装所有持久化操作。
 * <p>
 * 为上层业务服务（MemoryAdvisorService、NlQueryService 等）提供简洁的数据存取接口，
 * 隐藏 JPA Repository 细节。所有写操作均在事务中执行。
 * </p>
 */
@Service
public class StorageService {

    private static final Logger log = LoggerFactory.getLogger(StorageService.class);

    private final MetricsSnapshotRepository metricsSnapshotRepo;
    private final SlowlogRecordRepository slowlogRecordRepo;
    private final DiagnosisEventRepository diagnosisEventRepo;
    private final QueryHistoryRepository queryHistoryRepo;
    private final RagKnowledgeSyncRepository ragKnowledgeSyncRepo;

    public StorageService(MetricsSnapshotRepository metricsSnapshotRepo,
                          SlowlogRecordRepository slowlogRecordRepo,
                          DiagnosisEventRepository diagnosisEventRepo,
                          QueryHistoryRepository queryHistoryRepo,
                          RagKnowledgeSyncRepository ragKnowledgeSyncRepo) {
        this.metricsSnapshotRepo = metricsSnapshotRepo;
        this.slowlogRecordRepo = slowlogRecordRepo;
        this.diagnosisEventRepo = diagnosisEventRepo;
        this.queryHistoryRepo = queryHistoryRepo;
        this.ragKnowledgeSyncRepo = ragKnowledgeSyncRepo;
    }

    // ==================== 指标快照 ====================

    /**
     * 保存单条指标快照。
     *
     * @param snapshot 指标快照实体
     * @return 保存后的实体（含自增 ID）
     */
    @Transactional
    public MetricsSnapshot saveMetricsSnapshot(MetricsSnapshot snapshot) {
        return metricsSnapshotRepo.save(snapshot);
    }

    /**
     * 批量保存指标快照。
     *
     * @param snapshots 指标快照列表
     * @return 保存后的实体列表
     */
    @Transactional
    public List<MetricsSnapshot> saveMetricsSnapshots(List<MetricsSnapshot> snapshots) {
        return metricsSnapshotRepo.saveAll(snapshots);
    }

    /**
     * 获取指定实例、指定指标在时间范围内的趋势数据。
     *
     * @param instanceId Redis 实例标识
     * @param metricName 指标名称
     * @param from       开始时间
     * @param to         结束时间
     * @return 按采样时间升序排列的快照列表
     */
    public List<MetricsSnapshot> getMetricsTrend(String instanceId, String metricName,
                                                  LocalDateTime from, LocalDateTime to) {
        return metricsSnapshotRepo.findByInstanceIdAndMetricNameAndSampledAtBetween(
                instanceId, metricName, from, to);
    }

    // ==================== 慢查询记录 ====================

    /**
     * 保存慢查询记录。
     *
     * @param record 慢查询记录实体
     * @return 保存后的实体
     */
    @Transactional
    public SlowlogRecord saveSlowlogRecord(SlowlogRecord record) {
        return slowlogRecordRepo.save(record);
    }

    /**
     * 获取指定实例最近 N 条慢查询记录。
     *
     * @param instanceId Redis 实例标识
     * @param limit      返回条数上限
     * @return 按发生时间降序排列的慢查询列表
     */
    public List<SlowlogRecord> getRecentSlowlogs(String instanceId, int limit) {
        Pageable pageable = PageRequest.of(0, limit);
        return slowlogRecordRepo.findByInstanceIdOrderByLoggedAtDesc(instanceId, pageable);
    }

    // ==================== 诊断事件 ====================

    /**
     * 保存诊断事件。
     *
     * @param event 诊断事件实体
     * @return 保存后的实体
     */
    @Transactional
    public DiagnosisEvent saveDiagnosisEvent(DiagnosisEvent event) {
        return diagnosisEventRepo.save(event);
    }

    /**
     * 获取未处理事件总数。
     *
     * @return 未处理事件数量
     */
    public long getUnhandledEventsCount() {
        return diagnosisEventRepo.countByIsHandled(false);
    }

    /**
     * 标记诊断事件为已处理。
     * <p>
     * 设置处理人、处理时间，完成工单闭环。
     * </p>
     *
     * @param eventId   事件 ID
     * @param handledBy 处理人标识
     * @return 更新后的实体，若事件不存在则返回 null
     */
    @Transactional
    public DiagnosisEvent markEventHandled(Long eventId, String handledBy) {
        Optional<DiagnosisEvent> opt = diagnosisEventRepo.findById(eventId);
        if (opt.isPresent()) {
            DiagnosisEvent event = opt.get();
            event.setIsHandled(true);
            event.setHandledBy(handledBy);
            event.setHandledAt(LocalDateTime.now());
            DiagnosisEvent saved = diagnosisEventRepo.save(event);
            log.info("诊断事件已标记为已处理: eventId={}, handledBy={}", eventId, handledBy);
            return saved;
        }
        log.warn("诊断事件不存在: eventId={}", eventId);
        return null;
    }

    // ==================== 查询历史 ====================

    /**
     * 保存查询历史记录。
     *
     * @param history 查询历史实体
     * @return 保存后的实体
     */
    @Transactional
    public QueryHistory saveQueryHistory(QueryHistory history) {
        return queryHistoryRepo.save(history);
    }

    /**
     * 获取指定实例最近 N 条查询历史。
     *
     * @param instanceId Redis 实例标识
     * @param limit      返回条数上限
     * @return 按创建时间降序排列的查询历史列表
     */
    public List<QueryHistory> getRecentQueries(String instanceId, int limit) {
        Pageable pageable = PageRequest.of(0, limit);
        return queryHistoryRepo.findByInstanceIdOrderByCreatedAtDesc(instanceId, pageable);
    }

    // ==================== RAG 知识同步 ====================

    /**
     * 保存或更新知识同步状态（幂等操作）。
     * <p>
     * 先按 knowledgeSource 查找已有记录，若存在则更新字段后保存，
     * 否则直接新增一条记录。
     * </p>
     *
     * @param sync 知识同步记录实体
     * @return 保存后的实体
     */
    @Transactional
    public RagKnowledgeSync saveOrUpdateKnowledgeSync(RagKnowledgeSync sync) {
        Optional<RagKnowledgeSync> existing = ragKnowledgeSyncRepo.findByKnowledgeSource(sync.getKnowledgeSource());
        if (existing.isPresent()) {
            RagKnowledgeSync record = existing.get();
            record.setSourceVersion(sync.getSourceVersion());
            record.setDocumentsCount(sync.getDocumentsCount());
            record.setLastSyncAt(sync.getLastSyncAt());
            record.setSyncStatus(sync.getSyncStatus());
            record.setErrorMessage(sync.getErrorMessage());
            return ragKnowledgeSyncRepo.save(record);
        }
        return ragKnowledgeSyncRepo.save(sync);
    }

    // ==================== 数据维护 ====================

    /**
     * 清理超过保留天数的过期指标数据。
     *
     * @param retentionDays 数据保留天数
     */
    @Transactional
    public void cleanExpiredMetrics(int retentionDays) {
        LocalDateTime before = LocalDateTime.now().minusDays(retentionDays);
        metricsSnapshotRepo.deleteBySampledAtBefore(before);
        log.info("已清理 {} 天前的过期指标数据 (before={})", retentionDays, before);
    }
}