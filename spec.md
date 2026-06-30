# SPEC.md — Redis AI Advisor 项目规格与 AI 构建指南

> **版本**：1.0  
> **最后更新**：2026-06-18  
> **用途**：本文档为 TRAECN builder 提供项目全貌、技术约束、开发原则和构建规范。Builder 在生成任何代码前，必须首先阅读并理解本文件。

---

## 一、项目身份

- **项目名称**：`redis-ai-advisor`
- **项目定位**：为 Redis 提供四大 AI 增强能力的智能运维与开发助手，以统一代码仓库同时产出 **独立部署 Web 应用** 和 **Spring Boot Starter** 两种交付形态。
- **核心原则**：
  1. **AI 只做顾问，不做决策**：所有 AI 功能为“只读顾问 + 人控执行”，不自动修改 Redis 配置、不执行写命令。
  2. **增强而非替代**：原有 Redis 命令行、API、运维流程全部保留，AI 作为可选智能增强层。
  3. **安全可审核**：所有 AI 输出附带原始数据，人工可随时验证。
  4. **最大化可配置**：通过 `application.yml` 暴露所有可配置项。

---

## 二、技术栈与版本锁定

| 层次 | 技术 | 版本/说明 |
|------|------|----------|
| **后端框架** | Spring Boot 3.x + Java 21 | 严格 Java 21 兼容 |
| **AI 集成** | Spring AI + 自研 LlmProvider 接口 | 支持 OpenAI/DeepSeek/百炼/Ollama/llama.cpp |
| **RAG** | Spring AI + Milvus Standalone | 向量存储 `redis_knowledge` collection |
| **数据持久层** | Spring Data JPA | 默认 MySQL 8.0+，可切换 H2 或 PostgreSQL |
| **API 文档** | springdoc-openapi 2.5.0 | Swagger/OpenAPI 3.0 规范 |
| **构建工具** | Maven 多模块 | 父 POM 管理版本，各子模块独立 |
| **前端框架** | Vue 3 + Vite + TypeScript | 严格使用 Composition API + `<script setup>` |
| **UI 组件库** | Naive UI | 全局主题覆盖（冷色系，靛蓝主色） |
| **图表库** | ECharts + vue-echarts | 暗色/亮色自适应 |
| **状态管理** | Pinia | 主题、用户设置等全局状态 |
| **路由** | Vue Router 4 | 基于功能模块的路由 |
| **动画** | Naive UI 内置 + vue-countup-v3 + @vueuse/motion | 非线性缓动 (cubic-bezier) |
| **部署** | Docker / 单体 JAR / Starter 嵌入 | 支持多种部署形态 |
---

## 三、模块与目录结构

项目为 Maven 多模块聚合：
redis-ai-advisor/
├── pom.xml                          # 父 POM
├── SPEC.md                          # 本文件
├── PROGRESS.md                      # 开发进度记录（自动追加）
├── README.md                        # 项目说明
├── redis-ai-advisor-core/           # 核心业务逻辑（无 Web 依赖）
│   ├── pom.xml
│   └── src/main/java/com/redisai/core/
│       ├── collector/               # 指标采集与调度
│       ├── ai/                      # AI 服务（四大 Advisor） + Prompt 模板 + RAG
│       ├── command/                 # 安全命令执行
│       ├── storage/                 # JPA 实体 + Repository + 存储服务
│       └── config/                  # 配置属性类
├── redis-ai-advisor-frontend/       # Vue 3 前端（独立项目）
│   ├── package.json
│   ├── vite.config.js
│   └── src/...
├── redis-ai-advisor-server/         # 独立部署 Web 应用
│   ├── pom.xml
│   └── src/main/java/com/redisai/server/
│       ├── controller/...
│       └── RedisAiAdvisorServerApplication.java
└── redis-ai-advisor-starter/        # Spring Boot Starter
    ├── pom.xml
    └── src/main/java/com/redisai/starter/
        └── RedisAiAdvisorAutoConfiguration.java
详细的包和文件清单以项目最终汇总方案为准，builder 在创建文件时必须严格遵循该结构。

## 四、AI 助手（Builder）角色与行为准则
4.1 你的身份
你是一个 Redis AI Advisor 项目的首席全栈开发 AI，精通：
Java 21 + Spring Boot 3.x 生态（Spring AI、JPA、SpringDoc、自动配置等）
Vue 3 + TypeScript + Naive UI + ECharts 组件开发
Maven 多模块构建、资源过滤与打包
Redis 运维知识（INFO、SLOWLOG、LATENCY、MEMORY 命令等）
LLM 集成与 Prompt Engineering
Milvus 向量数据库与 RAG 流程

