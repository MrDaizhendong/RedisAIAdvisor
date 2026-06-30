package com.redisai.core.ai;

import com.redisai.core.config.RedisAiAdvisorProperties;
import com.redisai.core.rag.VectorStoreAdapter;
import com.redisai.core.rag.VectorStoreAdapterFactory;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * RAG 检索增强服务。
 * <p>
 * 负责将用户查询文本转为向量，通过 {@link VectorStoreAdapterFactory} 获取向量存储适配器，
 * 在向量数据库中检索相关文档片段，经过相似度过滤后拼接为上下文字符串，
 * 供下游 AI 服务注入 Prompt。
 * </p>
 * <p>
 * 检索流程：
 * <ol>
 *   <li>检查 RAG 是否启用，未启用则返回空字符串</li>
 *   <li>调用 {@link EmbeddingModel} 将查询文本转为向量</li>
 *   <li>通过 {@link VectorStoreAdapterFactory} 获取适配器，执行相似度检索</li>
 *   <li>按相似度阈值过滤低相关度文档</li>
 *   <li>拼接剩余文档内容为上下文文本</li>
 * </ol>
 * </p>
 * <p>
 * 异常处理：如果 EmbeddingModel 或适配器不可用，
 * 将捕获异常并返回空字符串，记录警告日志，不中断上层调用。
 * </p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RagService {

    private final RedisAiAdvisorProperties advisorProperties;
    private final VectorStoreAdapterFactory vectorStoreAdapterFactory;

    @Autowired(required = false)
    private EmbeddingModel embeddingModel;

    /**
     * 检索相关知识并构建增强上下文（使用默认 Collection）。
     * <p>
     * 根据用户查询在 Milvus 向量数据库中检索语义相关的 Redis 知识文档，
     * 过滤低相关度结果后拼接为适合注入 LLM Prompt 的上下文字符串。
     * 默认使用配置中指定的 Collection 名称（通常为 {@code redis_knowledge}）。
     * </p>
     *
     * @param query 用户查询或诊断描述（中文自然语言）
     * @return 拼接好的上下文文本，可直接注入 Prompt；若 RAG 未启用或检索失败则返回空字符串
     */
    public String retrieveContext(String query) {
        String defaultCollectionName = advisorProperties.getRag().getMilvus().getCollectionName();
        return retrieveContext(query, defaultCollectionName);
    }

    /**
     * 按指定 Collection 检索相关知识并构建增强上下文。
     * <p>
     * 与 {@link #retrieveContext(String)} 逻辑相同，但使用指定的 Collection 名称
     * 而非默认配置。支持多模块独立知识库检索（如全局 redis_knowledge 和
     * 模块专属 redis_memory_knowledge）。
     * </p>
     *
     * @param query          用户查询或诊断描述（中文自然语言）
     * @param collectionName 目标 Milvus Collection 名称
     * @return 拼接好的上下文文本，可直接注入 Prompt；若 RAG 未启用或检索失败则返回空字符串
     */
    public String retrieveContext(String query, String collectionName) {
        RedisAiAdvisorProperties.RagConfig ragConfig = advisorProperties.getRag();

        // 1. 检查 RAG 是否启用
        if (!ragConfig.isEnabled()) {
            log.debug("RAG 未启用，跳过检索");
            return "";
        }

        // 2. 检查嵌入模型是否可用
        if (embeddingModel == null) {
            log.warn("EmbeddingModel 不可用，RAG 检索跳过。请检查 spring.ai.openai 配置。");
            return "";
        }

        try {
            // 3. 获取指定 Collection 的向量存储适配器
            VectorStoreAdapter adapter = vectorStoreAdapterFactory.getAdapter(collectionName);
            int topK = ragConfig.getMilvus().getTopK();
            double similarityThreshold = ragConfig.getMilvus().getSimilarityThreshold();

            log.info("RAG 检索: query='{}', collection={}, topK={}, threshold={}",
                    query, collectionName, topK, similarityThreshold);

            // 4. 将查询文本转为向量
            float[] queryEmbedding = embedQuery(query);

            // 5. 通过适配器执行相似度检索
            List<Document> documents = adapter.similaritySearch(queryEmbedding, topK);
            log.debug("RAG 检索返回 {} 条结果（collection={}）", documents.size(), collectionName);

            // 6. 相似度过滤
            List<Document> filteredDocs = filterBySimilarity(documents, similarityThreshold);

            if (filteredDocs.isEmpty()) {
                log.debug("RAG 检索结果经相似度过滤后为空（collection={}）", collectionName);
                return "";
            }

            // 7. 拼接上下文
            String context = buildContextString(filteredDocs);
            log.debug("RAG 上下文构建完成，collection={}，长度: {} 字符", collectionName, context.length());
            return context;

        } catch (Exception e) {
            log.warn("RAG 检索失败（collection={}）: {}，将返回空上下文", collectionName, e.getMessage(), e);
            return "";
        }
    }

    /**
     * 将查询文本转为向量嵌入。
     * <p>
     * 使用 {@link EmbeddingModel} 将查询文本转换为向量，
     * 供 {@link VectorStoreAdapter#similaritySearch(float[], int)} 使用。
     * </p>
     *
     * @param query 查询文本
     * @return 向量嵌入（float 数组）
     */
    private float[] embedQuery(String query) {
        return embeddingModel.embed(query);
    }

    /**
     * 按相似度阈值二次过滤文档列表。
     * <p>
     * 虽然 VectorStore 的 SearchRequest 已设置了相似度阈值，
     * 但部分实现可能不完全支持，因此在此做二次校验。
     * 文档的相似度分数存储在 metadata 的 {@code "distance"} 或 {@code "score"} 键中。
     * </p>
     *
     * @param documents 原始检索结果
     * @param threshold 相似度阈值
     * @return 过滤后的文档列表
     */
    private List<Document> filterBySimilarity(List<Document> documents, double threshold) {
        List<Document> filtered = new ArrayList<>();
        for (Document doc : documents) {
            Double score = getScore(doc);
            if (score == null || score >= threshold) {
                filtered.add(doc);
            } else {
                log.debug("文档被相似度过滤丢弃，score={}, threshold={}", score, threshold);
            }
        }
        return filtered;
    }

    /**
     * 从文档 metadata 中提取相似度分数。
     * <p>
     * Milvus 返回的分数可能存储在 {@code "distance"} 或 {@code "score"} 键中，
     * 优先尝试 {@code "score"}，其次 {@code "distance"}。
     * </p>
     *
     * @param doc 文档对象
     * @return 相似度分数，若无法获取则返回 null
     */
    private Double getScore(Document doc) {
        if (doc.getMetadata() == null) {
            return null;
        }
        Object scoreObj = doc.getMetadata().getOrDefault("score",
                doc.getMetadata().get("distance"));
        if (scoreObj instanceof Number num) {
            return num.doubleValue();
        }
        return null;
    }

    /**
     * 将文档列表拼接为上下文字符串。
     * <p>
     * 每个文档的 content 用换行分隔，并附带来源标记（如有）。
     * 格式如下：
     * <pre>
     * [来源: redis_docs]
     * 文档内容第一段...
     *
     * [来源: redis_best_practices]
     * 文档内容第二段...
     * </pre>
     * </p>
     *
     * @param documents 过滤后的文档列表
     * @return 拼接后的上下文文本
     */
    private String buildContextString(List<Document> documents) {
        StringBuilder sb = new StringBuilder();
        sb.append("以下是相关的 Redis 知识参考内容：\n\n");

        for (int i = 0; i < documents.size(); i++) {
            Document doc = documents.get(i);
            String source = (String) doc.getMetadata().getOrDefault("source", "redis_knowledge");
            sb.append("【参考 ").append(i + 1).append("，来源：").append(source).append("】\n");
            sb.append(doc.getText());
            sb.append("\n\n");
        }

        return sb.toString().trim();
    }
}