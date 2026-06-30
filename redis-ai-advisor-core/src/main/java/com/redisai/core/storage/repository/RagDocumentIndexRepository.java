package com.redisai.core.storage.repository;

import com.redisai.core.storage.entity.RagDocumentIndexEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * RAG 文档索引 Repository，对应 {@code rag_document_index} 表。
 * <p>
 * 提供按文件路径、同步状态和哈希值查询的能力，支撑增量同步的
 * 新增/修改/删除识别逻辑。
 * </p>
 *
 * @since 1.0.0
 */
@Repository
public interface RagDocumentIndexRepository extends JpaRepository<RagDocumentIndexEntity, Long> {

    /**
     * 按文件路径查找索引记录。
     *
     * @param filePath 文档绝对路径
     * @return 索引记录（可能为空）
     */
    Optional<RagDocumentIndexEntity> findByFilePath(String filePath);

    /**
     * 按同步状态筛选索引记录。
     *
     * @param syncStatus 同步状态（pending / syncing / synced / failed）
     * @return 匹配的索引记录列表
     */
    List<RagDocumentIndexEntity> findBySyncStatus(String syncStatus);

    /**
     * 查询哈希值不匹配的记录，用于识别被修改的文件。
     * <p>
     * 返回所有 fileHash 不等于指定值的记录，通常与已知的旧哈希值
     * 对比，识别内容已变更的文档。
     * </p>
     *
     * @param fileHash 旧的文件哈希值
     * @return 哈希值不匹配的索引记录列表
     */
    List<RagDocumentIndexEntity> findByFileHashNot(String fileHash);
}