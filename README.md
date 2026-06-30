# Redis AI Advisor

> 为 Redis 提供 AI 增强能力的智能运维与开发助手 —— 支持独立 Web 应用和 Spring Boot Starter 两种交付形态。

[![License](https://img.shields.io/badge/license-MIT-blue.svg)]()
[![Java](https://img.shields.io/badge/Java-21-orange.svg)]()
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.4.3-brightgreen.svg)]()
[![Vue](https://img.shields.io/badge/Vue-3.x-4FC08D.svg)]()
[![Milvus](https://img.shields.io/badge/Milvus-2.3+-00BFFF.svg)]()

---

## 项目定位与核心价值

### 痛点

Redis 运维中，团队常面临以下挑战：

- **内存管理复杂**：碎片率升高、大 Key 膨胀、容量预估困难，缺乏直观的趋势分析和优化建议
- **故障定位低效**：慢查询堆积、延迟尖刺、复制延迟等问题发生时，需要人工翻阅 INFO/SLOWLOG 输出，门槛高、耗时长
- **自然语言查询缺失**：业务人员想查 Redis 数据，必须学习 Redis 命令语法，或依赖 DBA 中转
- **数据结构选型困惑**：面对 Hash vs String vs Sorted Set 等选择时，缺乏基于业务场景的最佳实践指导

### 解决方案

Redis AI Advisor 通过 **LLM（大语言模型）+ RAG（检索增强生成）** 技术，将 AI 能力注入 Redis 运维与开发流程：

- AI 自动分析采集的指标数据，生成中文优化建议和诊断报告
- RAG 从向量知识库中检索 Redis 官方文档、最佳实践、命令参考，提升 AI 回答的准确性
- 多 LLM Provider 支持，可灵活选择云端 API（OpenAI/DeepSeek/百炼）或本地部署模型（Ollama/llama.cpp）

### 核心原则

| 原则 | 说明 |
|------|------|
| **AI 只做顾问，不做决策** | 所有 AI 功能为"只读顾问 + 人控执行"，不自动修改 Redis 配置、不自动执行写命令 |
| **增强而非替代** | 原有 Redis 命令行、API、运维流程全部保留，AI 作为可选智能增强层 |
| **安全可审核** | 所有 AI 输出附带原始数据，人工可随时验证；密钥通过环境变量注入，不硬编码 |
| **高度可配置** | 通过 `application.yml` 暴露全部可调参数，阈值、频率、模式均可按需调整 |

---

## 核心功能概述

### 1. 内存优化顾问

实时采集 Redis INFO MEMORY、MEMORY STATS 等指标，提供：

- 内存使用率趋势图（含 80%/95% 告警线）
- 碎片率监控与仪表盘展示
- 大 Key 自动检测（默认阈值 10MB）
- 各数据类型内存占比分析
- AI 驱动的优化报告（结合 RAG 知识库，生成碎片整理、淘汰策略、数据结构优化建议）

### 2. 自然语言查询

将自然语言转换为 Redis 命令并安全执行：

- 输入 "查看所有以 user: 开头的 key 的 TTL"，自动翻译为 `SCAN + TTL`
- 三种执行模式：`auto`（只读自动执行）、`preview`（预览确认后执行）、`disabled`（仅翻译不执行）
- 只读命令白名单校验，写命令必须用户二次确认
- 危险命令（FLUSHDB、KEYS * 等）红色警告
- 完整查询历史记录与审计

### 3. 故障解释器

覆盖 8 种异常检测，提供中文根因分析：

- `instance_unreachable` — 实例不可达
- `slowlog_spike` — 慢查询突增
- `slow_latency` — 延迟尖刺
- `replication_lag` — 主从复制延迟
- `persistence_failure` — 持久化失败
- `high_memory` — 内存使用率过高
- `memory_usage_warn` — 内存使用率告警
- `fragmentation_warning` — 碎片率告警

附加检测：**热 Key 检测**（SCAN + OBJECT IDLETIME）、**危险命令检测**（17 条黑名单）。诊断结果通过 LLM + RAG 生成中文解释和解决方案，事件支持标记已处理、按严重级别筛选。

### 4. 数据结构设计助手

对话式业务场景分析，推荐最优 Redis 数据结构：

- 描述业务场景（如 "设计一个文章点赞系统，需要支持点赞、取消点赞、查询是否点赞、点赞数排行"），AI 推荐 Hash + Sorted Set 组合方案
- 多方案对比（如 String vs Hash 的内存占用、读写性能对比）
- 附带 Java 代码示例（语言可配置）
- 多轮对话，会话持久化存储，支持历史会话查询和删除

### RAG 知识库体系

支持全局知识库 + 四个模块独立知识库，实现"1+4" RAG 检索模式：

| 知识库 | Collection 名称 | 用途 |
|--------|----------------|------|
| 全局知识库 | `redis_knowledge` | 通用 Redis 命令参考、最佳实践 |
| 内存优化 | `redis_memory_knowledge` | 内存管理、淘汰策略、碎片整理 |
| 故障诊断 | `redis_fault_knowledge` | 常见故障处理、参数调优 |
| 设计助手 | `redis_design_knowledge` | 数据结构选型、业务场景模式 |
| 自然语言查询 | `redis_nl_query_knowledge` | 命令语法、查询模式 |

增量同步引擎：SHA-256 指纹检测文档变更，仅同步修改过的文件，支持 Markdown/PDF/Word 等格式。

### 多 LLM 支持

| 提供者 | 类型 | 说明 |
|--------|------|------|
| OpenAI | 云端 | GPT-4o 等模型，需 API Key |
| DeepSeek | 云端 | deepseek-chat 等模型，需 API Key |
| 阿里云百炼 | 云端 | 通义千问系列，需 API Key |
| Ollama | 本地 | 本地部署，无需联网，推荐 qwen2.5:14b |
| llama.cpp | 本地 | 本地部署，兼容 OpenAI API 格式 |

### 两种交付形态

| 形态 | 说明 | 适用场景 |
|------|------|---------|
| **Server（独立部署）** | 独立 Web 应用，内嵌前端，开箱即用 | 独立运维平台、演示环境 |
| **Starter（嵌入依赖）** | Maven 坐标引入，自动注入 Bean，可选 REST API | 嵌入已有 Spring Boot 项目 |

---

## 架构图

### 模块依赖关系

```
┌─────────────────────────────────────────────────────────────┐
│                     redis-ai-advisor                        │
│                     (Maven 父 POM)                          │
├─────────────────────────────────────────────────────────────┤
│                                                             │
│  ┌──────────────────────┐      ┌──────────────────────┐    │
│  │ redis-ai-advisor-    │      │ redis-ai-advisor-    │    │
│  │      server          │      │      starter         │    │
│  │  (独立 Web 应用)      │      │  (Spring Boot Starter)│   │
│  │                      │      │                      │    │
│  │  Controller 层       │      │  Endpoint 层         │    │
│  │  Swagger UI          │      │  AutoConfiguration   │    │
│  │  application.yml     │      │  WebEndpointsAutoConf│    │
│  └──────────┬───────────┘      └──────────┬───────────┘    │
│             │                             │                 │
│             ▼                             ▼                 │
│  ┌──────────────────────────────────────────────────┐      │
│  │            redis-ai-advisor-core                 │      │
│  │            (核心业务逻辑，无 Web 依赖)              │      │
│  │                                                  │      │
│  │  ┌──────────┐ ┌──────────┐ ┌──────────────────┐ │      │
│  │  │  AI 服务  │ │ 采集调度  │ │   安全命令执行    │ │      │
│  │  │          │ │          │ │                  │ │      │
│  │  │ Memory   │ │ Metrics  │ │ ReadOnly         │ │      │
│  │  │ NlQuery  │ │ Slowlog  │ │ Whitelist        │ │      │
│  │  │ Fault    │ │ Health   │ │ SafeCommand      │ │      │
│  │  │ Design   │ │ Check    │ │ Executor         │ │      │
│  │  └──────────┘ └──────────┘ └──────────────────┘ │      │
│  │                                                  │      │
│  │  ┌──────────┐ ┌──────────┐ ┌──────────────────┐ │      │
│  │  │ LLM 层   │ │  RAG 层   │ │   数据持久层      │ │      │
│  │  │          │ │          │ │                  │ │      │
│  │  │ Provider │ │ RagService│ │ JPA Entity       │ │      │
│  │  │ Factory  │ │ SyncEngine│ │ Repository       │ │      │
│  │  │ 5 Impls  │ │ VectorDB │ │ StorageService   │ │      │
│  │  └──────────┘ └──────────┘ └──────────────────┘ │      │
│  │                                                  │      │
│  │  ┌──────────────────────────────────────────┐   │      │
│  │  │  Config (RedisAiAdvisorProperties)       │   │      │
│  │  └──────────────────────────────────────────┘   │      │
│  └──────────────────────────────────────────────────┘      │
│                                                             │
│  ┌──────────────────────────────────────────────────┐      │
│  │          redis-ai-advisor-frontend               │      │
│  │          (Vue 3 + Vite + Naive UI)               │      │
│  │                                                  │      │
│  │  Dashboard │ Memory │ NlQuery │ Fault │ Design   │      │
│  │  Settings  │ ECharts │ Pinia  │ Router │ Axios  │      │
│  └──────────────────────────────────────────────────┘      │
│                                                             │
└─────────────────────────────────────────────────────────────┘
```

### AI 调用链路

```
前端 (Vue 3)                   后端 (Spring Boot)              外部服务
─────────────                 ────────────────────            ──────────
     │                              │                            │
     │  HTTP POST /api/redis-ai/    │                            │
     │  memory/report               │                            │
     │ ─────────────────────────►   │                            │
     │                              │                            │
     │                    ┌─────────▼──────────┐                │
     │                    │ MemoryAdvisorService│               │
     │                    └─────────┬──────────┘                │
     │                              │                            │
     │              ┌───────────────┼───────────────┐           │
     │              │               │               │           │
     │              ▼               ▼               ▼           │
     │     ┌────────────┐  ┌────────────┐  ┌────────────┐      │
     │     │ Metrics    │  │ RAG 检索   │  │ LLM 调用   │      │
     │     │ Collector  │  │ RagService │  │ Provider   │      │
     │     └─────┬──────┘  └─────┬──────┘  └─────┬──────┘      │
     │           │               │               │              │
     │           ▼               ▼               ▼              │
     │     ┌──────────┐  ┌────────────┐  ┌──────────────┐      │
     │     │  Redis   │  │  Milvus    │  │ OpenAI/      │      │
     │     │  INFO    │  │  向量检索   │  │ DeepSeek/    │      │
     │     │  MEMORY  │  │  topK=5    │  │ Ollama/...   │      │
     │     └──────────┘  └────────────┘  └──────────────┘      │
     │                              │                            │
     │  ◄───────────────────────────┘                            │
     │  JSON Response (AI 报告 + 原始数据)                       │
     │                              │                            │
```

---

## 技术栈

### 后端

| 技术 | 版本/说明 |
|------|----------|
| Java | 21 |
| Spring Boot | 3.4.3 |
| Spring AI | 1.0.0-M6 |
| Spring Data JPA | 数据持久化 |
| SpringDoc OpenAPI | 2.5.0 (Swagger 文档) |
| MySQL | 8.0+ (默认数据库) |
| H2 | 内嵌数据库 (开发/轻量场景) |
| Milvus | 2.3+ (向量存储) |
| Lombok | 减少样板代码 |
| Maven | 3.9+ (多模块构建) |

### 前端

| 技术 | 说明 |
|------|------|
| Vue 3 | Composition API + `<script setup>` |
| Vite | 构建工具 |
| Naive UI | 组件库 (冷色系，靛蓝主色 #4F46E5) |
| ECharts | 图表库 (明暗主题自适应) |
| Pinia | 状态管理 |
| Vue Router | 路由 |
| Axios | HTTP 请求 |
| TypeScript | 类型安全 |

### AI 接入

| 类型 | 支持平台 |
|------|---------|
| 云端 API | OpenAI (GPT-4o)、DeepSeek、阿里云百炼 (通义千问) |
| 本地部署 | Ollama、llama.cpp |
| 向量存储 | Milvus Standalone |

---

## 项目结构

```
redis-ai-advisor/
├── pom.xml                                   # 父 POM（聚合模块，统一依赖管理）
├── SPEC.md                                   # 项目规格与 AI 构建指南
├── codingrules.md                            # 完整技术方案（架构、配置、数据库、前端设计）
├── PLAN.md                                   # 功能拆分与实现顺序
├── PROGRESS.md                               # 开发进度记录
├── README.md                                 # 项目说明
├── README02.md                               # 本文件（详细 README）
├── project-completeness-report.md            # 项目完成度排查报告
├── .env.example                              # 环境变量配置模板
├── docker-compose.yml                        # 全栈 Docker 编排
├── Dockerfile                                # 多阶段构建
│
├── redis-ai-advisor-core/                    # 核心业务逻辑模块（无 Web 依赖）
│   ├── pom.xml
│   └── src/main/
│       ├── java/com/redisai/core/
│       │   ├── ai/                           # AI 服务层
│       │   │   ├── MemoryAdvisorService.java # 内存优化顾问
│       │   │   ├── NlQueryService.java       # 自然语言查询服务
│       │   │   ├── FaultDiagnoserService.java# 故障解释器
│       │   │   ├── DesignAdvisorService.java # 数据结构设计助手
│       │   │   ├── RagService.java           # RAG 检索增强服务
│       │   │   ├── PromptTemplates.java      # 各功能 Prompt 模板
│       │   │   ├── BigKeyInfo.java           # 大 Key 信息 POJO
│       │   │   └── llm/                      # LLM 调用封装
│       │   │       ├── LlmProvider.java      # LLM 提供者接口
│       │   │       ├── LlmProviderFactory.java# 工厂类（动态切换）
│       │   │       ├── LlmOptions.java       # 调用参数封装
│       │   │       ├── Message.java          # 聊天消息 Record
│       │   │       ├── OpenAiProvider.java
│       │   │       ├── DeepSeekProvider.java
│       │   │       ├── AliYunBailianProvider.java
│       │   │       ├── OllamaProvider.java
│       │   │       └── LlamaCppProvider.java
│       │   ├── collector/                   # 指标采集与调度
│       │   │   ├── MetricsCollector.java     # 内存指标采集
│       │   │   ├── SlowlogCollector.java     # 慢查询采集
│       │   │   └── HealthCheckCollector.java # 健康检查采集
│       │   ├── command/                     # 安全命令执行
│       │   │   ├── SafeCommandExecutor.java  # 白名单校验 + 执行代理
│       │   │   ├── ReadOnlyWhitelist.java    # 只读命令白名单
│       │   │   └── CommandResult.java        # 命令执行结果
│       │   ├── rag/                         # RAG 同步引擎
│       │   │   ├── RagSyncService.java       # 增量同步服务
│       │   │   ├── SyncResult.java           # 同步结果
│       │   │   └── EmbeddingService.java     # 文档向量化
│       │   ├── storage/                     # 数据持久层
│       │   │   ├── entity/                  # JPA 实体
│       │   │   │   ├── MetricsSnapshot.java
│       │   │   │   ├── SlowlogRecord.java
│       │   │   │   ├── DiagnosisEvent.java
│       │   │   │   ├── QueryHistory.java
│       │   │   │   ├── RagKnowledgeSync.java
│       │   │   │   ├── LlmConfigEntity.java
│       │   │   │   ├── MonitorMetricEntity.java
│       │   │   │   └── DesignSessionEntity.java
│       │   │   ├── repository/              # Spring Data JPA Repository
│       │   │   └── service/
│       │   │       └── StorageService.java   # 存储服务封装
│       │   └── config/                      # 配置属性类
│       │       ├── RedisAiAdvisorProperties.java  # 全部配置项定义
│       │       └── RagConfig.java            # Milvus 连接配置
│       └── resources/
│           ├── application-template.yml      # 完整配置模板
│           └── init.sql                      # 数据库初始化 DDL
│
├── redis-ai-advisor-server/                 # 独立部署 Web 应用
│   ├── pom.xml
│   └── src/main/
│       ├── java/com/redisai/server/
│       │   ├── RedisAiAdvisorServerApplication.java  # 启动类
│       │   ├── controller/                  # REST API 控制器
│       │   │   ├── DashboardController.java
│       │   │   ├── MemoryAdvisorController.java
│       │   │   ├── NlQueryController.java
│       │   │   ├── FaultDiagnoserController.java
│       │   │   ├── DesignAdvisorController.java
│       │   │   ├── LlmConfigController.java
│       │   │   ├── RagController.java
│       │   │   ├── Result.java              # 统一响应包装
│       │   │   └── dto/                     # 传输对象
│       │   └── config/                      # 服务端特定配置
│       │       ├── OpenApiConfig.java       # Swagger 配置
│       │       └── WebMvcConfig.java        # 静态资源映射
│       └── resources/
│           ├── application.yml              # 默认配置
│           └── application-dev.yml          # 开发环境配置
│
├── redis-ai-advisor-starter/                # Spring Boot Starter
│   ├── pom.xml
│   └── src/main/
│       ├── java/com/redisai/starter/
│       │   ├── RedisAiAdvisorAutoConfiguration.java  # 自动配置
│       │   ├── WebEndpointsAutoConfiguration.java    # Web 端点自动配置
│       │   ├── common/
│       │   │   └── Result.java              # 统一响应包装
│       │   └── endpoint/                    # 内嵌 REST API 端点
│       │       ├── StarterDashboardController.java
│       │       ├── StarterMemoryAdvisorController.java
│       │       ├── StarterNlQueryController.java
│       │       ├── StarterFaultDiagnoserController.java
│       │       ├── StarterDesignAdvisorController.java
│       │       ├── StarterLlmConfigController.java
│       │       ├── StarterRagController.java
│       │       └── dto/                     # DTO 类
│       └── resources/
│           └── META-INF/
│               └── spring/
│                   └── org.springframework.boot.autoconfigure.AutoConfiguration.imports
│
└── redis-ai-advisor-frontend/               # Vue 3 前端
    ├── package.json
    ├── vite.config.js
    ├── tsconfig.json
    └── src/
        ├── App.vue                          # 根组件
        ├── main.ts                          # 入口
        ├── api/                             # API 请求封装
        │   ├── index.ts                     # Axios 实例
        │   ├── dashboard.ts
        │   ├── memory.ts
        │   ├── query.ts
        │   ├── fault.ts
        │   ├── design.ts
        │   ├── llm.ts
        │   └── rag.ts
        ├── router/
        │   └── index.ts                     # 路由配置（6 条路由）
        ├── stores/                          # Pinia 状态管理
        ├── composables/                     # 组合式函数
        ├── components/                      # 通用组件
        │   └── layout/
        │       └── AppLayout.vue            # 全局布局
        ├── views/                           # 页面视图
        │   ├── DashboardView.vue            # 仪表板总览
        │   ├── MemoryAdvisorView.vue        # 内存优化顾问
        │   ├── NlQueryView.vue              # 自然语言查询
        │   ├── FaultDiagnoserView.vue       # 故障解释器
        │   ├── DesignAdvisorView.vue        # 数据结构设计助手
        │   └── SettingsView.vue             # 设置页面
        └── styles/                          # 全局样式和主题
```

---

## 快速开始

### 前置要求

| 软件 | 最低版本 | 说明 |
|------|---------|------|
| JDK | 21 | 必须 |
| Maven | 3.9+ | 必须 |
| Node.js | 18+ | 前端开发需要 |
| MySQL | 8.0+ | 默认数据库 |
| Redis | 7.x | 目标监控实例 |
| Milvus | 2.6+ | 向量数据库（RAG 功能需要） |
| Ollama | 最新 | 本地 LLM（可选） |

### 步骤 1：克隆仓库

```bash
git clone <your-repo-url>
cd redis-ai-advisor
```

### 步骤 2：启动基础设施

**MySQL**（需要创建数据库）：

```sql
CREATE DATABASE redis_ai_advisor CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
```

或者使用 H2 内嵌数据库（开发环境），在 `application.yml` 中配置 `storage.database-type: h2`。

**Redis**（确保可连接）：

```bash
redis-server
```

**Milvus**（Docker 快速启动）：

```bash
docker run -d --name milvus-standalone \
  -p 19530:19530 \
  -p 9091:9091 \
  milvusdb/milvus:v2.6.9-20251009-3609f343-amd64 standalone
```

### 步骤 3：配置 LLM

**方式一：设置页面配置**（推荐）

启动后访问 `http://localhost:5173/settings`，在 LLM 配置区域选择提供者并填写 API Key，点击保存。

**方式二：环境变量**

```bash
# 使用 OpenAI
export OPENAI_API_KEY="sk-..."

# 使用 DeepSeek
export DEEPSEEK_API_KEY="sk-..."

# 使用阿里云百炼
export BAILIAN_API_KEY="sk-..."

# 使用 Ollama（本地），无需 API Key
ollama pull qwen2.5:14b
```

### 步骤 4：启动后端

```bash
cd redis-ai-advisor-server
mvn spring-boot:run
```

后端运行在 `http://localhost:8080`，Swagger UI 在 `http://localhost:8080/swagger-ui.html`。

### 步骤 5：启动前端

```bash
cd redis-ai-advisor-frontend
npm install
npm run dev
```

前端开发服务器运行在 `http://localhost:5173`（自动代理 API 到后端 8080 端口）。

### 步骤 6：访问应用

打开浏览器访问 `http://localhost:5173`：

1. 首先进入 **设置页面**，配置 LLM 连接并测试
2. 然后进入 **RAG 设置**，配置知识库文档路径并同步
3. 回到 **仪表板** 查看实时指标
4. 体验四大 AI 功能

---

## 详细功能说明

### 仪表板总览

**功能描述**：聚合展示 Redis 实例健康状态，包括实例数、总内存、总 Key 数、健康评分、未处理事件数、最近诊断事件列表。

**API 端点**：

| 方法 | 路径 | 说明 |
|------|------|------|
| GET | `/api/redis-ai/dashboard/overview` | 聚合 24h 指标摘要 |
| GET | `/api/redis-ai/dashboard/realtime` | 实时指标（来自 redis_monitor_metrics 表） |

**前端说明**：4 个统计卡片（vue-countup-v3 动画）、仪表盘（健康评分）、环形图（内存占用分布）、最近事件表格。

---

### 内存优化顾问

**功能描述**：实时采集内存指标，提供趋势分析、大 Key 检测、碎片率监控和 AI 优化报告。

**API 端点**：

| 方法 | 路径 | 参数 | 说明 |
|------|------|------|------|
| GET | `/api/redis-ai/memory/snapshot` | `instanceId` (默认 "default") | 当前内存快照 |
| GET | `/api/redis-ai/memory/trend` | `instanceId`, `hours` (默认 24), `endTime` | 历史趋势（含 used_memory / total_system_memory / mem_fragmentation_ratio 三指标） |
| GET | `/api/redis-ai/memory/big-keys` | `instanceId`, `thresholdBytes` (默认 10MB) | 大 Key 检测 |
| POST | `/api/redis-ai/memory/report` | `instanceId` | AI 优化报告生成 |

**前端说明**：面积图 + 折线图（内存趋势）、南丁格尔玫瑰图（大 Key 分布）、柱状图（Top 10 大 Key）、大 Key 数据表格、AI 报告 Markdown 渲染。

---

### 自然语言查询

**功能描述**：将自然语言转换为 Redis 命令并安全执行，支持翻译预览、确认执行、历史查询。

**API 端点**：

| 方法 | 路径 | 参数 | 说明 |
|------|------|------|------|
| POST | `/api/redis-ai/query/translate` | `instanceId`, `query` (自然语言) | 翻译（仅预览，不执行） |
| POST | `/api/redis-ai/query/execute` | `instanceId`, `command` | 确认执行写命令 |
| POST | `/api/redis-ai/query/query` | `instanceId`, `query` | 完整流程（翻译 + 执行） |
| GET | `/api/redis-ai/query/history` | `instanceId` | 查询历史 |

**前端说明**：翻译/查询两条独立预览卡片，写命令二次确认弹窗，危险命令红色警告，历史记录折叠面板，三种结果展示模式（表格/JSON 树/纯文本）。

---

### 故障解释器

**功能描述**：覆盖 8 种异常检测，结合 RAG 知识库和 LLM 生成中文根因分析与解决方案。

**API 端点**：

| 方法 | 路径 | 参数 | 说明 |
|------|------|------|------|
| POST | `/api/redis-ai/fault/diagnose` | `instanceId` | 触发诊断（8 种异常检测） |
| GET | `/api/redis-ai/fault/events` | `instanceId`, `severity`, `isHandled` | 诊断事件列表 |
| PUT | `/api/redis-ai/fault/events/{eventId}/handle` | `handler` | 标记已处理 |
| GET | `/api/redis-ai/fault/unhandled-count` | `instanceId` | 未处理事件数 |

**前端说明**：20 张诊断卡片（vuedraggable 拖拽排序），13 种展示形式（状态灯、仪表盘、趋势图、散点图、事件时间线、事件列表），30 秒轮询实时数据。

---

### 数据结构设计助手

**功能描述**：对话式业务场景分析，推荐最优 Redis 数据结构，支持多方案对比和代码示例。

**API 端点**：

| 方法 | 路径 | 参数 | 说明 |
|------|------|------|------|
| POST | `/api/redis-ai/design/advise` | `sessionId`, `userInput` | 设计建议（多轮对话） |
| GET | `/api/redis-ai/design/sessions` | `userId` (默认 "default") | 历史会话列表 |
| GET | `/api/redis-ai/design/sessions/{sessionId}/messages` | — | 会话消息 |
| DELETE | `/api/redis-ai/design/sessions/{sessionId}` | — | 删除会话 |
| DELETE | `/api/redis-ai/design/conversation/{sessionId}` | — | 结束会话（兼容旧接口） |
| GET | `/api/redis-ai/design/history/{sessionId}` | — | 会话历史（兼容旧接口） |

**前端说明**：完整对话界面（消息气泡 + marked 渲染 + highlight.js 语法高亮 + 代码块复制按钮），历史会话侧边栏（后端 API 持久化），空状态引导（4 个示例问题）。

---

### RAG 知识库管理

**功能描述**：管理向量知识库的同步、加载、卸载和配置，支持全局和模块级别独立配置。

**API 端点**：

| 方法 | 路径 | 参数 | 说明 |
|------|------|------|------|
| GET | `/api/redis-ai/rag/status` | `configType` (默认 "global") | 同步状态查询 |
| POST | `/api/redis-ai/rag/sync` | `configType`, `docsPath`, `collectionName` | 触发增量同步 |
| POST | `/api/redis-ai/rag/collection/load` | `configType`, `collectionName` | 加载 Collection 到内存 |
| POST | `/api/redis-ai/rag/collection/unload` | `configType`, `collectionName` | 从内存卸载 Collection |
| GET | `/api/redis-ai/rag/config` | `configType` | 获取 RAG 配置 |
| POST | `/api/redis-ai/rag/config` | `configType` + RequestBody | 保存 RAG 配置 |
| POST | `/api/redis-ai/rag/test-connection` | — | 测试向量数据库连接 |

**配置说明**：

- `configType` 可选值：`global`、`memory`、`fault`、`design`、`nl_query`
- 同步前请确保本地文档目录存在，且包含 Markdown/PDF/Word 等格式的知识文档
- 同步完成后需手动加载 Collection 到内存（`POST /collection/load`），否则检索不可用
- 同步引擎使用 SHA-256 指纹检测文档变更，仅同步修改过的文件

**前端说明**：5 个模块独立配置标签页，每个模块可独立配置：启用开关、本地文档路径、Collection 名称、Top-K 值、相似度阈值、同步/加载/卸载按钮。

---

### LLM 配置

**功能描述**：查询和管理 LLM 连接配置，支持连接测试。

**API 端点**：

| 方法 | 路径 | 说明 |
|------|------|------|
| GET | `/api/redis-ai/llm/config` | 获取当前 LLM 配置（API Key 屏蔽为 `***` + 后 4 位） |
| POST | `/api/redis-ai/llm/config` | 保存 LLM 配置到数据库 |
| POST | `/api/redis-ai/llm/test-connection` | 测试 LLM 连接 |

**前端说明**：云端/本地提供者切换，API Key 输入框，Base URL 和模型选择，Temperature / Max Tokens 参数滑块，连接测试按钮（含加载状态和结果提示）。

---

## 配置参考

### 必填配置项

以下配置项需要在 `application.yml` 中根据实际环境修改：

| 配置项 | 说明 | 示例值 |
|--------|------|--------|
| `spring.datasource.url` | 数据库连接地址 | `jdbc:mysql://localhost:3306/redis_ai_advisor` |
| `spring.datasource.username` | 数据库用户名 | `root` |
| `spring.datasource.password` | 数据库密码 | `${MYSQL_PASSWORD}` |
| `spring.data.redis.host` | Redis 实例地址 | `localhost` |
| `spring.data.redis.port` | Redis 端口 | `6379` |
| `redis-ai-advisor.llm.cloud.openai.api-key` | LLM API Key（使用 OpenAI 时） | `${OPENAI_API_KEY}` |
| `redis-ai-advisor.rag.milvus.host` | Milvus 地址 | `localhost` |
| `redis-ai-advisor.rag.milvus.port` | Milvus 端口 | `19530` |

### 完整配置项

所有配置以前缀 `redis-ai-advisor` 暴露，支持 `application.yml` 和 `application.properties` 两种格式。以下为完整配置清单（含默认值）：

```yaml
redis-ai-advisor:

  # ==================== 全局开关 ====================
  enabled: true                         # 全局开关，关闭后所有 AI 功能停止
  web-base-path: /redis-advisor         # Web 访问基础路径

  # ==================== LLM 配置 ====================
  llm:
    provider: cloud                     # cloud / local
    response-cache-enabled: true        # 是否启用 LLM 响应缓存
    response-cache-ttl-hours: 24        # 响应缓存有效期（小时）

    cloud:
      model-provider: openai            # openai / deepseek / bailian
      openai:
        api-key: ${OPENAI_API_KEY:}     # 通过环境变量注入
        base-url: https://api.openai.com/v1
        model: gpt-4o
        timeout-seconds: 60
        max-tokens: 4096
        temperature: 0.3
      deepseek:
        api-key: ${DEEPSEEK_API_KEY:}
        base-url: https://api.deepseek.com/v1
        model: deepseek-chat
        timeout-seconds: 60
        max-tokens: 4096
        temperature: 0.3
      bailian:
        api-key: ${BAILIAN_API_KEY:}
        base-url: https://dashscope.aliyuncs.com/compatible-mode/v1
        model: qwen-plus
        timeout-seconds: 60
        max-tokens: 4096
        temperature: 0.3

    local:
      model-provider: ollama            # ollama / llamacpp
      ollama:
        base-url: http://localhost:11434
        model: qwen2.5:14b
        timeout-seconds: 120
        temperature: 0.3
      llamacpp:
        base-url: http://localhost:8081/v1
        model: local-model
        timeout-seconds: 120
        temperature: 0.3

  # ==================== RAG 配置 ====================
  rag:
    enabled: true                       # 是否启用 RAG 检索增强
    vector-store: milvus                # 向量存储类型
    milvus:
      host: localhost
      port: 19530
      collection-name: redis_knowledge  # 默认集合名称
      top-k: 5                          # 检索返回的文档片段数
      similarity-threshold: 0.7         # 相似度阈值，低于此值的结果丢弃

  # ==================== 数据存储配置 ====================
  storage:
    database-type: mysql                # mysql / h2 / postgresql
    data-path: ./.redis-ai-advisor-data # H2 模式下的数据文件目录

  # ==================== 内存优化顾问 ====================
  memory-advisor:
    enabled: true
    collection-interval-minutes: 5      # 指标采集间隔（分钟）
    retention-days: 30                  # 指标数据保留天数
    big-key-threshold-bytes: 10485760   # 大 Key 阈值（字节），默认 10MB
    fragmentation-alert-enabled: true   # 是否启用碎片率告警
    fragmentation-threshold: 1.5        # 碎片率告警阈值
    memory-usage-warn-percent: 80       # 内存使用率告警百分比
    memory-usage-critical-percent: 95   # 内存使用率严重告警百分比
    memory-doctor-enabled: false        # 是否启用 MEMORY DOCTOR
    report-frequency: weekly            # 优化报告生成频率：daily / weekly / monthly

  # ==================== 自然语言查询 ====================
  nl-query:
    enabled: true
    execution-mode: preview             # auto / preview / disabled
    read-only-commands:                 # 只读命令白名单
      - GET, MGET, HGET, HGETALL, HMGET, LRANGE, LINDEX, LLEN
      - SMEMBERS, SCARD, SISMEMBER, ZRANGE, ZRANGEBYSCORE
      - ZCARD, ZSCORE, ZRANK, STRLEN, TTL, PTTL, TYPE, EXISTS
      - SCAN, HSCAN, SSCAN, ZSCAN, KEYS
    max-result-size: 1000               # 最大返回结果数
    query-timeout-ms: 5000              # 查询超时时间（毫秒）
    history-max-entries: 200            # 查询历史最大保留条数
    allow-production: true              # 是否允许在生产环境执行查询

  # ==================== 故障解释器 ====================
  fault-diagnoser:
    enabled: true
    health-check-interval-minutes: 1    # 健康检查间隔（分钟）
    redis-log-path: /var/log/redis/redis-server.log
    slowlog-analysis-enabled: true      # 是否启用慢查询分析
    slowlog-threshold-us: 10000         # 慢查询阈值（微秒）
    latency-spike-threshold-ms: 100     # 延迟尖刺告警阈值（毫秒）
    replication-monitor-enabled: true   # 是否启用主从复制监控
    replication-lag-warn-seconds: 10    # 主从复制延迟告警阈值（秒）
    persistence-alert-enabled: true     # 是否启用持久化状态告警
    diagnosis-history-max-entries: 500  # 诊断事件历史最大保留条数
    desktop-notification-enabled: false # 是否启用桌面通知

  # ==================== 数据结构设计助手 ====================
  design-advisor:
    enabled: true
    conversation-max-turns: 20          # 对话最大轮次
    include-code-snippets: true         # 是否在建议中包含代码示例
    code-language: java                 # 代码示例语言
    multi-proposal-mode: true           # 是否启用多方案对比模式

  # ==================== 安全与权限 ====================
  security:
    ui-auth-enabled: false              # 是否启用 Web UI 认证
    ui-username: admin                  # Web UI 登录用户名
    ui-password: ${REDIS_AI_ADVISOR_UI_PASSWORD:}  # Web UI 登录密码（环境变量注入）
    allow-remote-access: false          # 是否允许远程访问
    audit-log-enabled: true             # 是否启用操作审计日志
```

> **安全提示**：所有 API Key 通过 `${ENV_VAR:}` 格式引用环境变量，**切勿硬编码**在配置文件中。生产环境请通过环境变量、Kubernetes Secrets 或外部配置中心注入密钥。

---

## 两种交付形态

### Server（独立部署 Web 应用）

**适用场景**：独立部署的运维平台、演示环境。

**构建**：

```bash
# 构建单体 JAR（内嵌前端）
mvn clean package -Pembedded-frontend -DskipTests
```

**运行**：

```bash
java -jar redis-ai-advisor-server/target/redis-ai-advisor-server-1.0.0-SNAPSHOT.jar
```

**访问**：

- 内嵌前端：`http://localhost:8080/redis-advisor`
- Swagger UI：`http://localhost:8080/swagger-ui.html`

---

### Starter（嵌入依赖）

**适用场景**：将 AI 能力嵌入已有 Spring Boot 项目，无需独立部署。

**1. 添加 Maven 依赖**：

```xml
<dependency>
    <groupId>com.redisai</groupId>
    <artifactId>redis-ai-advisor-starter</artifactId>
    <version>1.0.0-SNAPSHOT</version>
</dependency>
```

**2. 最小配置（`application.yml`）**：

```yaml
redis-ai-advisor:
  llm:
    provider: cloud
    cloud:
      model-provider: openai
      openai:
        api-key: ${OPENAI_API_KEY}
  storage:
    database-type: h2   # 开发环境推荐 H2，无需外部数据库
```

**3. 自动注入的 Bean**：

| Bean | 说明 |
|------|------|
| `MemoryAdvisorService` | 内存优化顾问 |
| `NlQueryService` | 自然语言查询服务 |
| `FaultDiagnoserService` | 故障解释器 |
| `DesignAdvisorService` | 数据结构设计助手 |
| `RagService` | RAG 检索增强服务 |
| `RagSyncService` | 知识库同步引擎 |
| `LlmProviderFactory` | LLM 提供者工厂 |
| `MetricsCollector` | 内存指标采集器 |
| `SlowlogCollector` | 慢查询采集器 |
| `HealthCheckCollector` | 健康检查采集器 |
| `SafeCommandExecutor` | 安全命令执行器 |
| `StorageService` | 数据存储服务 |

**4. REST API**：在项目中添加 `spring-boot-starter-web` 依赖后，Starter 自动暴露所有 REST API 端点（路径前缀 `/api/redis-ai/`），与 Server 模块完全一致。

---

## API 文档

启动后端后，访问 Swagger UI 查看和测试所有 API：

```
http://localhost:8080/swagger-ui.html
```

### API 分组概览

| 分组 | 路径前缀 | 端点数量 | 说明 |
|------|---------|---------|------|
| `dashboard` | `/api/redis-ai/dashboard` | 2 | 仪表板总览 |
| `memory-advisor` | `/api/redis-ai/memory` | 4 | 内存优化顾问 |
| `nl-query` | `/api/redis-ai/query` | 4 | 自然语言查询 |
| `fault-diagnoser` | `/api/redis-ai/fault` | 4 | 故障解释器 |
| `design-advisor` | `/api/redis-ai/design` | 6 | 数据结构设计助手 |
| `llm-config` | `/api/redis-ai/llm` | 3 | LLM 配置管理 |
| `rag` | `/api/redis-ai/rag` | 7 | RAG 知识库管理 |

所有 API 返回统一格式 `Result<T>`：

```json
{
  "code": 200,
  "message": "success",
  "data": { ... },
  "timestamp": "2026-06-29T14:15:00"
}
```

---

## 常见问题 / 故障排查

### RAG 知识库

**Q：Collection 加载失败，提示"index not found"？**

A：首次同步后需要创建索引。同步引擎会自动创建 AUTOINDEX 索引（COSINE 度量），如果自动创建失败，可手动创建：

```python
from pymilvus import Collection
col = Collection("redis_knowledge")
col.create_index(field_name="embedding", index_params={"index_type": "AUTOINDEX", "metric_type": "COSINE"})
col.load()
```

**Q：RAG 同步显示"无变更"？**

A：同步引擎使用 SHA-256 指纹检测变更，请确保：
- `docsPath` 指向的目录存在
- 目录中包含 `.md`、`.pdf`、`.docx`、`.txt` 等格式的文档
- 文档有实际内容而非空文件

### LLM 连接

**Q：LLM 连接测试失败？**

A：请逐一排查：
- **Ollama**：确认 `ollama serve` 已运行，`ollama list` 确认模型已下载
- **OpenAI / DeepSeek**：确认 API Key 正确，网络可访问对应 API 地址
- **百炼**：确认 API Key 正确，网络可访问 `dashscope.aliyuncs.com`
- 查看后端日志：`logging.level.com.redisai=DEBUG`

### 仪表板

**Q：仪表板内存详情无数据或显示为 0？**

A：Redis 实例未设置 `maxmemory` 配置。执行 `CONFIG SET maxmemory 256mb` 或在 `redis.conf` 中配置 `maxmemory` 后，`INFO MEMORY` 中的 `used_memory_rss` 等指标才会正常显示。

### 其他

**Q：前端页面空白？**

A：检查前端代理配置。`vite.config.js` 中代理目标应为 `http://localhost:8080`，确认后端已启动。

**Q：数据库表未自动创建？**

A：检查 `application.yml` 中 `spring.jpa.hibernate.ddl-auto` 配置。开发环境建议设为 `update`，生产环境应使用 `validate` 并手动执行 `init.sql`。

---

## 开发指南

### 导入 IDE

推荐使用 **IntelliJ IDEA**（社区版或旗舰版）或 **TRAECN**。

1. 在 IDEA 中选择 `File → Open`，选择项目根目录 `redis-ai-advisor`
2. IDEA 自动识别 Maven 多模块项目，等待依赖下载完成
3. 前端项目在 `VS Code` 或 `TRAECN` 中单独打开 `redis-ai-advisor-frontend` 目录

### 模块依赖说明

```
server ────► core     (编译依赖)
starter ───► core     (编译依赖)
server ────► frontend (打包时复制 dist，非编译依赖)
starter ───► frontend (打包时复制 dist，非编译依赖)
```

- `core` 模块包含所有业务逻辑，不依赖 Spring Web 层，可独立编译
- 修改 `core` 模块后，需要重新编译 `server` 和 `starter` 模块
- 修改前端后，执行 `mvn clean package -Pembedded-frontend` 重新构建

### 运行测试

```bash
# 运行所有模块测试
mvn test

# 仅运行 Core 模块测试
mvn test -f redis-ai-advisor-core/pom.xml

# 运行特定测试类
mvn test -f redis-ai-advisor-core/pom.xml -Dtest=MemoryAdvisorServiceTest
```

### 前端开发注意事项

- 使用 **Naive UI** 组件库，所有 UI 组件优先使用 `<n-*>` 标签
- 图表使用 **ECharts**（通过 `vue-echarts` 集成），明暗主题联动
- 类型检查：`npm run type-check`（使用 `vue-tsc`）
- 组件命名：使用 PascalCase，文件命名使用 PascalCase（如 `AppLayout.vue`）
- 遵循 Composition API + `<script setup>` 语法

### 编译验证命令

```bash
# 编译整个项目（跳过测试）
mvn compile -DskipTests

# 编译 Server 模块
mvn compile -f redis-ai-advisor-server/pom.xml -DskipTests

# 编译 Starter 模块
mvn compile -f redis-ai-advisor-starter/pom.xml -DskipTests

# 编译 Core 模块
mvn compile -f redis-ai-advisor-core/pom.xml -DskipTests
```

---

## 已知问题 / Roadmap

### 已知问题

| 问题 | 影响 | 说明 |
|------|------|------|
| 故障诊断无定时自动触发 | 故障诊断 | 当前仅支持手动点击"运行诊断"，无 `@Scheduled` 自动诊断 |
| 热 Key 检测依赖 SCAN | 性能 | SCAN + OBJECT IDLETIME 遍历检测，Key 数量大时性能开销较高 |
| 前端大 Key 卡片显示空状态 | 前端展示 | 需 Redis 中实际存在大于 10MB 的 Key 才会显示数据 |
| 部分仪表板卡片需 Redis 配置 maxmemory | 前端展示 | 未设置 maxmemory 时，部分内存指标为 0 或不存在 |

### 后续计划

- [ ] 故障诊断定时自动触发（`@Scheduled` 注解）
- [ ] 多向量库动态切换 UI（Qdrant / Weaviate）
- [ ] 更多 LLM Provider 支持（Claude、Gemini 等）
- [ ] Dashboard 可配置多 Redis 实例
- [ ] WebSocket 实时推送告警
- [ ] 移动端适配 / PWA 支持
- [ ] 国际化（i18n）支持

---

## 贡献指南

### 提交 Issue

- 在 Issue 标题中简要描述问题或建议
- 提供复现步骤（如果是 Bug）
- 附上相关日志或截图

### 提交 Pull Request

1. Fork 本仓库并创建功能分支
2. 遵循项目代码风格（参考 `SPEC.md` 和 `codingrules.md`）
3. 确保 `mvn compile` 和 `mvn test` 通过
4. 如果在 `core` 模块新增 API，同步更新 `server` 和 `starter` 模块的控制器
5. 提交 PR 时描述变更内容和影响范围

### 代码风格要求

- Java：显式类型声明，不使 `var`；公共方法必须包含中文 JavaDoc
- 前端：Vue 3 Composition API + `<script setup>`，TypeScript 类型标注
- 配置：所有可调参数映射到 `RedisAiAdvisorProperties`，禁止硬编码
- 安全：API Key 通过 `${ENV_VAR:}` 格式注入，不落地配置文件

---

## License

本项目采用 [MIT License](LICENSE) 开源协议，详见项目根目录下的 `LICENSE` 文件。