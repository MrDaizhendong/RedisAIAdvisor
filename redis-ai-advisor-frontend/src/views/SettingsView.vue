<script setup lang="ts">
/**
 * 设置页面。
 * <p>
 * 提供 LLM 模型配置（云端/本地切换、API Key、Base URL、模型选择、参数）、
 * 多模块 RAG 参数配置（全局/内存优化/故障诊断/设计助手/自然语言查询，每个模块独立配置）、
 * 其他系统设置（数据库、安全），以及连接测试功能。
 * 配置变更同时保存到 localStorage 和后端数据库，确保全局生效。
 * </p> */
import { ref, reactive, computed, onMounted } from 'vue'
import { useMessage } from 'naive-ui'
import { useAppStore } from '@/stores/app'
import { getLlmConfig, testLlmConnection, saveLlmConfig, type LlmConfig, type LlmTestRequest, type LlmTestResult } from '@/api/llm'
import { getRagStatus, syncRagKnowledge, saveRagConfig, loadRagConfig, loadCollection, unloadCollection, saveVectorDbConfig, loadVectorDbConfig, testVectorDbConnection, type RagStatus, type SyncResult, type VectorDbConfig } from '@/api/rag'

const appStore = useAppStore()
const message = useMessage()

// ==================== 状态 ====================

/** 加载状态 */
const pageLoading = ref(false)
const saving = ref(false)
const testing = ref(false)

/** 错误/成功提示 */
const errorMsg = ref('')
const successMsg = ref('')

/** 连接测试结果 */
const testResult = ref<LlmTestResult | null>(null)

/** 向量数据库连接测试状态 */
const testingVectorDb = ref(false)

/** RAG 同步状态 */
const ragStatus = ref<RagStatus | null>(null)

/** localStorage 键 */
const STORAGE_KEY = 'redis-ai-advisor-settings'

/** 云端模型选项（根据 modelProvider 动态切换） */
const cloudModelOptions: Record<string, { label: string; value: string }[]> = {
  openai: [
    { label: 'gpt-4o', value: 'gpt-4o' },
    { label: 'gpt-4o-mini', value: 'gpt-4o-mini' },
    { label: 'gpt-4-turbo', value: 'gpt-4-turbo' },
    { label: 'gpt-3.5-turbo', value: 'gpt-3.5-turbo' }
  ],
  deepseek: [
    { label: 'deepseek-chat', value: 'deepseek-chat' },
    { label: 'deepseek-v3', value: 'deepseek-v3' },
    { label: 'deepseek-r1', value: 'deepseek-r1' }
  ],
  bailian: [
    { label: 'qwen-plus', value: 'qwen-plus' },
    { label: 'qwen-max', value: 'qwen-max' },
    { label: 'qwen-turbo', value: 'qwen-turbo' }
  ]
}

/** 当前模型选项 */
const modelOptions = computed(() => cloudModelOptions[llmConfig.modelProvider] ?? [])

/** 模块 RAG 配置项接口 */
interface RagModuleConfig {
  id: string
  label: string
  configType: string
  collectionName: string
  enabled: boolean
  localDocsPath: string
  topK: number
  similarityThreshold: number
  collectionLoaded: boolean
  syncing: boolean
  loading: boolean
  unloading: boolean
}

