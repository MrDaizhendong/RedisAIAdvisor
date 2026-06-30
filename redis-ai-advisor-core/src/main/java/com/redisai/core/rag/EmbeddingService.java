package com.redisai.core.rag;

import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * 文本向量化服务。
 * <p>
 * 封装 Spring AI {@link EmbeddingModel} 的调用，将文本块转换为向量（float[]），
 * 为后续存入向量数据库（Milvus/Qdrant/Weaviate）做准备。
 * 支持单文本和批量文本向量化。
 * </p>
 *
 * <h3>使用示例</h3>
 * <pre>{@code
 * @Autowired
 * private EmbeddingService embeddingService;
 *
 * // 单文本向量化
 * float[] vector = embeddingService.embed("Redis 是内存数据库");
 *
 * // 批量向量化
 * List<float[]> vectors = embeddingService.embedBatch(List.of("文本1", "文本2"));
 * }</pre>
 *
 * <h3>依赖说明</h3>
 * <p>
 * 本服务依赖 Spring AI 自动配置的 {@link EmbeddingModel} Bean（如 OpenAI 或 Ollama）。
 * 如果未配置嵌入模型，调用 {@link #embed} 或 {@link #embedBatch} 将抛出
 * {@link IllegalStateException}。
 * 当前项目使用 Ollama + nomic-embed-text 模型，输出 768 维向量。
 * </p>
 *
 * @since 1.0.0
 */
@Slf4j
@Service
public class EmbeddingService {

    @Autowired(required = false)
    private EmbeddingModel embeddingModel;

    /**
     * 将单个文本块转换为向量。
     *
     * @param text 文本块，不能为 null 或空字符串
     * @return 向量（float 数组），维度取决于嵌入模型（nomic-embed-text 为 768 维）
     * @throws IllegalStateException 如果嵌入模型未配置（embeddingModel 为 null）
     * @throws RuntimeException     如果嵌入模型调用失败（网络错误、模型未加载等）
     */
    public float[] embed(String text) {
        checkEmbeddingModelAvailable();

        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("文本不能为 null 或空字符串");
        }

        try {
            log.debug("开始向量化单个文本: 长度 {} 字符", text.length());
            float[] result = embeddingModel.embed(text);
            log.debug("向量化完成: 维度 {}", result.length);
            return result;
        } catch (Exception e) {
            throw new RuntimeException("文本向量化失败: " + e.getMessage(), e);
        }
    }

    /**
     * 批量将文本块转换为向量列表。
     * <p>
     * 批量调用比逐条调用更高效，利用嵌入模型支持批量处理的特性。
     * </p>
     *
     * @param texts 文本块列表，不能为 null 或空列表
     * @return 向量列表，每个 float[] 对应一个输入文本，顺序与输入一致
     * @throws IllegalStateException 如果嵌入模型未配置（embeddingModel 为 null）
     * @throws RuntimeException     如果嵌入模型调用失败（网络错误、模型未加载等）
     */
    public List<float[]> embedBatch(List<String> texts) {
        checkEmbeddingModelAvailable();

        if (texts == null || texts.isEmpty()) {
            return List.of();
        }

        try {
            log.debug("开始批量向量化: {} 个文本块", texts.size());
            List<float[]> results = embeddingModel.embed(texts);
            log.debug("批量向量化完成: {} 个向量", results.size());
            return results;
        } catch (Exception e) {
            throw new RuntimeException("批量文本向量化失败: " + e.getMessage(), e);
        }
    }

    /**
     * 检查嵌入模型是否可用。
     *
     * @throws IllegalStateException 如果嵌入模型未配置
     */
    private void checkEmbeddingModelAvailable() {
        if (embeddingModel == null) {
            throw new IllegalStateException(
                    "嵌入模型未配置。请检查 spring.ai.ollama 或 spring.ai.openai 相关配置，"
                            + "确保已引入对应的 Spring AI Starter 依赖。"
                            + "例如：spring.ai.ollama.embedding.options.model=nomic-embed-text");
        }
    }
}