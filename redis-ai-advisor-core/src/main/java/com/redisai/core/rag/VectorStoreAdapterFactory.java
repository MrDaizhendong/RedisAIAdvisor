package com.redisai.core.rag;

import com.redisai.core.config.RedisAiAdvisorProperties;
import io.milvus.client.MilvusServiceClient;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.NoSuchBeanDefinitionException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 向量存储适配器工厂。
 * <p>
 * 根据配置项 {@code redis-ai-advisor.rag.vector-store} 的值，动态选择并返回对应的
 * {@link VectorStoreAdapter} 实现。支持三种向量数据库：Milvus、Qdrant、Weaviate。
 * 默认使用 Milvus。
 * </p>
 *
 * <h3>设计要点</h3>
 * <ul>
 *   <li><b>懒加载</b>：不在构造函数中初始化所有适配器，仅在 {@link #getAdapter()} 首次调用时从 Spring 容器获取。</li>
 *   <li><b>故障隔离</b>：如果目标适配器 Bean 不存在（如依赖缺失），自动降级为 Milvus 适配器，不抛出异常阻塞应用启动。</li>
 *   <li><b>运行时可切换</b>：通过修改配置即可切换向量数据库，无需重启应用（需配合配置热更新机制）。</li>
 * </ul>
 *
 * <h3>使用示例</h3>
 * <pre>{@code
 * @Autowired
 * private VectorStoreAdapterFactory adapterFactory;
 *
 * VectorStoreAdapter adapter = adapterFactory.getAdapter();
 * adapter.addDocuments(documents);
 * }</pre>
 *
 * <h3>配置示例</h3>
 * <pre>{@code
 * redis-ai-advisor:
 *   rag:
 *     vector-store: qdrant   # 可选值：milvus / qdrant / weaviate
 * }</pre>
 *
 * @since 1.0.0
 */
@Slf4j
@Component
public class VectorStoreAdapterFactory {

    /** 配置值与 Bean 名称的映射 */
    private static final Map<String, String> BEAN_NAME_MAP = Map.of(
            "milvus", "milvusVectorStoreAdapter",
            "qdrant", "qdrantVectorStoreAdapter",
            "weaviate", "weaviateVectorStoreAdapter"
    );

    /** 默认适配器类型（milvus），用于降级 */
    private static final String DEFAULT_TYPE = "milvus";

    /** 当前配置的向量数据库类型 */
    private final String vectorStoreType;

    /** Spring 应用上下文，用于获取 Bean */
    private final ApplicationContext applicationContext;

    /** 业务配置属性 */
    private final RedisAiAdvisorProperties advisorProperties;

    /** Milvus 服务客户端（由 RagConfig 创建） */
    private final MilvusServiceClient milvusServiceClient;

    /** 缓存的适配器实例（懒加载），首次获取后缓存 */
    private volatile VectorStoreAdapter cachedAdapter;

    /**
     * 构造工厂实例，注入配置值和 Spring 上下文。
     *
     * @param vectorStoreType     配置的向量数据库类型（从 {@code redis-ai-advisor.rag.vector-store} 读取）
     * @param applicationContext  Spring 应用上下文
     * @param advisorProperties   业务配置属性（用于读取 Collection 名称等参数）
     * @param milvusServiceClient Milvus 服务客户端（用于创建 Milvus 适配器实例）
     */
    public VectorStoreAdapterFactory(
            @Value("${redis-ai-advisor.rag.vector-store:milvus}") String vectorStoreType,
            ApplicationContext applicationContext,
            RedisAiAdvisorProperties advisorProperties,
            MilvusServiceClient milvusServiceClient) {
        this.vectorStoreType = vectorStoreType != null ? vectorStoreType.trim().toLowerCase() : DEFAULT_TYPE;
        this.applicationContext = applicationContext;
        this.advisorProperties = advisorProperties;
        this.milvusServiceClient = milvusServiceClient;
        log.info("VectorStoreAdapterFactory 初始化完成，当前向量数据库类型: {}", this.vectorStoreType);
    }

    /**
     * 获取当前配置对应的向量存储适配器。
     * <p>
     * 首次调用时从 Spring 容器获取 Bean 并缓存，后续调用直接返回缓存实例。
     * 如果目标适配器 Bean 不存在（如对应 SDK 依赖未引入），则降级为默认的
     * Milvus 适配器，并记录警告日志。
     * </p>
     *
     * @return 可用的向量存储适配器实例
     */
    public VectorStoreAdapter getAdapter() {
        if (cachedAdapter != null) {
            return cachedAdapter;
        }

        synchronized (this) {
            if (cachedAdapter != null) {
                return cachedAdapter;
            }

            cachedAdapter = resolveAdapter(vectorStoreType);
            return cachedAdapter;
        }
    }

    /**
     * 从 Spring 容器中解析适配器 Bean。
     * <p>
     * 根据向量数据库类型查找对应的 Bean 名称，从 ApplicationContext 获取实例。
     * 如果指定类型无法识别，使用默认的 Milvus 适配器。如果 Bean 不存在（如
     * 对应 SDK 依赖未引入），捕获异常并降级到 Milvus。
     * </p>
     *
     * @param type 向量数据库类型（milvus / qdrant / weaviate）
     * @return 解析到的适配器实例
     */
    private VectorStoreAdapter resolveAdapter(String type) {
        String beanName = BEAN_NAME_MAP.getOrDefault(type, BEAN_NAME_MAP.get(DEFAULT_TYPE));

        if (!BEAN_NAME_MAP.containsKey(type)) {
            log.warn("未知的向量数据库类型 '{}'，回退到默认类型 '{}'", type, DEFAULT_TYPE);
        } else if (!type.equals(DEFAULT_TYPE)) {
            log.info("已切换到向量数据库: {}", type);
        }

        // Milvus 适配器由工厂直接创建（不再作为 Spring Bean），
        // 以便从配置中动态读取 Collection 名称等参数
        if (DEFAULT_TYPE.equals(type) || DEFAULT_TYPE.equals(beanName)) {
            return createMilvusAdapter();
        }

        try {
            return applicationContext.getBean(beanName, VectorStoreAdapter.class);
        } catch (NoSuchBeanDefinitionException e) {
            log.warn("向量数据库适配器 Bean '{}' 不存在（可能缺少对应 SDK 依赖），降级到默认的 Milvus 适配器", beanName);

            if (!DEFAULT_TYPE.equals(type)) {
                return createMilvusAdapter();
            }

            throw new IllegalStateException("无法获取向量存储适配器 Bean '" + beanName + "'，请检查依赖配置", e);
        }
    }

    /**
     * 创建 Milvus 向量存储适配器实例。
     * <p>
     * 从 {@link RedisAiAdvisorProperties} 中读取 Milvus 连接参数和 Collection 名称，
     * 创建 {@link MilvusVectorStoreAdapter} 实例。Collection 名称不再硬编码，
     * 支持通过 {@code application.yml} 或数据库配置动态指定。
     * </p>
     *
     * @return Milvus 适配器实例
     */
    private MilvusVectorStoreAdapter createMilvusAdapter() {
        String collectionName = advisorProperties.getRag().getMilvus().getCollectionName();
        log.info("创建 MilvusVectorStoreAdapter，Collection: {}", collectionName);
        return new MilvusVectorStoreAdapter(milvusServiceClient, collectionName);
    }

    /**
     * 创建指定 Collection 名称的 Milvus 适配器。
     * <p>
     * 为多模块独立 RAG 配置提供支持。每个模块可使用不同的 Collection，
     * 同步时通过此方法获取对应 Collection 名称的适配器。
     * 此方法不缓存结果，每次调用都创建新实例。
     * </p>
     *
     * @param collectionName Collection 名称
     * @return 使用指定 Collection 名称的 Milvus 适配器实例
     */
    public VectorStoreAdapter getAdapter(String collectionName) {
        log.debug("创建指定 Collection 的适配器: {}", collectionName);
        return new MilvusVectorStoreAdapter(milvusServiceClient, collectionName);
    }

    /**
     * 清除缓存的适配器实例。
     * <p>
     * 在配置热更新后调用此方法，下次 {@link #getAdapter()} 将重新从容器获取
     * 对应新配置的适配器。如果当前无缓存则静默忽略。
     * </p>
     */
    public void clearCache() {
        synchronized (this) {
            if (cachedAdapter != null) {
                log.info("清除适配器缓存，下次调用 getAdapter() 将重新获取");
                cachedAdapter = null;
            }
        }
    }
}