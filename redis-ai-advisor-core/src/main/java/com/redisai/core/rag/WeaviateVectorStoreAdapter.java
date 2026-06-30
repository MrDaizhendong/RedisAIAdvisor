package com.redisai.core.rag;

import io.weaviate.client6.v1.api.WeaviateClient;
import io.weaviate.client6.v1.api.collections.CollectionConfig;
import io.weaviate.client6.v1.api.collections.CollectionHandle;
import io.weaviate.client6.v1.api.collections.Property;
import io.weaviate.client6.v1.api.collections.Vectors;
import io.weaviate.client6.v1.api.collections.WeaviateObject;
import io.weaviate.client6.v1.api.collections.query.Metadata;
import io.weaviate.client6.v1.api.collections.query.QueryResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Weaviate 向量数据库适配器。
 * <p>
 * 基于 Weaviate Java Client v6（{@code io.weaviate:client6}）实现
 * {@link VectorStoreAdapter} 接口，封装 Weaviate 的文档插入、删除和
 * 相似性搜索操作。Weaviate 客户端同时使用 HTTP（Schema 管理）和
 * gRPC（数据操作）协议，默认端口分别为 8080 和 50051。
 * </p>
 *
 * <h3>Schema 概念</h3>
 * <p>
 * Weaviate 使用 Class（即 Collection）来组织数据。Class 中定义
 * 属性（Property）和向量化器（Vectorizer）。本适配器使用
 * {@code none} 向量化器，即由外部提供向量，不依赖 Weaviate 内置的
 * 向量化模块。
 * </p>
 *
 * <h3>Embedding 约定</h3>
 * <p>
 * 调用 {@link #addDocuments(List)} 时，每个 {@link Document} 的 metadata 中
 * 必须包含键为 {@code "embedding"}、值为 {@code float[]} 的条目。
 * 如果缺少此条目，该文档将被跳过并记录警告。
 * </p>
 *
 * <h3>Collection 管理</h3>
 * <p>
 * Collection 名称默认为 {@code Redis_knowledge}（Weaviate 要求首字母大写）。
 * 可通过 {@link #ensureCollection()} 方法预先创建 Class，
 * 创建时定义 {@code content} 文本属性和 {@code none} 向量化器。
 * </p>
 *
 * @since 1.0.0
 */
@Slf4j
@Component
@ConditionalOnClass(name = "io.weaviate.client6.v1.api.WeaviateClient")
public class WeaviateVectorStoreAdapter implements VectorStoreAdapter {

    /** Weaviate Class 名称（首字母大写，符合 Weaviate 命名规范） */
    private static final String COLLECTION_NAME = "Redis_knowledge";

    /** 存储文档内容的属性名 */
    private static final String PROPERTY_CONTENT = "content";

    /** metadata 中 embedding 的键名 */
    private static final String EMBEDDING_KEY = "embedding";

    /** 结果中 similarity score 的键名 */
    private static final String SCORE_KEY = "score";

    private final WeaviateClient weaviateClient;

    /**
     * 使用默认参数构造适配器，连接本地 Weaviate 实例。
     * <p>
     * 默认连接 localhost，HTTP 端口 8080，gRPC 端口 50051，使用 http 协议。
     * 后续可通过 RagConfig 注入自定义参数。
     * </p>
     */
    public WeaviateVectorStoreAdapter() {
        this.weaviateClient = WeaviateClient.connectToCustom(config ->
                config.scheme("http")
                        .httpHost("localhost")
                        .httpPort(8080)
                        .grpcHost("localhost")
                        .grpcPort(50051)
        );
        log.info("WeaviateVectorStoreAdapter 初始化完成，连接 localhost:8080（HTTP）/ localhost:50051（gRPC）");
    }

    // ==================== VectorStoreAdapter 实现 ====================

    /**
     * 批量添加文档及其向量到 Weaviate。
     * <p>
     * 遍历每个 {@link Document}，从其 metadata 中提取 {@code "embedding"} 键
     * 对应的 {@code float[]} 向量，连同文档 ID 和文本内容一起插入到
     * {@code Redis_knowledge} Class。如果文档的 metadata 中缺少 embedding
     * 或 embedding 为空，则跳过该文档并记录警告。如果文档 ID 为空，则自动生成 UUID。
     * </p>
     *
     * @param documents 文档列表，每个文档需在 metadata 中包含 "embedding" 键
     */
    @Override
    public void addDocuments(List<Document> documents) {
        if (documents == null || documents.isEmpty()) {
            log.debug("addDocuments 被调用，但文档列表为空，跳过");
            return;
        }

        CollectionHandle<Map<String, Object>> collection = getCollection();

        List<WeaviateObject<Map<String, Object>>> weaviateObjects = new ArrayList<>();

        for (Document doc : documents) {
            // 提取 embedding
            Object embeddingObj = doc.getMetadata().get(EMBEDDING_KEY);
            if (embeddingObj == null) {
                log.warn("文档 {} 缺少 embedding 字段，跳过", doc.getId());
                continue;
            }

            float[] embeddingArray;
            if (embeddingObj instanceof float[]) {
                embeddingArray = (float[]) embeddingObj;
            } else {
                log.warn("文档 {} 的 embedding 字段类型不是 float[]，跳过", doc.getId());
                continue;
            }

            if (embeddingArray.length == 0) {
                log.warn("文档 {} 的 embedding 为空，跳过", doc.getId());
                continue;
            }

            // 提取 ID
            String docId = doc.getId();
            if (docId == null || docId.isBlank()) {
                docId = UUID.randomUUID().toString();
                log.debug("文档 ID 为空，自动生成 UUID: {}", docId);
            }
            final String finalDocId = docId;

            // 提取 content
            String content = doc.getFormattedContent();
            if (content == null || content.isBlank()) {
                content = "";
            }
            final String finalContent = content;

            // 构建 WeaviateObject
            WeaviateObject<Map<String, Object>> weaviateObject = WeaviateObject.of(builder ->
                    builder.uuid(finalDocId)
                            .properties(Map.of(PROPERTY_CONTENT, finalContent))
                            .vectors(Vectors.of(embeddingArray))
            );
            weaviateObjects.add(weaviateObject);
        }

        if (weaviateObjects.isEmpty()) {
            log.warn("所有文档均缺少有效的 embedding，未执行插入操作");
            return;
        }

        try {
            collection.data.insertMany(weaviateObjects);
            log.info("成功向 Weaviate 插入 {} 条文档", weaviateObjects.size());
        } catch (Exception e) {
            log.error("向 Weaviate 插入文档失败: {}", e.getMessage(), e);
        }
    }

    /**
     * 根据文档 ID 列表批量删除 Weaviate 中的向量数据。
     * <p>
     * 将文档 ID 字符串列表直接传递给 Weaviate 的 {@code deleteMany} 方法，
     * 删除对应的对象。Weaviate 中的对象 UUID 即为文档 ID。
     * </p>
     *
     * @param documentIds 要删除的文档 ID 列表
     */
    @Override
    public void deleteDocuments(List<String> documentIds) {
        if (documentIds == null || documentIds.isEmpty()) {
            log.debug("deleteDocuments 被调用，但 ID 列表为空，跳过");
            return;
        }

        CollectionHandle<Map<String, Object>> collection = getCollection();

        try {
            collection.data.deleteMany(documentIds.toArray(new String[0]));
            log.info("成功从 Weaviate 删除 {} 条文档", documentIds.size());
        } catch (Exception e) {
            log.error("从 Weaviate 删除文档失败: {}", e.getMessage(), e);
        }
    }

    /**
     * 基于查询向量进行相似性搜索。
     * <p>
     * 使用 Weaviate 的 {@code nearVector} 查询，在 {@code Redis_knowledge} Class
     * 中搜索与查询向量最相似的 topK 个对象。返回结果中每个 {@link Document}
     * 包含对象 UUID（作为 ID）、文本内容（从 {@code content} 属性获取）和
     * 相似度分数（从 {@code _additional.score} 字段获取，存入 metadata 的
     * {@code "score"} 键）。
     * </p>
     *
     * @param queryEmbedding 查询向量
     * @param topK           返回最相似的结果数量
     * @return 相似文档列表，按相似度降序排列；如发生异常则返回空列表
     */
    @Override
    public List<Document> similaritySearch(float[] queryEmbedding, int topK) {
        if (queryEmbedding == null || queryEmbedding.length == 0) {
            log.warn("similaritySearch 被调用，但查询向量为空");
            return Collections.emptyList();
        }

        CollectionHandle<Map<String, Object>> collection = getCollection();

        try {
            QueryResponse<Map<String, Object>> response =
                    collection.query.nearVector(
                            queryEmbedding,
                            builder -> builder.limit(topK)
                                    .returnProperties(PROPERTY_CONTENT)
                                    .returnMetadata(Metadata.SCORE)
                    );

            List<WeaviateObject<Map<String, Object>>> results = response.objects();

            if (results == null || results.isEmpty()) {
                log.debug("nearVector 查询未返回结果");
                return Collections.emptyList();
            }

            List<Document> documents = new ArrayList<>();
            for (WeaviateObject<Map<String, Object>> result : results) {
                String docId = result.uuid();
                Map<String, Object> props = result.properties();
                String content = props != null && props.get(PROPERTY_CONTENT) != null
                        ? props.get(PROPERTY_CONTENT).toString()
                        : "";

                // 提取相似度分数
                float score = 0.0f;
                if (result.queryMetadata() != null && result.queryMetadata().score() != null) {
                    score = result.queryMetadata().score();
                }

                Document doc = Document.builder()
                        .id(docId)
                        .text(content)
                        .metadata(SCORE_KEY, score)
                        .build();
                documents.add(doc);
            }

            log.debug("similaritySearch 返回 {} 条结果", documents.size());
            return documents;
        } catch (Exception e) {
            log.error("Weaviate 相似性搜索失败: {}", e.getMessage(), e);
            return Collections.emptyList();
        }
    }

    /**
     * 获取当前适配器所连接的向量数据库类型标识。
     *
     * @return 固定返回 {@code "weaviate"}
     */
    @Override
    public String getProviderName() {
        return "weaviate";
    }

    // ==================== Collection 管理 ====================

    /**
     * 获取 Weaviate Collection 句柄。
     * <p>
     * 通过 {@code collections.use()} 方法获取 {@code CollectionHandle}，
     * 用于后续的增删查操作。
     * </p>
     *
     * @return {@code Redis_knowledge} Class 对应的 CollectionHandle
     */
    private CollectionHandle<Map<String, Object>> getCollection() {
        return weaviateClient.collections.use(COLLECTION_NAME);
    }

    /**
     * 确保 Weaviate Class 存在，若不存在则创建。
     * <p>
     * 此方法预留供后续同步逻辑使用。创建的 Class 包含：
     * <ul>
     *   <li>{@code content} 属性 — 文本类型，存储文档内容</li>
     *   <li>向量化器设为 {@code none} — 由外部提供向量，不依赖内置向量化模块</li>
     * </ul>
     * 注意：Weaviate v6 客户端中，不指定 vectorConfig 即默认为 none 向量化器。
     * </p>
     *
     * @return 如果 Class 已存在或创建成功返回 {@code true}，创建失败返回 {@code false}
     */
    public boolean ensureCollection() {
        try {
            if (weaviateClient.collections.exists(COLLECTION_NAME)) {
                log.debug("Weaviate Class '{}' 已存在，无需创建", COLLECTION_NAME);
                return true;
            }

            CollectionConfig config = new CollectionConfig.Builder(COLLECTION_NAME)
                    .properties(Property.text(PROPERTY_CONTENT))
                    .build();

            weaviateClient.collections.create(config);
            log.info("成功创建 Weaviate Class '{}'（向量化器: none）", COLLECTION_NAME);
            return true;
        } catch (IOException e) {
            log.error("检查或创建 Weaviate Class '{}' 失败: {}", COLLECTION_NAME, e.getMessage(), e);
            return false;
        } catch (Exception e) {
            log.error("检查或创建 Weaviate Class '{}' 时发生未知错误: {}", COLLECTION_NAME, e.getMessage(), e);
            return false;
        }
    }
}