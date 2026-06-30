import apiClient, { ApiResponse } from './index'

/**
 * 故障诊断 API 响应类型。
 */

/** 诊断事件，对应后端 DiagnosisEvent */
export interface DiagnosisEvent {
  id: number
  instanceId: string
  eventType: string
  severity: 'info' | 'warn' | 'critical'
  aiDiagnosis: string
  rawData: string | null
  suggestion: string | null
  isHandled: boolean
  handledBy: string | null
  handledAt: string | null
  createdAt: string
}

/** 诊断结果，包含事件列表 */
export type DiagnosisResult = DiagnosisEvent[]

/** 标准 API 响应包装 */

/**
 * 运行故障诊断。触发一次完整诊断。
 */
export async function runDiagnosis(
  instanceId: string
): Promise<DiagnosisResult> {
  const response = await apiClient.post<ApiResponse<DiagnosisResult>>(
    '/fault/diagnose',
    null,
    { params: { instanceId } }
  )
  return response.data.data
}

/**
 * 获取最近的诊断事件。
 */
export async function getDiagnosisEvents(
  instanceId: string,
  limit: number = 20
): Promise<DiagnosisEvent[]> {
  const response = await apiClient.get<ApiResponse<DiagnosisEvent[]>>(
    '/fault/events',
    { params: { instanceId, limit } }
  )
  return response.data.data
}

/**
 * 标记诊断事件为已处理。
 */
export async function markEventHandled(
  eventId: number,
  handledBy: string
): Promise<void> {
  await apiClient.put(`/fault/events/${eventId}/handle`, null, {
    params: { handledBy }
  })
}

/**
 * 获取未处理事件数量。
 */
export async function getUnhandledCount(): Promise<number> {
  const response = await apiClient.get<ApiResponse<number>>(
    '/fault/unhandled-count'
  )
  return response.data.data
}