import apiClient, { ApiResponse } from './index'

/**
 * RAG 管理 API 响应类型。
 */

/** 知识同步记录 */
export interface RagSyncRecord {
  id: number
  knowledgeSource: string
  sourceVersion: string | null
  documentsCount: number
  lastSyncAt: string | null
  syncStatus: string
}

/** RAG 状态 */
export interface RagStatus {
  totalRecords: number
  successCount: number
  failedCount: number
  lastSyncAt: string
  records: RagSyncRecord[]
}

/** RAG 配置键值对（key 带 rag. 前缀，如 rag.enabled、rag.local-docs-path） */
export interface RagSaveRequest {
  [key: string]: string | number | boolean
}

/** 知识库同步结果 */
export interface SyncResult {
  totalFiles: number
  addedFiles: number
  modifiedFiles: number
  deletedFiles: number
  successFiles: number
  failedFiles: number
  totalChunks: number
  errorSummary: string | null
}

/**
 * 获取 RAG 知识同步状态。
 *
 * @param configType 配置类型（global/memory/fault/design/nl_query），默认 "global"
 */
export async function getRagStatus(configType: string = 'global'): Promise<RagStatus> {
  const response = await apiClient.get<ApiResponse<RagStatus>>('/rag/status', {
    params: { configType }
  })
  return response.data.data
}

/**
 * 触发知识库同步。
 * <p>
 * 调用后端 POST /rag/sync 端点，传入配置类型、本地文档路径和 Collection 名称，
 * 执行增量同步流程：检测变更 → 解析文档 → 切分 → 向量化 → 写入向量库 → 更新索引表。
 * </p>
 *
 * @param configType     配置类型（global/memory/fault/design/nl_query），默认 "global"
 * @param docsPath       本地知识库文档目录的绝对路径
 * @param collectionName 目标 Milvus Collection 名称
 * @returns 同步结果，包含新增/修改/删除文件数、成功/失败数、总文本块数等
 */
export async function syncRagKnowledge(
  configType: string = 'global',
  docsPath: string,
  collectionName: string
): Promise<SyncResult> {
  const response = await apiClient.post<ApiResponse<SyncResult>>('/rag/sync', null, {
    params: { configType, docsPath, collectionName }
  })
  return response.data.data
}

/**
 * 保存 RAG 配置到后端数据库。
 * <p>
 * 将指定模块的 RAG 配置以 key-value 格式发送到 POST /rag/config，
 * 使用 configType 区分不同模块的配置。
 * </p>
 *
 * @param configType 配置类型（global/memory/fault/design/nl_query），默认 "global"
 * @param config     RAG 配置键值对
 * @returns 后端返回的保存结果消息
 */
export async function saveRagConfig(
  configType: string = 'global',
  config: RagSaveRequest
): Promise<string> {
  const response = await apiClient.post<ApiResponse<string>>('/rag/config', config, {
    params: { configType }
  })
  return response.data.data
}

/**
 * 从后端加载 RAG 配置。
 * <p>
 * 调用 GET /rag/config 获取指定模块的 RAG 配置键值对。
 * 若后端不可用则返回 null。
 * </p>
 *
 * @param configType 配置类型（global/memory/fault/design/nl_query），默认 "global"
 * @returns RAG 配置键值对，或 null（后端不可用时）
 */
export async function loadRagConfig(configType: string = 'global'): Promise<Record<string, string> | null> {
  try {
    const response = await apiClient.get<ApiResponse<Record<string, string>>>('/rag/config', {
      params: { configType }
    })
    return response.data.data ?? null
  } catch {
    return null
  }
}

/**
 * 将 Collection 加载到 Milvus 内存。
 * <p>
 * 调用 POST /rag/collection/load 端点，将指定 Collection
 * 加载到 Milvus 内存，使向量检索可用。
 * </p>
 *
 * @param configType     配置类型（global/memory/fault/design/nl_query），默认 "global"
 * @param collectionName 要加载的 Collection 名称
 * @returns 加载结果，成功返回 true
 */
export async function loadCollection(
  configType: string = 'global',
  collectionName: string
): Promise<boolean> {
  const response = await apiClient.post<ApiResponse<boolean>>('/rag/collection/load', null, {
    params: { configType, collectionName }
  })
  return response.data.data
}

/**
 * 从 Milvus 内存卸载 Collection。
 * <p>
 * 调用 POST /rag/collection/unload 端点，将指定 Collection
 * 从 Milvus 内存卸载，释放内存资源。
 * </p>
 *
 * @param configType     配置类型（global/memory/fault/design/nl_query），默认 "global"
 * @param collectionName 要卸载的 Collection 名称
 * @returns 卸载结果，成功返回 true
 */
export async function unloadCollection(
  configType: string = 'global',
  collectionName: string
): Promise<boolean> {
  const response = await apiClient.post<ApiResponse<boolean>>('/rag/collection/unload', null, {
    params: { configType, collectionName }
  })
  return response.data.data
}

/** 向量数据库连接配置 */
export interface VectorDbConfig {
  provider: string
  milvusHost: string
  milvusPort: number
}

/**
 * 保存向量数据库连接配置到后端。
 * <p>
 * 使用 configType='global'，键名前缀 rag.milvus.，
 * 通过 POST /rag/config 持久化到 llm_config 表。
 * </p>
 *
 * @param config 向量数据库连接配置
 */
export async function saveVectorDbConfig(config: VectorDbConfig): Promise<string> {
  const ragConfig: RagSaveRequest = {
    'rag.milvus.provider': config.provider,
    'rag.milvus.host': config.milvusHost,
    'rag.milvus.port': config.milvusPort
  }
  return saveRagConfig('global', ragConfig)
}

/**
 * 从后端加载向量数据库连接配置。
 * <p>
 * 调用 GET /rag/config?configType=global，筛选 rag.milvus. 前缀的配置项，
 * 转换为 VectorDbConfig 对象。若后端不可用则返回 null。
 * </p>
 *
 * @returns 向量数据库连接配置，或 null
 */
export async function loadVectorDbConfig(): Promise<VectorDbConfig | null> {
  try {
    const backendConfig = await loadRagConfig('global')
    if (!backendConfig || Object.keys(backendConfig).length === 0) {
      return null
    }
    return {
      provider: backendConfig['rag.milvus.provider'] ?? 'milvus',
      milvusHost: backendConfig['rag.milvus.host'] ?? 'localhost',
      milvusPort: Number(backendConfig['rag.milvus.port']) || 19530
    }
  } catch {
    return null
  }
}

/**
 * 测试向量数据库连接连通性。
 * <p>
 * 调用 POST /rag/test-connection 端点，传入 host 和 port，
 * 后端创建临时 Milvus 客户端验证连通性后立即关闭。
 * </p>
 *
 * @param host 向量数据库主机地址
 * @param port 向量数据库端口
 * @returns 连接结果，成功返回 true
 */
export async function testVectorDbConnection(host: string, port: number): Promise<boolean> {
  const response = await apiClient.post<ApiResponse<boolean>>('/rag/test-connection', { host, port })
  return response.data.data
}