/** 多模块 RAG 配置列表 */
const ragConfigs = reactive<RagModuleConfig[]>([
  {
    id: 'global',
    label: '全局 RAG 知识库配置',
    configType: 'global',
    collectionName: 'redis_knowledge',
    enabled: true,
    localDocsPath: '',
    topK: 5,
    similarityThreshold: 0.7,
    collectionLoaded: false,
    syncing: false,
    loading: false,
    unloading: false
  },
  {
    id: 'memory',
    label: '内存优化 RAG 知识库配置',
    configType: 'memory',
    collectionName: 'redis_memory_knowledge',
    enabled: false,
    localDocsPath: '',
    topK: 5,
    similarityThreshold: 0.7,
    collectionLoaded: false,
    syncing: false,
    loading: false,
    unloading: false
  },
  {
    id: 'fault',
    label: '故障诊断 RAG 知识库配置',
    configType: 'fault',
    collectionName: 'redis_fault_knowledge',
    enabled: false,
    localDocsPath: '',
    topK: 5,
    similarityThreshold: 0.7,
    collectionLoaded: false,
    syncing: false,
    loading: false,
    unloading: false
  },
  {
    id: 'design',
    label: '设计助手 RAG 知识库配置',
    configType: 'design',
    collectionName: 'redis_design_knowledge',
    enabled: false,
    localDocsPath: '',
    topK: 5,
    similarityThreshold: 0.7,
    collectionLoaded: false,
    syncing: false,
    loading: false,
    unloading: false
  },
  {
    id: 'nl_query',
    label: '自然语言查询 RAG 知识库配置',
    configType: 'nl_query',
    collectionName: 'redis_nl_query_knowledge',
    enabled: false,
    localDocsPath: '',
    topK: 5,
    similarityThreshold: 0.7,
    collectionLoaded: false,
    syncing: false,
    loading: false,
    unloading: false
  }
])

/** LLM 配置 */
const llmConfig = reactive({
  provider: 'cloud' as string,
  modelProvider: 'openai' as string,
  apiKey: '',
  baseUrl: '',
  model: '',
  temperature: 0.3,
  maxTokens: 4096,
  timeoutSeconds: 60,
  responseCacheEnabled: true,
  responseCacheTtlHours: 24
})

/** 向量数据库连接配置（全局共享） */
const vectorDbConfig = reactive<VectorDbConfig>({
  provider: 'milvus',
  milvusHost: 'localhost',
  milvusPort: 19530
})

/** 其他设置 */
const otherConfig = reactive({
  databaseType: 'mysql' as string,
  dataPath: '.redis-ai-advisor-data',
  uiAuthEnabled: false,
  uiUsername: 'admin',
  uiPassword: ''
})

// ==================== 工具函数 ====================

/** 从后端配置映射到本地配置 */
function mapLlmConfig(config: LlmConfig): void {
  llmConfig.provider = config.provider ?? 'cloud'
  llmConfig.modelProvider = config.modelProvider ?? 'openai'
  llmConfig.responseCacheEnabled = config.responseCacheEnabled ?? true
  llmConfig.responseCacheTtlHours = config.responseCacheTtlHours ?? 24

  if (config.cloud) {
    llmConfig.apiKey = config.cloud.apiKey ?? ''
    llmConfig.baseUrl = config.cloud.baseUrl ?? ''
    llmConfig.model = config.cloud.model ?? ''
    llmConfig.temperature = config.cloud.temperature ?? 0.3
    llmConfig.maxTokens = config.cloud.maxTokens ?? 4096
    llmConfig.timeoutSeconds = config.cloud.timeoutSeconds ?? 60
  } else if (config.local) {
    llmConfig.baseUrl = config.local.baseUrl ?? ''
    llmConfig.model = config.local.model ?? ''
    llmConfig.temperature = config.local.temperature ?? 0.3
    llmConfig.timeoutSeconds = config.local.timeoutSeconds ?? 60
  }
}

/** 从 localStorage 加载本地覆盖配置 */
function loadLocalSettings(): void {
  try {
    const saved = localStorage.getItem(STORAGE_KEY)
    if (!saved) return
    const data = JSON.parse(saved)
    if (data.llm) Object.assign(llmConfig, data.llm)
    if (data.ragConfigs && Array.isArray(data.ragConfigs)) {
      data.ragConfigs.forEach((savedCfg: Partial<RagModuleConfig>, index: number) => {
        if (index < ragConfigs.length) {
          Object.assign(ragConfigs[index], savedCfg)
        }
      })
    }
    if (data.vectorDb) Object.assign(vectorDbConfig, data.vectorDb)
    if (data.other) Object.assign(otherConfig, data.other)
  } catch {
    // ignore parse errors
  }
}

