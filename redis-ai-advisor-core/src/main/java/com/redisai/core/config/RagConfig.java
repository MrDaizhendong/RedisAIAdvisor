package com.redisai.core.config;

import io.milvus.client.MilvusServiceClient;
import io.milvus.param.ConnectParam;
import io.milvus.param.R;
import io.milvus.param.collection.HasCollectionParam;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.milvus.MilvusVectorStore;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * RAG 基础设施配置类。
 * <p>
 * 负责创建 Milvus 客户端连接和 Spring AI 的 {@link VectorStore} Bean，
 * 供 {@link com.redisai.core.ai.RagService} 进行向量检索。
 * 所有连接参数从 {@link RedisAiAdvisorProperties.RagConfig} 读取。
 * </p>
 * <p>
 * 注意：RAG 嵌入模型默认使用 OpenAI 嵌入（通过 {@link EmbeddingModel} 自动配置），
 * 需在 application.yml 中配置 {@code spring.ai.openai.api-key} 等参数。
 * 后续可扩展为支持多嵌入模型（如 DeepSeek、百炼等）。
 * </p>
 */
@Slf4j
@Configuration
public class RagConfig {

    @Autowired
    private RedisAiAdvisorProperties advisorProperties;

    /**
     * 创建 Milvus 服务客户端 Bean。
     * <p>
     * 根据配置中的 host 和 port 建立与 Milvus Standalone 的连接。
     * 连接参数通过 {@link ConnectParam} 构建。
     * </p>
     *
     * @return MilvusServiceClient 实例
     */
    @Bean
    public MilvusServiceClient milvusClient() {
        RedisAiAdvisorProperties.RagConfig ragConfig = advisorProperties.getRag();
        String host = ragConfig.getMilvus().getHost();
        int port = ragConfig.getMilvus().getPort();

        log.info("正在连接 Milvus 服务: {}:{}", host, port);

        ConnectParam connectParam = ConnectParam.newBuilder()
                .withHost(host)
                .withPort(port)
                .build();

        MilvusServiceClient client = new MilvusServiceClient(connectParam);

        // 确保 Collection 存在（如果不存在则记录警告，不自动创建）
        String collectionName = ragConfig.getMilvus().getCollectionName();
        HasCollectionParam hasCollectionParam = HasCollectionParam.newBuilder()
                .withCollectionName(collectionName)
                .build();
        R<Boolean> hasCollection = client.hasCollection(hasCollectionParam);
        if (hasCollection.getData() != null && hasCollection.getData()) {
            log.info("Milvus Collection '{}' 已存在，连接就绪", collectionName);
        } else {
            log.warn("Milvus Collection '{}' 不存在，请手动创建后使用 RAG 功能。" +
                    " 向量维度建议设为 1536（兼容 OpenAI text-embedding-ada-002）。", collectionName);
        }

        return client;
    }

    /**
     * 创建 Spring AI VectorStore Bean（Milvus 实现）。
     * <p>
     * 使用 {@link MilvusVectorStore} 封装 Milvus 客户端，
     * 提供统一的向量存储接口。如果 {@link EmbeddingModel} Bean 不可用
     * （如未配置 OpenAI API Key），则返回 null 并记录警告。
     * </p>
     * <p>
     * 注意：{@link EmbeddingModel} 由 Spring AI 自动配置提供，
     * 需要 {@code spring-ai-openai-spring-boot-starter} 依赖和相关配置。
     * </p>
     *
     * @param milvusClient   Milvus 客户端
     * @param embeddingModel 嵌入模型（自动注入，可能为 null）
     * @return MilvusVectorStore 实例，或 null（嵌入模型不可用时）
     */
    @Bean
    public VectorStore milvusVectorStore(MilvusServiceClient milvusClient,
                                         @Autowired(required = false) EmbeddingModel embeddingModel) {
        if (embeddingModel == null) {
            log.warn("EmbeddingModel Bean 不可用，RAG 向量检索功能将无法使用。" +
                    " 请确保 spring-ai-openai-spring-boot-starter 已正确配置 API Key。");
            return null;
        }

        RedisAiAdvisorProperties.RagConfig ragConfig = advisorProperties.getRag();
        String collectionName = ragConfig.getMilvus().getCollectionName();

        log.info("创建 MilvusVectorStore，Collection: {}", collectionName);

        return MilvusVectorStore.builder(milvusClient, embeddingModel)
                .collectionName(collectionName)
                .build();
    }
}