import apiClient from './index'

/**
 * 仪表板总览 API 响应数据类型。
 */
export interface DashboardOverview {
  instanceCount: number
  totalMemory: number
  totalMemoryFormatted: string
  totalKeys: number
  healthScore: number
  unhandledEvents: number
  recentEvents: RecentDiagnosisEvent[]
}

/**
 * 最近诊断事件摘要。
 */
export interface RecentDiagnosisEvent {
  id: number
  eventType: string
  severity: string
  aiDiagnosis: string
  createdAt: string
}

/**
 * 获取仪表板总览数据。
 * <p>
 * 聚合最近 24 小时内的指标快照和诊断事件统计。
 * </p>
 *
 * @returns 仪表板总览数据
 */
export async function getDashboardOverview(): Promise<DashboardOverview> {
  const response = await apiClient.get<{ code: number; data: DashboardOverview }>(
    '/dashboard/overview'
  )
  return response.data.data
}

/**
 * 实时指标 API 响应类型。
 */
export interface RealtimeMetricsResponse {
  instanceId: string
  metrics: Record<string, number>
  metricCount: number
  timestamp: string
}

/**
 * 获取 Redis 实例实时指标数据。
 * <p>
 * 从后端 /dashboard/realtime 端点获取所有实时监控指标的最新值。
 * 返回键值对格式，键为指标名称（如 "health.ping"、"memory.used_memory"），值为指标数值。
 * </p>
 *
 * @returns 实时指标数据
 */
export async function getRealtimeMetrics(): Promise<RealtimeMetricsResponse> {
  const response = await apiClient.get<{ code: number; data: RealtimeMetricsResponse }>(
    '/dashboard/realtime'
  )
  return response.data.data
}