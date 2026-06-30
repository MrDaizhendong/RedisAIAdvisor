package com.redisai.core.ai;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 大 Key 信息 POJO。
 * <p>
 * 封装 Redis 大 Key 检测的结果，包含 Key 名、数据类型、占用内存大小、
 * TTL 和元素数量等信息，用于内存优化顾问的分析和报告展示。
 * </p>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BigKeyInfo {

    /** Key 名称 */
    private String key;

    /** 数据类型：String / Hash / List / Set / ZSet */
    private String type;

    /** 占用内存大小（字节） */
    private long sizeBytes;

    /** TTL 秒数，-1 表示永不过期 */
    private long ttl;

    /** 元素数量（仅对集合类型有效，String 类型为 1） */
    private int elements;
}