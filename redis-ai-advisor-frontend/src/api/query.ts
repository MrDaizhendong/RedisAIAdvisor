import apiClient, { ApiResponse } from './index'

/**
 * 自然语言查询 API 响应类型。
 */

/** 命令执行/翻译结果，对应后端 CommandResult */
export interface TranslateResult {
  command: string
  executed: boolean
  result: string | null
  readOnly: boolean
  executionMode: string
  message: string | null
  timestamp: string
}

/** 执行结果，与 TranslateResult 结构相同 */
export type ExecuteResult = TranslateResult

/** 查询历史条目，对应后端 QueryHistory */
export interface QueryHistoryItem {
  id: number
  instanceId: string
  naturalQuery: string
  generatedCommand: string
  executed: boolean
  executionMode: string
  resultSummary: string | null
  userFeedback: string | null
  createdAt: string
}

/** 标准 API 响应包装 */

/**
 * 翻译自然语言为 Redis 命令。命令（仅预览，不执行）。
 */
export async function translateQuery(
  naturalQuery: string
): Promise<TranslateResult> {
  const response = await apiClient.post<ApiResponse<TranslateResult>>(
    '/query/translate',
    null,
    { params: { naturalQuery } }
  )
  return response.data.data
}

/**
 * 确认执行写命令。
 */
export async function executeCommand(command: string): Promise<ExecuteResult> {
  const response = await apiClient.post<ApiResponse<ExecuteResult>>(
    '/query/execute',
    null,
    { params: { command } }
  )
  return response.data.data
}

/**
 * 完整查询流程：翻译 + 按模式执行。
 */
export async function fullQuery(
  instanceId: string,
  naturalQuery: string
): Promise<TranslateResult> {
  const response = await apiClient.post<ApiResponse<TranslateResult>>(
    '/query/query',
    null,
    { params: { instanceId, naturalQuery } }
  )
  return response.data.data
}

/**
 * 获取查询历史记录。
 */
export async function getQueryHistory(
  instanceId: string,
  limit: number = 20
): Promise<QueryHistoryItem[]> {
  const response = await apiClient.get<ApiResponse<QueryHistoryItem[]>>(
    '/query/history',
    { params: { instanceId, limit } }
  )
  return response.data.data
}