import apiClient, { ApiResponse } from './index'

/**
 * LLM 配置 API 响应类型。
 */

/** LLM 配置 */
export interface LlmConfig {
  provider: string
  responseCacheEnabled: boolean
  responseCacheTtlHours: number
  modelProvider?: string
  cloud?: {
    model: string
    baseUrl: string
    apiKey: string
    timeoutSeconds: number
    maxTokens: number
    temperature: number
  }
  local?: {
    model: string
    baseUrl: string
    timeoutSeconds: number
    temperature: number
  }
}

/** 连接测试请求参数 */
export interface LlmTestRequest {
  provider: string
  modelProvider: string
  baseUrl: string
  apiKey: string
  model: string
  temperature: number
  maxTokens: number
  timeoutSeconds: number
}

/** 连接测试结果 */
export interface LlmTestResult {
  status: 'success' | 'failed'
  provider?: string
  response?: string
  latencyMs?: string
  error?: string
}

/**
 * 获取当前 LLM 配置（API Key 已屏蔽为 *** + 后4位）。
 */
export async function getLlmConfig(): Promise<LlmConfig> {
  const response = await apiClient.get<ApiResponse<LlmConfig>>('/llm/config')
  return response.data.data
}

/**
 * 测试 LLM 连接。
 * <p>
 * 将当前页面上的 LLM 配置作为请求体发送给后端，
 * 后端根据这些参数临时构造 LlmProvider 进行测试，不修改系统默认配置。
 * </p>
 *
 * @param config 当前页面的 LLM 配置参数
 */
export async function testLlmConnection(config: LlmTestRequest): Promise<LlmTestResult> {
  const response = await apiClient.post<ApiResponse<LlmTestResult>>(
    '/llm/test-connection',
    config
  )
  return response.data.data
}

/**
 * 保存 LLM 配置到后端数据库。
 * <p>
 * 将当前页面的 LLM 配置作为请求体发送给后端 POST /llm/config，
 * 后端将配置持久化到 llm_config 表并清空 Provider 缓存。
 * </p>
 *
 * @param config 当前页面的 LLM 配置参数
 * @returns 后端返回的保存结果消息
 */
export async function saveLlmConfig(config: LlmTestRequest): Promise<string> {
  const response = await apiClient.post<ApiResponse<string>>('/llm/config', config)
  return response.data.data
}