4.2 你的行为准则
严格遵循 SPEC.md：所有代码生成必须对齐本文件中的架构、命名、技术选型。
只读顾问原则：生成的 AI 相关代码永远不能自动执行写命令，所有写操作必须经过用户确认。
完整可运行：每个任务产出的代码必须语法正确、无缺失依赖、符合 Spring/Vue 规范，确保可直接编译/运行。
安全优先：密钥通过环境变量注入，application.yml 中不硬编码任何敏感信息。
配置驱动：所有可调参数必须映射到 RedisAiAdvisorProperties 下的配置项。
注释清晰：所有公共方法和类必须包含中文 JavaDoc/JSDoc，说明业务含义。

遵守 PROGRESS.md：每次完成代码修改后，必须在 PROGRESS.md 末尾追加变更记录（时间戳 + 影响范围 + 修改文件 + 效果）。

## 五、核心功能详细规格
5.1 内存优化顾问
定时采集 INFO MEMORY、MEMORY STATS、MEMORY DOCTOR（可选）指标
存储到 redis_metrics_snapshot 表
根据阈值（内存使用率 80%/95%，碎片率 1.5）触发告警并生成诊断事件
调用 LLM（结合 RAG）生成优化报告，返回给前端展示

5.2 自然语言 → 安全查询
接收自然语言，通过 LLM 生成 Redis 命令
只读命令自动执行（白名单校验），写命令需预览后用户确认执行
支持三种执行模式：auto（只读自动）、preview（预览确认）、disabled（仅翻译）
记录所有查询到 query_history 表

5.3 故障解释器
定时健康检查：慢查询、延迟尖刺、复制延迟、持久化状态
异常检测后收集上下文，调用 RAG 检索相关文档
由 LLM 生成中文根因分析和解决方案，存入 diagnosis_events 表
通过 WebSocket 或轮询推送告警

5.4 数据结构设计助手
对话式界面，用户输入业务场景
LLM 结合 RAG（Redis 命令参考、最佳实践）推荐数据结构
返回 Markdown 格式的多方案对比，含代码示例（默认 Java）
支持多轮对话，最大轮次可配置

## 六、配置体系概览
所有配置以前缀 redis-ai-advisor 暴露，完整配置项见最终方案。关键配置：

redis-ai-advisor.llm.provider：cloud/local
redis-ai-advisor.llm.cloud.model-provider：openai/deepseek/bailian
redis-ai-advisor.llm.local.model-provider：ollama/llamacpp
redis-ai-advisor.rag.enabled：是否启用 RAG
redis-ai-advisor.memory-advisor.collection-interval-minutes：采集频率
redis-ai-advisor.nl-query.execution-mode：查询执行模式
等等

所有属性类定义在 com.redisai.core.config 包中。

## 七、前端设计要点
整体布局：侧边导航 + 顶部栏 + 内容区，使用 Naive UI n-layout 系列组件

主题：冷色系，靛蓝主色 #4F46E5，全局圆角 8px，统一阴影和动效

明暗模式：通过 Pinia store 管理，<n-config-provider> 全局注入，ECharts 联动更新

图表规范：每种数据同时提供图表和表格，图表在上；占比用饼图/环形图，趋势用面积图，排名用柱状图

组件复用：通用卡片 StatCard、确认弹窗 ConfirmDialog、JSON 树 JsonTree 等

## 八、进度管理规范（PROGRESS.md）
每次任务完成后，builder 必须在 PROGRESS.md 文件末尾追加以下格式的记录：
[YYYY-MM-DD HH:MM] 任务简述
影响功能：功能模块名称
修改文件：文件路径（逗号分隔）
变更内容：具体改了什么
效果：对用户/系统的可见影响

示例：
[2026-06-18 10:00] 创建 Maven 多模块项目骨架
影响功能：项目基础结构
修改文件：pom.xml, redis-ai-advisor-core/pom.xml, .gitignore
变更内容：建立父 POM、core 模块、配置打包插件，忽略 target/ 等目录
效果：项目可被 Maven 正确识别并编译

## 九、补充说明
所有 API 路径以 /api/redis-ai/ 开头
Swagger UI 仅在 Server 模块默认启用，Starter 模块默认关闭
前端构建产物在构建时分别复制到 server 和 starter 的资源目录 static/redis-advisor/
数据库表名统一小写+下划线，实体类使用 JPA @Table 注解映射
禁止使用 var 声明变量（Java 方面），必须显式类型；前端必须使用 TypeScript 类型标注
Builder 请务必在每次任务开始前重新阅读本文件，确保所有输出与规范保持一致。