/** 保存配置到 localStorage */
function saveToLocalStorage(): void {
  localStorage.setItem(
    STORAGE_KEY,
    JSON.stringify({
      llm: { ...llmConfig },
      ragConfigs: ragConfigs.map(cfg => ({
        enabled: cfg.enabled,
        localDocsPath: cfg.localDocsPath,
        topK: cfg.topK,
        similarityThreshold: cfg.similarityThreshold
      })),
      vectorDb: { ...vectorDbConfig },
      other: { ...otherConfig }
    })
  )
}

/** 清除消息 */
function clearMessages(): void {
  errorMsg.value = ''
  successMsg.value = ''
  testResult.value = null
}

// ==================== 方法 ====================

/** 测试 LLM 连接 */
async function handleTestConnection(): Promise<void> {
  clearMessages()
  testing.value = true

  const testConfig: LlmTestRequest = {
    provider: llmConfig.provider,
    modelProvider: llmConfig.modelProvider,
    baseUrl: llmConfig.baseUrl,
    apiKey: llmConfig.apiKey,
    model: llmConfig.model,
    temperature: llmConfig.temperature,
    maxTokens: llmConfig.maxTokens,
    timeoutSeconds: llmConfig.timeoutSeconds
  }

  try {
    testResult.value = await testLlmConnection(testConfig)
    if (testResult.value.status === 'success') {
      message.success('连接成功', { duration: 2500 })
    }
  } catch (err: unknown) {
    const msg = err instanceof Error ? err.message : '连接测试失败'
    errorMsg.value = msg
    testResult.value = { status: 'failed', error: msg }
  } finally {
    testing.value = false
  }
}

/** 测试向量数据库连接 */
async function handleTestVectorDbConnection(): Promise<void> {
  clearMessages()
  testingVectorDb.value = true
  try {
    await testVectorDbConnection(vectorDbConfig.milvusHost, vectorDbConfig.milvusPort)
    message.success('向量数据库连接成功')
  } catch (err: unknown) {
    const msg = err instanceof Error ? err.message : '连接测试失败'
    message.error('连接失败：' + msg)
  } finally {
    testingVectorDb.value = false
  }
}

/** 同步知识库 */
async function handleSyncRag(cfg: RagModuleConfig): Promise<void> {
  clearMessages()
  cfg.syncing = true
  try {
    const result: SyncResult = await syncRagKnowledge(cfg.configType, cfg.localDocsPath, cfg.collectionName)
    successMsg.value = `[${cfg.label}] 同步完成！新增 ${result.addedFiles}，修改 ${result.modifiedFiles}，删除 ${result.deletedFiles}，成功 ${result.successFiles}，失败 ${result.failedFiles}，总文本块 ${result.totalChunks}`
    await loadRagStatus()
  } catch (err: unknown) {
    const msg = err instanceof Error ? err.message : '同步失败'
    errorMsg.value = `[${cfg.label}] ${msg}`
  } finally {
    cfg.syncing = false
  }
}

/** 加载 Collection 到内存 */
async function handleLoadCollection(cfg: RagModuleConfig): Promise<void> {
  clearMessages()
  cfg.loading = true
  try {
    await loadCollection(cfg.configType, cfg.collectionName)
    cfg.collectionLoaded = true
    message.success(`[${cfg.label}] Collection 已加载到内存，RAG 检索可用`)
  } catch (err: unknown) {
    const msg = err instanceof Error ? err.message : '加载失败'
    errorMsg.value = `[${cfg.label}] ${msg}`
    message.error('加载失败: ' + msg)
  } finally {
    cfg.loading = false
  }
}

/** 从内存卸载 Collection */
async function handleUnloadCollection(cfg: RagModuleConfig): Promise<void> {
  clearMessages()
  cfg.unloading = true
  try {
    await unloadCollection(cfg.configType, cfg.collectionName)
    cfg.collectionLoaded = false
    message.success(`[${cfg.label}] Collection 已从内存卸载`)
  } catch (err: unknown) {
    const msg = err instanceof Error ? err.message : '卸载失败'
    errorMsg.value = `[${cfg.label}] ${msg}`
    message.error('卸载失败: ' + msg)
  } finally {
    cfg.unloading = false
  }
}

