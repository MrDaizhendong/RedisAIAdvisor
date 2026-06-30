package com.redisai.core.rag;

import org.springframework.ai.document.Document;

import java.util.List;

/**
 * 向量存储适配器统一接口。
 * <p>
 * 封装不同向量数据库（Milvus、Qdrant、Weaviate 等）的底层差异，
 * 为上层提供一致的增删查 API。所有具体实现类必须通过此接口接入。
 * </p>
 *
 * @since 1.0.0
 */
public interface VectorStoreAdapter {

    /**
     * 批量添加文档及其向量到向量数据库。
     * <p>
     * 文档对象中已包含文本内容和元数据，实现类负责将其向量化后（或直接使用
     * 已嵌入的向量）写入底层向量数据库。
     * </p>
     *
     * @param documents 文档列表（Spring AI 的 Document 对象，包含文本和元数据）
     */
    void addDocuments(List<Document> documents);

    /**
     * 根据文档 ID 列表批量删除向量数据。
     * <p>
     * 用于知识库更新时移除过期或已删除的文档，保持向量数据库与源文档一致。
     * </p>
     *
     * @param documentIds 要删除的文档 ID 列表
     */
    void deleteDocuments(List<String> documentIds);

    /**
     * 基于查询向量进行相似性搜索。
     * <p>
     * 将查询向量与向量数据库中已存储的文档向量进行相似度计算，
     * 返回最相似的 topK 个文档。
     * </p>
     *
     * @param queryEmbedding 查询向量（通常由 Embedding 模型生成）
     * @param topK           返回最相似的结果数量
     * @return 相似文档列表，按相似度降序排列
     */
    List<Document> similaritySearch(float[] queryEmbedding, int topK);

    /**
     * 获取当前适配器所连接的向量数据库类型标识。
     * <p>
     * 返回值为小写字符串，例如 "milvus"、"qdrant"、"weaviate"，
     * 用于日志记录、配置校验和工厂类路由。
     * </p>
     *
     * @return 向量数据库类型字符串
     */
    String getProviderName();

    /**
     * 确保目标 Collection 存在，如果不存在则自动创建。
     * <p>
     * 默认实现为空操作（适配需要时由子类覆写）。Milvus 和 Qdrant 等需要
     * 预先创建 Collection 的向量数据库必须覆写此方法。
     * </p>
     *
     * @param collectionName Collection 名称（支持多模块独立 Collection）
     * @param dimension      向量维度（由 Embedding 模型决定）
     * @return true 表示 Collection 已存在或创建成功，false 表示创建失败
     */
    default boolean ensureCollection(String collectionName, int dimension) {
        return true;
    }

    /**
     * 将 Collection 加载到内存中。
     * <p>
     * 默认空实现，子类（如 MilvusVectorStoreAdapter）可覆写以调用底层
     * 向量数据库的加载 API。Milvus 要求必须先创建索引才能加载 Collection。
     * </p>
     *
     * @param collectionName 要加载的 Collection 名称
     */
    default void loadCollection(String collectionName) {
        // 默认空实现，子类可选覆写
    }
}