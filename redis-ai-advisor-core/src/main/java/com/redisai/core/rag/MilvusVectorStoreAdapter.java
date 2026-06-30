package com.redisai.core.rag;

import io.milvus.client.MilvusServiceClient;
import io.milvus.grpc.DataType;
import io.milvus.grpc.DescribeIndexResponse;
import io.milvus.grpc.MutationResult;
import io.milvus.grpc.SearchResultData;
import io.milvus.grpc.SearchResults;
import io.milvus.param.MetricType;
import io.milvus.param.R;
import io.milvus.param.R.Status;
import io.milvus.param.RpcStatus;
import io.milvus.param.collection.CreateCollectionParam;
import io.milvus.param.collection.FieldType;
import io.milvus.param.collection.HasCollectionParam;
import io.milvus.param.collection.LoadCollectionParam;
import io.milvus.param.dml.DeleteParam;
import io.milvus.param.dml.InsertParam;
import io.milvus.param.dml.SearchParam;
import io.milvus.param.index.CreateIndexParam;
import io.milvus.param.index.DescribeIndexParam;
import io.milvus.param.IndexType;
import io.milvus.response.SearchResultsWrapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Milvus 向量数据库适配器。
 * <p>
 * 基于 {@link MilvusServiceClient} 实现 {@link VectorStoreAdapter} 接口，
 * 封装 Milvus 的文档插入、删除和相似性搜索操作。
 * </p>
 *
 * <h3>Collection Schema 要求</h3>
 * <p>
 * 此适配器假定目标 Milvus Collection 包含以下字段：
 * <ul>
 *   <li>{@code doc_id} — VARCHAR，主键，存储文档唯一标识</li>
 *   <li>{@code content} — VARCHAR，存储文档文本内容</li>
 *   <li>{@code embedding} — FLOAT_VECTOR，向量维度需与 Embedding 模型输出一致</li>
 * </ul>
 * Collection 名称默认为 {@code redis_knowledge}，可通过
 * {@code redis-ai-advisor.rag.milvus.collection-name} 配置。
 * </p>
 *
 * <h3>Embedding 约定</h3>
 * <p>
 * 调用 {@link #addDocuments(List)} 时，每个 {@link Document} 的 metadata 中
 * 必须包含键为 {@code "embedding"}、值为 {@code float[]} 的条目。
 * 如果缺少此条目，该文档将被跳过并记录警告。
 * </p>
 *
 * @since 1.0.0
 */
@Slf4j
public class MilvusVectorStoreAdapter implements VectorStoreAdapter {

    private static final String FIELD_ID = "doc_id";
    private static final String FIELD_CONTENT = "content";
    private static final String FIELD_EMBEDDING = "embedding";
    private static final String EMBEDDING_KEY = "embedding";
    private static final String SCORE_KEY = "score";

    private final MilvusServiceClient milvusClient;
    private final String collectionName;

    /**
     * 构造器注入 MilvusServiceClient 和 Collection 名称。
     *
     * @param milvusClient   Milvus 服务客户端（由 RagConfig 创建）
     * @param collectionName 向量集合名称，从配置中读取，不再硬编码
     */
    public MilvusVectorStoreAdapter(MilvusServiceClient milvusClient, String collectionName) {
        this.milvusClient = milvusClient;
        this.collectionName = collectionName;
    }

    // ==================== VectorStoreAdapter 实现 ====================

    /**
     * 批量添加文档及其向量到 Milvus。
     * <p>
     * 遍历每个 {@link Document}，从其 metadata 中提取 {@code "embedding"} 键
     * 对应的 {@code float[]} 向量，连同文档 ID 和文本内容一起插入到
     * {@code redis_knowledge} Collection。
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

        List<String> docIds = new ArrayList<>();
        List<String> contents = new ArrayList<>();
        List<List<Float>> embeddings = new ArrayList<>();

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

            // 转换 float[] 为 List<Float>
            List<Float> vector = new ArrayList<>(embeddingArray.length);
            for (float v : embeddingArray) {
                vector.add(v);
            }

            docIds.add(docId);
            contents.add(content);
            embeddings.add(vector);
        }

        if (docIds.isEmpty()) {
            log.warn("所有文档均缺少有效的 embedding，未执行插入操作");
            return;
        }

        // 构建 InsertParam（Milvus SDK 2.3.x Field 构造器无需显式传入 DataType）
        List<InsertParam.Field> fields = new ArrayList<>();
        fields.add(new InsertParam.Field(FIELD_ID, docIds));
        fields.add(new InsertParam.Field(FIELD_CONTENT, contents));
        fields.add(new InsertParam.Field(FIELD_EMBEDDING, embeddings));

        InsertParam insertParam = InsertParam.newBuilder()
                .withCollectionName(collectionName)
                .withFields(fields)
                .build();

        R<MutationResult> response = milvusClient.insert(insertParam);
        if (response.getStatus() == Status.Success.getCode()) {
            log.info("成功向 Milvus 插入 {} 条文档", docIds.size());
        } else {
            String errorMsg = "向 Milvus 插入文档失败: " + response.getMessage();
            log.error(errorMsg);
            throw new RuntimeException(errorMsg);
        }
    }

    /**
     * 根据文档 ID 列表批量删除 Milvus 中的向量数据。
     * <p>
     * 使用 Milvus 的表达式删除功能，通过 {@code doc_id in [...]} 条件
     * 匹配并删除指定 ID 的文档。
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

        // 构建删除表达式：doc_id in ['id1', 'id2', ...]
        String idList = documentIds.stream()
                .map(id -> "'" + id.replace("'", "\\'") + "'")
                .collect(Collectors.joining(", "));
        String expr = FIELD_ID + " in [" + idList + "]";

        DeleteParam deleteParam = DeleteParam.newBuilder()
                .withCollectionName(collectionName)
                .withExpr(expr)
                .build();

        R<MutationResult> response = milvusClient.delete(deleteParam);
        if (response.getStatus() == Status.Success.getCode()) {
            log.info("成功从 Milvus 删除 {} 条文档", documentIds.size());
        } else {
            log.error("从 Milvus 删除文档失败: {}", response.getMessage());
        }
    }

    /**
     * 基于查询向量在 Milvus 中进行相似性搜索。
     * <p>
     * 将查询向量与 {@code redis_knowledge} Collection 中的文档向量进行
     * 相似度比较，返回最相似的 topK 个文档。搜索结果中包含文档 ID、
     * 文本内容和相似度分数（存入 metadata 的 {@code "score"} 键）。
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

        // 转换 float[] 为 List<List<Float>>
        List<Float> queryVector = new ArrayList<>(queryEmbedding.length);
        for (float v : queryEmbedding) {
            queryVector.add(v);
        }

        // 构建搜索参数
        SearchParam searchParam = SearchParam.newBuilder()
                .withCollectionName(collectionName)
                .withVectorFieldName(FIELD_EMBEDDING)
                .withVectors(Collections.singletonList(queryVector))
                .withOutFields(List.of(FIELD_ID, FIELD_CONTENT))
                .withTopK(topK)
                .withMetricType(MetricType.IP)
                .build();

        R<SearchResults> response = milvusClient.search(searchParam);
        if (response.getStatus() != Status.Success.getCode()) {
            log.error("Milvus 相似性搜索失败: {}", response.getMessage());
            return Collections.emptyList();
        }

        // 使用 SearchResultsWrapper 解析结果
        SearchResults searchResults = response.getData();
        SearchResultData resultData = searchResults.getResults();
        SearchResultsWrapper wrapper = new SearchResultsWrapper(resultData);

        // 获取 ID-Score 列表（索引 0 表示第一个查询向量）
        List<SearchResultsWrapper.IDScore> idScores = wrapper.getIDScore(0);

        List<Document> documents = new ArrayList<>();
        for (SearchResultsWrapper.IDScore idScore : idScores) {
            String docId = idScore.getStrID();
            float score = idScore.getScore();

            // 从 fieldValues 中提取 content
            String content = "";
            Object contentObj = idScore.getFieldValues().get(FIELD_CONTENT);
            if (contentObj != null) {
                content = contentObj.toString();
            }

            Document doc = Document.builder()
                    .id(docId)
                    .text(content)
                    .metadata(SCORE_KEY, score)
                    .build();
            documents.add(doc);
        }

        log.debug("Milvus 相似性搜索完成，返回 {} 条结果", documents.size());
        return documents;
    }

    /**
     * 返回当前适配器的向量数据库类型标识。
     *
     * @return 固定返回 {@code "milvus"}
     */
    @Override
    public String getProviderName() {
        return "milvus";
    }

    // ==================== Collection 生命周期管理 ====================

    /**
     * 确保目标 Collection 存在。
     * <p>
     * 检查指定名称的 Collection 是否存在，如果不存在则尝试创建。
     * 由于此方法需要知道向量维度（由 Embedding 模型决定），
     * 调用者需传入正确的维度值。支持多模块独立 Collection。
     * </p>
     *
     * @param collectionName Collection 名称（支持多模块独立 Collection）
     * @param dimension      向量维度（如 OpenAI embedding 为 1536）
     * @return true 表示 Collection 已存在或创建成功，false 表示创建失败
     */
    @Override
    public boolean ensureCollection(String collectionName, int dimension) {
        HasCollectionParam hasParam = HasCollectionParam.newBuilder()
                .withCollectionName(collectionName)
                .build();
        R<Boolean> hasResponse = milvusClient.hasCollection(hasParam);

        boolean collectionReady;

        if (hasResponse.getStatus() == Status.Success.getCode()
                && hasResponse.getData() != null && hasResponse.getData()) {
            log.info("Milvus Collection '{}' 已存在", collectionName);
            collectionReady = true;
        } else {
            log.info("Milvus Collection '{}' 不存在，尝试创建（维度={}）", collectionName, dimension);

            FieldType idField = FieldType.newBuilder()
                    .withName(FIELD_ID)
                    .withDataType(DataType.VarChar)
                    .withPrimaryKey(true)
                    .withMaxLength(256)
                    .build();

            FieldType contentField = FieldType.newBuilder()
                    .withName(FIELD_CONTENT)
                    .withDataType(DataType.VarChar)
                    .withMaxLength(65535)
                    .build();

            FieldType embeddingField = FieldType.newBuilder()
                    .withName(FIELD_EMBEDDING)
                    .withDataType(DataType.FloatVector)
                    .withDimension(dimension)
                    .build();

            CreateCollectionParam createParam = CreateCollectionParam.newBuilder()
                    .withCollectionName(collectionName)
                    .withDescription("Redis AI Advisor 知识库向量集合")
                    .addFieldType(idField)
                    .addFieldType(contentField)
                    .addFieldType(embeddingField)
                    .build();

            R<RpcStatus> createResponse = milvusClient.createCollection(createParam);
            if (createResponse.getStatus() == Status.Success.getCode()) {
                log.info("Milvus Collection '{}' 创建成功，维度={}", collectionName, dimension);
                collectionReady = true;
            } else {
                log.error("Milvus Collection '{}' 创建失败: {}", collectionName, createResponse.getMessage());
                return false;
            }
        }

        // 为 embedding 字段创建索引（如不存在）
        // 无论 Collection 是已存在还是新创建，都确保索引存在
        try {
            R<DescribeIndexResponse> descResp = milvusClient.describeIndex(
                    DescribeIndexParam.newBuilder()
                            .withCollectionName(collectionName)
                            .build());
            DescribeIndexResponse indexResp = descResp.getData();
            if (indexResp == null || indexResp.getIndexDescriptionsList() == null
                    || indexResp.getIndexDescriptionsList().isEmpty()) {
                milvusClient.createIndex(
                        CreateIndexParam.newBuilder()
                                .withCollectionName(collectionName)
                                .withFieldName(FIELD_EMBEDDING)
                                .withIndexType(IndexType.AUTOINDEX)
                                .withMetricType(MetricType.COSINE)
                                .build());
                log.info("已为 Collection '{}' 的 embedding 字段创建索引", collectionName);
            } else {
                log.info("Collection '{}' 的索引已存在，跳过创建", collectionName);
            }
        } catch (Exception e) {
            log.warn("为 Collection '{}' 创建索引失败: {}", collectionName, e.getMessage());
        }

        return true;
    }

    /**
     * 将 Collection 加载到内存中。
     * <p>
     * 在同步流程数据写入后调用，确保 Collection 可用于向量检索。
     * 加载失败仅记录 warn 日志，不抛出异常，不中断同步流程。
     * </p>
     *
     * @param collectionName 要加载的 Collection 名称
     */
    @Override
    public void loadCollection(String collectionName) {
        try {
            milvusClient.loadCollection(
                    LoadCollectionParam.newBuilder()
                            .withCollectionName(collectionName)
                            .build());
            log.info("已加载 Collection '{}' 到内存", collectionName);
        } catch (Exception e) {
            log.warn("加载 Collection '{}' 到内存失败: {}", collectionName, e.getMessage());
        }
    }
}