/** 保存配置 */
async function handleSave(): Promise<void> {
  clearMessages()
  saving.value = true
  try {
    // 1. 保存到 localStorage（本地兜底）
    saveToLocalStorage()

    // 2. 同步 LLM 配置到后端数据库
    const saveConfig: LlmTestRequest = {
      provider: llmConfig.provider,
      modelProvider: llmConfig.modelProvider,
      baseUrl: llmConfig.baseUrl,
      apiKey: llmConfig.apiKey,
      model: llmConfig.model,
      temperature: llmConfig.temperature,
      maxTokens: llmConfig.maxTokens,
      timeoutSeconds: llmConfig.timeoutSeconds
    }

    await saveLlmConfig(saveConfig)

    // 3. 同步各模块 RAG 配置到后端数据库
    for (const cfg of ragConfigs) {
      const ragSaveConfig: Record<string, string | number | boolean> = {
        'rag.enabled': cfg.enabled,
        'rag.local-docs-path': cfg.localDocsPath,
        'rag.collection-name': cfg.collectionName,
        'rag.top-k': cfg.topK,
        'rag.similarity-threshold': cfg.similarityThreshold
      }
      await saveRagConfig(cfg.configType, ragSaveConfig)
    }

    // 4. 保存向量数据库连接配置
    await saveVectorDbConfig({ ...vectorDbConfig })

    successMsg.value = '配置已保存并生效'
  } catch (err: unknown) {
    const msg = err instanceof Error ? err.message : '保存失败'
    errorMsg.value = msg
  } finally {
    saving.value = false
  }
}

/** 重置配置 */
function handleReset(): void {
  clearMessages()
  localStorage.removeItem(STORAGE_KEY)
  loadLlmConfig()
  window.location.reload()
}

// ==================== 初始化 ====================

async function loadLlmConfig(): Promise<void> {
  try {
    const config = await getLlmConfig()
    mapLlmConfig(config)
    saveToLocalStorage()
  } catch {
    loadLocalSettings()
  }
}

/** 从后端加载指定模块的 RAG 配置并映射到 ragConfigs */
async function loadRagConfigFromBackend(): Promise<void> {
  for (const cfg of ragConfigs) {
    try {
      const backendConfig = await loadRagConfig(cfg.configType)
      if (!backendConfig || Object.keys(backendConfig).length === 0) {
        continue
      }
      if (backendConfig['rag.enabled'] !== undefined) {
        cfg.enabled = backendConfig['rag.enabled'] === 'true'
      }
      if (backendConfig['rag.local-docs-path'] !== undefined) {
        cfg.localDocsPath = backendConfig['rag.local-docs-path']
      }
      if (backendConfig['rag.top-k'] !== undefined) {
        cfg.topK = Number(backendConfig['rag.top-k'])
      }
      if (backendConfig['rag.similarity-threshold'] !== undefined) {
        cfg.similarityThreshold = Number(backendConfig['rag.similarity-threshold'])
      }
    } catch {
      // 后端不可用，保留 localStorage 配置
    }
  }
  // 后端配置加载成功，同步到 localStorage
  saveToLocalStorage()
}

async function loadRagStatus(): Promise<void> {
  try {
    ragStatus.value = await getRagStatus()
  } catch {
    // 后端不可用
  }
}

async function loadVectorDbConfigFromBackend(): Promise<void> {
  try {
    const config = await loadVectorDbConfig()
    if (config) {
      Object.assign(vectorDbConfig, config)
    }
  } catch {
    // 后端不可用，保留 localStorage 配置
  }
}

onMounted(async () => {
  appStore.setPageTitle('设置')
  pageLoading.value = true
  try {
    // 先从 localStorage 加载本地兜底配置
    loadLocalSettings()
    await loadLlmConfig()
    await loadVectorDbConfigFromBackend()
    await loadRagConfigFromBackend()
    await loadRagStatus()
  } catch {
    // ignore
  } finally {
    pageLoading.value = false
  }
})
</script>

