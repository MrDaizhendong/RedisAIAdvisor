-- ============================================================
-- Redis AI Advisor 数据库初始化脚本
-- 适用数据库：MySQL 8.0+
-- 说明：本脚本包含全部 5 张表的建表语句。
--       执行前请确保已创建目标数据库，或由脚本自动创建。
--       可重复执行（每条 CREATE TABLE 前有 DROP TABLE IF EXISTS）。
-- ============================================================

CREATE DATABASE IF NOT EXISTS redis_ai_advisor
    DEFAULT CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;

USE redis_ai_advisor;

-- ============================================================
-- 表 1：redis_metrics_snapshot（指标快照）
-- 设计意图：行式存储（EAV 模式），新增指标无需 DDL；
--          tags JSON 字段承载扩展维度（Cluster 分片编号、多数据库编号等）。
-- ============================================================
DROP TABLE IF EXISTS redis_metrics_snapshot;
CREATE TABLE redis_metrics_snapshot (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    instance_id     VARCHAR(100)   NOT NULL COMMENT 'Redis实例标识',
    metric_name     VARCHAR(100)   NOT NULL COMMENT '指标名称，如 memory.used, fragmentation.ratio',
    metric_value    DOUBLE         NOT NULL COMMENT '指标数值',
    tags            JSON           DEFAULT NULL COMMENT '扩展标签，如 {"db":"0", "node":"master"}',
    sampled_at      DATETIME       NOT NULL COMMENT '采样时间',
    created_at      DATETIME       DEFAULT CURRENT_TIMESTAMP COMMENT '记录创建时间',

    INDEX idx_instance_metric_time (instance_id, metric_name, sampled_at),
    INDEX idx_sampled_at (sampled_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Redis指标快照表';

-- ============================================================
-- 表 2：slowlog_records（慢查询记录）
-- ============================================================
DROP TABLE IF EXISTS slowlog_records;
CREATE TABLE slowlog_records (
    id                  BIGINT AUTO_INCREMENT PRIMARY KEY,
    instance_id         VARCHAR(100)   NOT NULL COMMENT 'Redis实例标识',
    command             VARCHAR(200)   NOT NULL COMMENT '执行命令',
    execution_time_us   BIGINT         NOT NULL COMMENT '执行耗时(微秒)',
    client_ip           VARCHAR(50)    DEFAULT NULL COMMENT '客户端IP',
    args_summary        TEXT           DEFAULT NULL COMMENT '参数摘要（截断后）',
    logged_at           DATETIME       NOT NULL COMMENT '慢查询发生时间',
    created_at          DATETIME       DEFAULT CURRENT_TIMESTAMP,

    INDEX idx_instance_time (instance_id, logged_at),
    INDEX idx_execution_time (execution_time_us)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Redis慢查询记录表';

-- ============================================================
-- 表 3：diagnosis_events（诊断事件）
-- 设计意图：event_type 使用字符串而非枚举，新增事件类型无需 DDL；
--          raw_data JSON 存储任意结构的触发数据；
--          is_handled + handled_by + handled_at 构成工单闭环。
-- ============================================================
DROP TABLE IF EXISTS diagnosis_events;
CREATE TABLE diagnosis_events (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    instance_id     VARCHAR(100)   NOT NULL COMMENT 'Redis实例标识',
    event_type      VARCHAR(50)    NOT NULL COMMENT '事件类型：fragmentation_warning/oom/replication_lag/latency_spike',
    severity        VARCHAR(20)    NOT NULL COMMENT '严重级别：info/warn/critical',
    ai_diagnosis    TEXT           COMMENT 'AI诊断结论(Markdown)',
    raw_data        JSON           COMMENT '触发诊断的原始数据快照',
    suggestion      TEXT           COMMENT 'AI给出的处理建议',
    is_handled      TINYINT(1)     DEFAULT 0 COMMENT '是否已人工标记处理',
    handled_by      VARCHAR(50)    DEFAULT NULL COMMENT '处理人',
    handled_at      DATETIME       DEFAULT NULL COMMENT '处理时间',
    created_at      DATETIME       DEFAULT CURRENT_TIMESTAMP,

    INDEX idx_instance_type_time (instance_id, event_type, created_at),
    INDEX idx_severity (severity),
    INDEX idx_is_handled (is_handled)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Redis诊断事件表';

-- ============================================================
-- 表 4：query_history（自然语言查询历史）
-- ============================================================
DROP TABLE IF EXISTS query_history;
CREATE TABLE query_history (
    id                BIGINT AUTO_INCREMENT PRIMARY KEY,
    instance_id       VARCHAR(100)   NOT NULL COMMENT 'Redis实例标识',
    natural_query     TEXT           NOT NULL COMMENT '用户输入的自然语言',
    generated_command TEXT           COMMENT 'AI生成的Redis命令',
    executed          TINYINT(1)     DEFAULT 0 COMMENT '是否已执行',
    execution_mode    VARCHAR(20)    DEFAULT NULL COMMENT '执行模式：auto/preview/disabled',
    result_summary    TEXT           COMMENT '执行结果摘要（截断）',
    user_feedback     VARCHAR(20)    DEFAULT NULL COMMENT '用户反馈：useful/inaccurate/dangerous',
    created_at        DATETIME       DEFAULT CURRENT_TIMESTAMP,

    INDEX idx_instance_time (instance_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='自然语言查询历史表';

-- ============================================================
-- 表 5：rag_knowledge_sync（RAG 知识同步状态）
-- ============================================================
DROP TABLE IF EXISTS rag_knowledge_sync;
CREATE TABLE rag_knowledge_sync (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    knowledge_source VARCHAR(100)   NOT NULL COMMENT '知识来源：redis-docs/internal-sop/community-faq',
    source_version  VARCHAR(50)     COMMENT '来源版本/日期',
    documents_count INT            DEFAULT 0 COMMENT '已同步的文档片段数',
    last_sync_at    DATETIME       COMMENT '最后同步时间',
    sync_status     VARCHAR(20)    DEFAULT 'pending' COMMENT '同步状态：pending/syncing/success/failed',
    error_message   TEXT           DEFAULT NULL COMMENT '同步错误信息',
    created_at      DATETIME       DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME       DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='RAG知识同步状态表';

-- ============================================================
-- 表 6：llm_config（LLM 用户自定义配置）
-- 设计意图：key-value 结构存储用户通过前端保存的 LLM 配置项，
--          config_key 命名与 application.yml 路径保持一致；
--          LlmProviderFactory 优先从数据库读取，无配置时回退到 application.yml 默认值。
-- ============================================================
DROP TABLE IF EXISTS llm_config;
CREATE TABLE llm_config (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    config_key      VARCHAR(100)   NOT NULL COMMENT '配置键，如 llm.provider, llm.local.ollama.model',
    config_value    TEXT           NOT NULL COMMENT '配置值',
    description     VARCHAR(255)   DEFAULT NULL COMMENT '配置项说明',
    created_at      DATETIME       DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at      DATETIME       DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    UNIQUE INDEX idx_config_key (config_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='LLM 用户自定义配置表';

-- RAG 文档索引表（用于增量同步）
DROP TABLE IF EXISTS rag_document_index;
CREATE TABLE rag_document_index (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    file_path       TEXT           NOT NULL COMMENT '文档绝对路径',
    file_hash       VARCHAR(64)    NOT NULL COMMENT '文件内容 SHA-256 哈希值',
    file_size       BIGINT         DEFAULT 0 COMMENT '文件大小（字节）',
    chunk_count     INT            DEFAULT 0 COMMENT '切分后的块数量',
    vector_ids      JSON           DEFAULT NULL COMMENT '向量库中的文档 ID 列表（JSON 数组）',
    sync_status     VARCHAR(20)    DEFAULT 'pending' COMMENT '同步状态：pending/syncing/synced/failed',
    error_message   TEXT           DEFAULT NULL COMMENT '最后一次同步失败的错误信息',
    last_sync_at    DATETIME       DEFAULT NULL COMMENT '最后一次同步时间',
    created_at      DATETIME       DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at      DATETIME       DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    UNIQUE INDEX idx_file_path (file_path(255)),
    INDEX idx_sync_status (sync_status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='RAG 文档索引表（增量同步用）';

-- 设计助手会话表
DROP TABLE IF EXISTS design_session;
CREATE TABLE design_session (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    session_id      VARCHAR(100)   NOT NULL COMMENT '会话唯一标识（UUID格式）',
    title           VARCHAR(255)   DEFAULT '新会话' COMMENT '会话标题（取第一条用户消息前30字）',
    user_id         VARCHAR(100)   DEFAULT 'default' COMMENT '用户标识（预留多用户扩展）',
    message_count   INT            DEFAULT 0 COMMENT '消息总数',
    last_active_at  DATETIME       DEFAULT CURRENT_TIMESTAMP COMMENT '最后活跃时间',
    created_at      DATETIME       DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at      DATETIME       DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    UNIQUE INDEX idx_session_id (session_id),
    INDEX idx_user_id (user_id),
    INDEX idx_last_active (last_active_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='设计助手会话表';

-- 设计助手对话消息表
DROP TABLE IF EXISTS design_message;
CREATE TABLE design_message (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    session_id      VARCHAR(100)   NOT NULL COMMENT '关联会话标识',
    role            VARCHAR(20)    NOT NULL COMMENT '角色：user/assistant/system',
    content         MEDIUMTEXT     NOT NULL COMMENT '消息内容（Markdown格式）',
    created_at      DATETIME       DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    INDEX idx_session_id (session_id),
    INDEX idx_session_time (session_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='设计助手对话消息表';

-- 为 RAG 多模块扩展预留配置类型字段
ALTER TABLE llm_config ADD COLUMN config_type VARCHAR(50) DEFAULT 'global' COMMENT '配置类型：global/design-advisor/memory-advisor/fault-diagnoser/nl-query' AFTER config_key;

-- ============================================================
-- 表 8：redis_monitor_metrics（实时监控指标表）
-- 设计意图：行式存储每个指标的最新值，专为仪表板高频查询优化；
--          联合主键 (instance_id, metric_name) 保证幂等更新；
--          ON UPDATE CURRENT_TIMESTAMP 自动记录更新时间。
-- ============================================================
DROP TABLE IF EXISTS redis_monitor_metrics;
CREATE TABLE redis_monitor_metrics (
    instance_id     VARCHAR(100) NOT NULL COMMENT 'Redis实例标识',
    metric_name     VARCHAR(100) NOT NULL COMMENT '指标名称',
    metric_value    DOUBLE       NOT NULL COMMENT '指标数值',
    tags            JSON         DEFAULT NULL COMMENT '扩展标签',
    updated_at      DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (instance_id, metric_name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Redis实时监控指标表';

-- 初始化完成