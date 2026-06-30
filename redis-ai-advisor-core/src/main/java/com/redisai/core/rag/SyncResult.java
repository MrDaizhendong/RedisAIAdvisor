package com.redisai.core.rag;

import lombok.Builder;
import lombok.Data;

/**
 * RAG 增量同步结果。
 * <p>
 * 封装单次 {@link RagSyncService#executeSync} 调用的统计信息，
 * 包括变更文件分类统计、成功/失败数量、总文本块数等，便于前端展示同步进度。
 * </p>
 *
 * @since 1.0.0
 */
@Data
@Builder
public class SyncResult {

    /** 扫描到的总文件数（本地目录中检测到的所有文件） */
    private int totalFiles;

    /** 新增文件数（数据库无记录） */
    private int addedFiles;

    /** 修改文件数（数据库有记录但哈希值变化） */
    private int modifiedFiles;

    /** 删除文件数（数据库有记录但本地文件已不存在） */
    private int deletedFiles;

    /** 成功同步的文件数 */
    private int successFiles;

    /** 同步失败的文件数 */
    private int failedFiles;

    /** 同步的总文本块数（所有成功同步文件的 chunk 总数） */
    private long totalChunks;

    /** 失败文件的简要汇总，格式为 "文件1: 失败原因; 文件2: 失败原因" */
    private String errorSummary;
}