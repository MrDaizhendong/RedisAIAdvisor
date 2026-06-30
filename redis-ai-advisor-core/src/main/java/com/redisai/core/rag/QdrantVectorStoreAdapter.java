package com.redisai.core.rag;

import io.qdrant.client.PointIdFactory;
import io.qdrant.client.QdrantClient;
import io.qdrant.client.QdrantGrpcClient;
import io.qdrant.client.ValueFactory;
import io.qdrant.client.VectorsFactory;
import io.qdrant.client.grpc.Collections.Distance;
import io.qdrant.client.grpc.Collections.VectorParams;
import io.qdrant.client.grpc.Common.PointId;
import io.qdrant.client.grpc.Points.PointStruct;
import io.qdrant.client.grpc.Points.ScoredPoint;
import io.qdrant.client.grpc.Points.SearchPoints;
import io.qdrant.client.grpc.Points.WithPayloadSelector;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutionException;

/**
 * Qdrant 向量数据库适配器。
 * <p>
 * 基于 {@link QdrantClient} 实现 {@link VectorStoreAdapter} 接口，
 * 封装 Qdrant 的文档插入、删除和相似性搜索操作。Qdrant 客户端
 * 使用 gRPC 协议通信，默认端口为 6334。
 * </p>
 *
 * <h3>Payload 约定</h3>
 * <p>
 * 每个点（Point）的 payload 中存储 {@code "content"} 字段，
 * 值为文档的文本内容。点 ID 使用文档的 UUID 字符串。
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
 * Collection 名称默认为 {@code redis_knowledge}，向量维度由
 * 首次插入的 embedding 长度动态确定。可通过 {@link #ensureCollection(int)}
 * 方法预先创建 Collection。
 * </p>
 *
 * @since 1.0.0
 */
@Slf4j
@Component
@ConditionalOnClass(name = "io.qdrant.client.QdrantClient")
public class QdrantVectorStoreAdapter implements VectorStoreAdapter {

    private static final String COLLECTION_NAME = "redis_knowledge";
    private static final String PAYLOAD_KEY_CONTENT = "content";
    private static final String EMBEDDING_KEY = "embedding";
    private static final String SCORE_KEY = "score";

    private final QdrantClient qdrantClient;

    /**
     * 使用默认参数构造适配器，连接本地 Qdrant 实例（localhost:6334，非 TLS）。
     * <p>
     * 后续可通过 RagConfig 注入自定义参数。
     * </p>
     */
    public QdrantVectorStoreAdapter() {
        this.qdrantClient = new QdrantClient(
                QdrantGrpcClient.newBuilder("localhost", 6334, false).build()
        );
        log.info("QdrantVectorStoreAdapter 初始化完成，连接 localhost:6334（gRPC）");
    }

    // ==================== VectorStoreAdapter 实现 ====================

    /**
     * 批量添加文档及其向量到 Qdrant。
     * <p>
     * 遍历每个 {@link Document}，从其 metadata 中提取 {@code "embedding"} 键
     * 对应的 {@code float[]} 向量，连同文档 ID 和文本内容（存入 payload）一起
     * 通过 gRPC upsert 到 {@code redis_knowledge} Collection。
     * 如果文档的 metadata 中缺少 embedding 或 embedding 为空，则跳过该文档并记录警告。
     * 如果文档 ID 为空，则自动生成 UUID。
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

        List<PointStruct> points = new ArrayList<>();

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

            // 提取 content
            String content = doc.getFormattedContent();
            if (content == null || content.isBlank()) {
                content = "";
            }

            // 构建 PointStruct
            PointId pointId = PointIdFactory.id(UUID.fromString(docId));
            PointStruct point = PointStruct.newBuilder()
                    .setId(pointId)
                    .setVectors(VectorsFactory.vectors(embeddingArray))
                    .putAllPayload(Map.of(PAYLOAD_KEY_CONTENT, ValueFactory.value(content)))
                    .build();
            points.add(point);
        }

        if (points.isEmpty()) {
            log.warn("所有文档均缺少有效的 embedding，未执行 upsert 操作");
            return;
        }

        try {
            qdrantClient.upsertAsync(COLLECTION_NAME, points).get();
            log.info("成功向 Qdrant upsert {} 条文档", points.size());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.error("向 Qdrant upsert 文档时被中断", e);
        } catch (ExecutionException e) {
            log.error("向 Qdrant upsert 文档失败: {}", e.getCause().getMessage(), e);
        }
    }

    /**
     * 根据文档 ID 列表批量删除 Qdrant 中的向量数据。
     * <p>
     * 将文档 ID 字符串转换为 UUID 后构建 {@link PointId} 列表，
     * 调用 Qdrant 的 delete 方法删除对应的点。
     * </p>
     *
     * @param documentIds 要删除的文档 ID 列表（UUID 字符串）
     */
    @Override
    public void deleteDocuments(List<String> documentIds) {
        if (documentIds == null || documentIds.isEmpty()) {
            log.debug("deleteDocuments 被调用，但 ID 列表为空，跳过");
            return;
        }

        List<PointId> pointIds = new ArrayList<>();
        for (String id : documentIds) {
            try {
                pointIds.add(PointIdFactory.id(UUID.fromString(id)));
            } catch (IllegalArgumentException e) {
                log.warn("无效的文档 ID 格式（非 UUID），跳过: {}", id);
            }
        }

        if (pointIds.isEmpty()) {
            log.warn("所有文档 ID 均为无效格式，未执行删除操作");
            return;
        }

        try {
            qdrantClient.deleteAsync(COLLECTION_NAME, pointIds).get();
            log.info("成功从 Qdrant 删除 {} 条文档", pointIds.size());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.error("从 Qdrant 删除文档时被中断", e);
        } catch (ExecutionException e) {
            log.error("从 Qdrant 删除文档失败: {}", e.getCause().getMessage(), e);
        }
    }

