package com.redisai.core.storage.repository;

import com.redisai.core.storage.entity.LlmConfigEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * LLM 用户自定义配置 Repository，对应 {@code llm_config} 表。
 * <p>
 * 提供按 key 查询单条配置和按前缀批量查询的能力。
 * </p>
 */
@Repository
public interface LlmConfigRepository extends JpaRepository<LlmConfigEntity, Long> {

    /**
     * 按配置键查询单条配置。
     *
     * @param configKey 配置键，如 llm.provider
     * @return 配置实体（Optional）
     */
    Optional<LlmConfigEntity> findByConfigKey(String configKey);

    /**
     * 按前缀查询所有匹配的配置项。
     * <p>
     * 用于加载所有 LLM 相关配置（prefix = "llm."），
     * 或在清除配置时按前缀删除。
     * </p>
     *
     * @param prefix 配置键前缀，如 "llm."
     * @return 匹配的配置列表
     */
    List<LlmConfigEntity> findByConfigKeyStartingWith(String prefix);

    /**
     * 按配置类型查询所有匹配的配置项。
     * <p>
     * 用于加载指定模块的专属配置（如 {@code "design-advisor"}），
     * 支持 "全局 + 各模块可覆盖" 架构。
     * </p>
     *
     * @param configType 配置类型，如 "global"、"design-advisor"
     * @return 匹配的配置列表
     */
    List<LlmConfigEntity> findByConfigType(String configType);

    /**
     * 按配置类型列表批量查询。
     * <p>
     * 用于同时加载全局配置和模块专属配置，先在全局配置中查找默认值，
     * 再由模块专属配置覆盖。
     * </p>
     *
     * @param configTypes 配置类型列表，如 ["global", "design-advisor"]
     * @return 匹配的配置列表
     */
    List<LlmConfigEntity> findByConfigTypeIn(List<String> configTypes);
}