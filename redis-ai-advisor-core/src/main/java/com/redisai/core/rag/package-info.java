/**
 * 向量存储适配器包。
 * <p>
 * 提供统一的向量数据库访问接口（{@link com.redisai.core.rag.VectorStoreAdapter}）
 * 及各种具体实现（Milvus、Qdrant、Weaviate 等），封装不同向量数据库的底层差异，
 * 为上层 RAG 服务提供一致的 API。
 * </p>
 *
 * @since 1.0.0
 */
package com.redisai.core.rag;