    /**
     * 基于查询向量在 Qdrant 中进行相似性搜索。
     * <p>
     * 将查询向量与 {@code redis_knowledge} Collection 中的点向量进行
     * 相似度比较，返回最相似的 topK 个文档。搜索结果中包含文档 ID、
     * 文本内容（从 payload 中提取）和相似度分数（存入 metadata 的 {@code "score"} 键）。
     * </p>
     *
     * @param queryEmbedding 查询向量
     * @param topK           返回最相似的结果数量
     * @return 相似文档列表，按相似度降序排列；搜索失败时返回空列表
     */
    @Override
    public List<Document> similaritySearch(float[] queryEmbedding, int topK) {
        if (queryEmbedding == null || queryEmbedding.length == 0) {
            log.warn("查询向量为空，返回空结果");
            return Collections.emptyList();
        }

        // 转换 float[] 为 List<Float>
        List<Float> queryVector = new ArrayList<>(queryEmbedding.length);
        for (float v : queryEmbedding) {
            queryVector.add(v);
        }

        SearchPoints searchRequest = SearchPoints.newBuilder()
                .setCollectionName(COLLECTION_NAME)
                .addAllVector(queryVector)
                .setLimit(topK)
                .setWithPayload(WithPayloadSelector.newBuilder().setEnable(true).build())
                .build();

        List<ScoredPoint> results;
        try {
            results = qdrantClient.searchAsync(searchRequest).get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.error("Qdrant 相似性搜索时被中断", e);
            return Collections.emptyList();
        } catch (ExecutionException e) {
            log.error("Qdrant 相似性搜索失败: {}", e.getCause().getMessage(), e);
            return Collections.emptyList();
        }

        List<Document> documents = new ArrayList<>();
        for (ScoredPoint point : results) {
            String docId = "";
            if (point.getId().hasUuid()) {
                docId = point.getId().getUuid();
            }

            float score = point.getScore();

            // 从 payload 中提取 content
            String content = "";
            Map<String, io.qdrant.client.grpc.JsonWithInt.Value> payload = point.getPayloadMap();
            if (payload.containsKey(PAYLOAD_KEY_CONTENT)) {
                content = payload.get(PAYLOAD_KEY_CONTENT).getStringValue();
            }

            Document doc = Document.builder()
                    .id(docId)
                    .text(content)
                    .metadata(SCORE_KEY, score)
                    .build();
            documents.add(doc);
        }

        log.debug("Qdrant 相似性搜索完成，返回 {} 条结果", documents.size());
        return documents;
    }

    /**
     * 返回当前适配器的向量数据库类型标识。
     *
     * @return 固定返回 {@code "qdrant"}
     */
    @Override
    public String getProviderName() {
        return "qdrant";
    }

    // ==================== Collection 生命周期管理 ====================

    /**
     * 确保 {@code redis_knowledge} Collection 存在。
     * <p>
     * 检查 Collection 是否存在，如果不存在则尝试创建。
     * 创建时使用 Cosine 距离度量。由于此方法需要知道向量维度
     * （由 Embedding 模型决定），调用者需传入正确的维度值。
     * </p>
     * <p>
     * 注意：此方法不在构造函数中自动调用，预留入口供后续同步逻辑使用。
     * </p>
     *
     * @param dimension 向量维度（如 OpenAI embedding 为 1536）
     * @return true 表示 Collection 已存在或创建成功，false 表示创建失败
     */
    public boolean ensureCollection(int dimension) {
        try {
            Boolean exists = qdrantClient.collectionExistsAsync(COLLECTION_NAME).get();
            if (exists != null && exists) {
                log.info("Qdrant Collection '{}' 已存在", COLLECTION_NAME);
                return true;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.error("检查 Qdrant Collection 是否存在时被中断", e);
            return false;
        } catch (ExecutionException e) {
            log.error("检查 Qdrant Collection 是否存在时失败: {}", e.getCause().getMessage(), e);
            return false;
        }

        log.info("Qdrant Collection '{}' 不存在，尝试创建（维度={}，距离度量=Cosine）", COLLECTION_NAME, dimension);

        VectorParams vectorParams = VectorParams.newBuilder()
                .setSize(dimension)
                .setDistance(Distance.Cosine)
                .build();

        try {
            qdrantClient.createCollectionAsync(COLLECTION_NAME, vectorParams).get();
            log.info("Qdrant Collection '{}' 创建成功，维度={}", COLLECTION_NAME, dimension);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.error("创建 Qdrant Collection 时被中断", e);
            return false;
        } catch (ExecutionException e) {
            log.error("创建 Qdrant Collection 失败: {}", e.getCause().getMessage(), e);
            return false;
        }
    }
}