<template>
  <div class="settings-page">
    <!-- 错误提示 -->
    <n-alert
      v-if="errorMsg"
      type="error"
      :title="errorMsg"
      closable
      class="message-alert"
      @close="errorMsg = ''"
    />
    <!-- 成功提示 -->
    <n-alert
      v-if="successMsg"
      type="success"
      :title="successMsg"
      closable
      class="message-alert"
      @close="successMsg = ''"
    />

    <n-spin :show="pageLoading">
      <n-space vertical :size="16">
        <!-- LLM 设置卡片 -->
        <n-card title="LLM 模型配置" size="small">
          <n-space vertical :size="16">
            <!-- 提供者类型 -->
            <div class="form-row">
              <span class="form-label">提供者类型</span>
              <n-radio-group v-model:value="llmConfig.provider">
                <n-radio-button value="cloud">云端</n-radio-button>
                <n-radio-button value="local">本地</n-radio-button>
              </n-radio-group>
            </div>

            <!-- 云端模式 -->
            <template v-if="llmConfig.provider === 'cloud'">
              <div class="form-row">
                <span class="form-label">模型提供者</span>
                <n-select
                  v-model:value="llmConfig.modelProvider"
                  :options="[
                    { label: 'OpenAI', value: 'openai' },
                    { label: 'DeepSeek', value: 'deepseek' },
                    { label: '阿里云百炼', value: 'bailian' }
                  ]"
                  style="width: 240px"
                  size="small"
                />
              </div>

              <div class="form-row">
                <span class="form-label">API Key</span>
                <n-input
                  v-model:value="llmConfig.apiKey"
                  type="password"
                  show-password
                  placeholder="sk-..."
                  style="width: 360px"
                  size="small"
                />
              </div>

              <div class="form-row">
                <span class="form-label">Base URL</span>
                <n-input
                  v-model:value="llmConfig.baseUrl"
                  placeholder="https://api.openai.com/v1"
                  style="width: 360px"
                  size="small"
                />
              </div>

              <div class="form-row">
                <span class="form-label">模型名</span>
                <n-select
                  v-model:value="llmConfig.model"
                  :options="modelOptions"
                  filterable
                  tag
                  style="width: 240px"
                  size="small"
                />
              </div>
            </template>

            <!-- 本地模式 -->
            <template v-if="llmConfig.provider === 'local'">
              <div class="form-row">
                <span class="form-label">模型提供者</span>
                <n-select
                  v-model:value="llmConfig.modelProvider"
                  :options="[
                    { label: 'Ollama', value: 'ollama' },
                    { label: 'llama.cpp', value: 'llamacpp' }
                  ]"
                  style="width: 240px"
                  size="small"
                />
              </div>

              <div class="form-row">
                <span class="form-label">Base URL</span>
                <n-input
                  v-model:value="llmConfig.baseUrl"
                  placeholder="http://localhost:11434"
                  style="width: 360px"
                  size="small"
                />
              </div>

              <div class="form-row">
                <span class="form-label">模型名</span>
                <n-input
                  v-model:value="llmConfig.model"
                  placeholder="qwen2.5:14b"
                  style="width: 240px"
                  size="small"
                />
              </div>
            </template>

            <!-- 通用参数 -->
            <n-divider style="margin: 4px 0" />
            <div class="form-row">
              <span class="form-label">Temperature</span>
              <n-slider
                v-model:value="llmConfig.temperature"
                :min="0"
                :max="2"
                :step="0.1"
                :format-tooltip="(v: number) => v.toFixed(1)"
                style="width: 240px"
              />
              <span class="form-value">{{ llmConfig.temperature.toFixed(1) }}</span>
            </div>

            <div class="form-row">
              <span class="form-label">Max Tokens</span>
              <n-input-number
                v-model:value="llmConfig.maxTokens"
                :min="256"
                :max="32768"
                :step="256"
                size="small"
                style="width: 160px"
              />
            </div>

            <div class="form-row">
              <span class="form-label">超时时间（秒）</span>
              <n-input-number
                v-model:value="llmConfig.timeoutSeconds"
                :min="10"
                :max="300"
                size="small"
                style="width: 120px"
              />
            </div>

            <!-- 连接测试 -->
            <n-divider style="margin: 4px 0" />
            <div class="form-row">
              <n-button
                type="primary"
                :loading="testing"
                @click="handleTestConnection"
                size="small"
              >
                测试连接
              </n-button>
            </div>

            <!-- 连接测试结果 -->
            <n-alert
              v-if="testResult"
              :type="testResult.status === 'success' ? 'success' : 'error'"
              :closable="true"
              @close="testResult = null"
            >
              <template v-if="testResult.status === 'success'">
                <div>连接成功 - {{ testResult.provider }}</div>
                <div class="test-detail">
                  响应：{{ testResult.response }}，延迟：{{ testResult.latencyMs }}ms
                </div>
              </template>
              <template v-else>
                <div>连接失败</div>
                <div class="test-detail">{{ testResult.error }}</div>
              </template>
            </n-alert>
          </n-space>
        </n-card>

        <!-- 向量数据库连接配置（全局共享） -->
        <n-card title="向量数据库连接配置" size="small">
          <n-space vertical :size="16">
            <div class="form-row">
              <span class="form-label">向量数据库类型</span>
              <n-select
                v-model:value="vectorDbConfig.provider"
                :options="[
                  { label: 'Milvus', value: 'milvus' },
                  { label: 'Qdrant', value: 'qdrant' },
                  { label: 'Weaviate', value: 'weaviate' }
                ]"
                style="width: 200px"
                size="small"
              />
            </div>

            <div class="form-row">
              <span class="form-label">Milvus Host</span>
              <n-input
                v-model:value="vectorDbConfig.milvusHost"
                placeholder="localhost"
                style="width: 280px"
                size="small"
              />
            </div>

            <div class="form-row">
              <span class="form-label">Milvus Port</span>
              <n-input-number
                v-model:value="vectorDbConfig.milvusPort"
                :min="1"
                :max="65535"
                size="small"
                style="width: 160px"
              />
            </div>

            <div class="form-row">
              <n-button
                :loading="testingVectorDb"
                @click="handleTestVectorDbConnection"
                size="small"
              >
                测试连通性
              </n-button>
            </div>
          </n-space>
        </n-card>

        <!-- 多模块 RAG 配置卡片（v-for 动态渲染） -->
        <n-card
          v-for="cfg in ragConfigs"
          :key="cfg.id"
          :title="cfg.label"
          size="small"
        >
          <n-space vertical :size="16">
            <div class="form-row">
              <span class="form-label">启用 RAG</span>
              <n-switch v-model:value="cfg.enabled" />
            </div>

            <div class="form-row">
              <span class="form-label">本地知识库路径</span>
              <n-input
                v-model:value="cfg.localDocsPath"
                placeholder="例如：C:/Users/xxx/docs 或 /home/user/docs"
                style="width: 360px"
                size="small"
              />
              <n-text tag="span" depth="3" style="font-size: 12px;">
                本地知识库文档所在的目录绝对路径（支持 PDF、Word、Markdown、TXT 等格式）
              </n-text>
            </div>

            <div class="form-row">
              <span class="form-label">Collection</span>
              <n-input
                :value="cfg.collectionName"
                readonly
                style="width: 240px"
                size="small"
              />
              <n-text tag="span" depth="3" style="font-size: 12px;">
                Milvus Collection 名称（首次同步自动创建）
              </n-text>
            </div>

            <n-divider style="margin: 4px 0" />

            <div class="form-row">
              <span class="form-label">检索 Top-K</span>
              <n-input-number
                v-model:value="cfg.topK"
                :min="1"
                :max="20"
                size="small"
                style="width: 120px"
              />
            </div>

            <div class="form-row">
              <span class="form-label">相似度阈值</span>
              <n-slider
                v-model:value="cfg.similarityThreshold"
                :min="0"
                :max="1"
                :step="0.05"
                :format-tooltip="(v: number) => v.toFixed(2)"
                style="width: 240px"
              />
              <span class="form-value">{{ cfg.similarityThreshold.toFixed(2) }}</span>
            </div>

            <!-- 同步状态 -->
            <n-divider style="margin: 4px 0" />
            <div v-if="ragStatus" class="rag-status">
              <n-space :size="12">
                <span class="form-label">同步状态</span>
                <n-tag
                  :type="ragStatus.failedCount > 0 ? 'warning' : 'success'"
                  :bordered="false"
                  size="small"
                >
                  {{ ragStatus.failedCount > 0 ? '部分失败' : '正常' }}
                </n-tag>
                <span class="status-detail">
                  总计 {{ ragStatus.totalRecords }}，成功 {{ ragStatus.successCount }}，
                  失败 {{ ragStatus.failedCount }}，
                  最近同步：{{ ragStatus.lastSyncAt }}
                </span>
              </n-space>
            </div>
            <div v-else class="rag-status">
              <span class="form-label">同步状态</span>
              <n-tag type="default" :bordered="false" size="small">未获取</n-tag>
            </div>

            <div class="form-row">
              <n-button
                :loading="cfg.syncing"
                @click="handleSyncRag(cfg)"
                size="small"
              >
                同步知识库
              </n-button>
              <n-button
                :loading="cfg.loading"
                :disabled="cfg.loading || cfg.unloading || cfg.collectionLoaded"
                @click="handleLoadCollection(cfg)"
                size="small"
              >
                加载到内存
              </n-button>
              <n-button
                :loading="cfg.unloading"
                :disabled="cfg.loading || cfg.unloading || !cfg.collectionLoaded"
                @click="handleUnloadCollection(cfg)"
                size="small"
              >
                从内存卸载
              </n-button>
            </div>
          </n-space>
        </n-card>

        <!-- 其他设置卡片 -->
        <n-card title="其他设置" size="small">
          <n-space vertical :size="16">
            <div class="form-row">
              <span class="form-label">数据库类型</span>
              <n-select
                v-model:value="otherConfig.databaseType"
                :options="[
                  { label: 'MySQL', value: 'mysql' },
                  { label: 'H2', value: 'h2' },
                  { label: 'PostgreSQL', value: 'postgresql' }
                ]"
                style="width: 200px"
                size="small"
              />
            </div>

            <div class="form-row">
              <span class="form-label">数据路径</span>
              <n-input
                v-model:value="otherConfig.dataPath"
                placeholder=".redis-ai-advisor-data"
                style="width: 280px"
                size="small"
              />
            </div>

            <n-divider style="margin: 4px 0" />

            <div class="form-row">
              <span class="form-label">UI 认证</span>
              <n-switch v-model:value="otherConfig.uiAuthEnabled" />
            </div>

            <div class="form-row">
              <span class="form-label">用户名</span>
              <n-input
                v-model:value="otherConfig.uiUsername"
                placeholder="admin"
                style="width: 200px"
                size="small"
              />
            </div>

            <div class="form-row">
              <span class="form-label">密码</span>
              <n-input
                v-model:value="otherConfig.uiPassword"
                type="password"
                show-password
                placeholder="输入密码"
                style="width: 240px"
                size="small"
              />
            </div>
          </n-space>
        </n-card>

        <!-- 底部操作栏 -->
        <n-card size="small" :bordered="false">
          <n-space justify="end">
            <n-button @click="handleReset" size="small">重置</n-button>
            <n-button type="primary" :loading="saving" @click="handleSave" size="small">
              保存配置
            </n-button>
          </n-space>
        </n-card>
      </n-space>
    </n-spin>
  </div>
</template>

<style scoped>
.settings-page {
  max-width: 800px;
}

.message-alert {
  margin-bottom: 16px;
}

.form-row {
  display: flex;
  align-items: center;
  gap: 12px;
}

.form-label {
  width: 100px;
  font-weight: 500;
  flex-shrink: 0;
  text-align: right;
}

.form-value {
  font-size: 13px;
  color: var(--n-text-color-3);
}

.rag-status {
  font-size: 13px;
  color: var(--n-text-color-2);
}

.status-detail {
  font-size: 12px;
  color: var(--n-text-color-3);
}

.test-detail {
  font-size: 12px;
  color: var(--n-text-color-3);
  margin-top: 4px;
}
</style>