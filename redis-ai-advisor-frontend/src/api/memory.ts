import apiClient, { ApiResponse } from './index'

/**
 * 内存优化 API 响应类型。
 */

/** 指标快照 */
export interface SnapshotItem {
  id: number
  instanceId: string
  metricName: string
  metricValue: number
  tags: string | null
  sampledAt: string
  createdAt: string
}

/** 趋势数据点 */
export interface TrendPoint {
  time: string
  /** 内存使用率百分比 */
  memoryUsage: number
  /** 碎片率 */
  fragmentationRatio: number
  /** 已用内存（字节） */
  usedMemoryBytes: number
  /** 总内存（字节） */
  totalMemoryBytes: number
}

/** 大 Key 信息 */
export interface BigKey {
  key: string
  type: string
  sizeBytes: number
  ttl: number
  elements: number
}

/** 内存快照汇总 */
export interface MemorySnapshotSummary {
  totalMemoryBytes: number
  usedMemoryBytes: number
  memoryUsagePercent: number
  fragmentationRatio: number
  totalKeys: number
  rawSnapshots: SnapshotItem[]
}

/** 标准 API 响应包装 */

/**
 * 获取当前内存快照。
 */
export async function getMemorySnapshot(instanceId: string): Promise<MemorySnapshotSummary> {
  const response = await apiClient.get<ApiResponse<SnapshotItem[]>>('/memory/snapshot', {
    params: { instanceId }
  })
  const snapshots = response.data.data
  return summarizeSnapshots(snapshots)
}

/**
 * 获取历史内存趋势。
 */
export async function getMemoryTrend(
  instanceId: string,
  from: string,
  to: string
): Promise<TrendPoint[]> {
  const response = await apiClient.get<ApiResponse<SnapshotItem[]>>('/memory/trend', {
    params: { instanceId, from, to }
  })
  return buildTrendPoints(response.data.data)
}

/**
 * 获取大 Key 列表。
 */
export async function getBigKeys(instanceId: string): Promise<BigKey[]> {
  const response = await apiClient.get<ApiResponse<BigKey[]>>('/memory/big-keys', {
    params: { instanceId }
  })
  return response.data.data
}

/**
 * 生成 AI 内存优化报告。
 */
export async function generateReport(instanceId: string): Promise<string> {
  const response = await apiClient.post<ApiResponse<string>>('/memory/report', null, {
    params: { instanceId }
  })
  return response.data.data
}

/**
 * 将原始快照列表汇总为结构化摘要。
 */
function summarizeSnapshots(snapshots: SnapshotItem[]): MemorySnapshotSummary {
  const findMetric = (name: string) =>
    snapshots.find((s) => s.metricName === name)?.metricValue ?? 0

  const totalMemoryBytes = findMetric('memory.total_system_memory')
  const usedMemoryBytes = findMetric('memory.used_memory')
  const fragmentationRatio = findMetric('memory.mem_fragmentation_ratio')
  const totalKeys = findMetric('memory.stats.keys.count')

  const memoryUsagePercent =
    totalMemoryBytes > 0 ? (usedMemoryBytes / totalMemoryBytes) * 100 : 0

  return {
    totalMemoryBytes,
    usedMemoryBytes,
    memoryUsagePercent: Math.round(memoryUsagePercent * 100) / 100,
    fragmentationRatio: Math.round(fragmentationRatio * 100) / 100,
    totalKeys: Math.round(totalKeys),
    rawSnapshots: snapshots
  }
}

/**
 * 将原始快照列表构建为趋势数据点。
 * 按采样时间分组，提取内存使用率、碎片率等关键指标。
 */
function buildTrendPoints(snapshots: SnapshotItem[]): TrendPoint[] {
  // 按 sampledAt 分组
  const timeMap = new Map<
    string,
    { usedMemory: number; totalMemory: number; fragmentationRatio: number }
  >()

  for (const s of snapshots) {
    const time = s.sampledAt
    if (!timeMap.has(time)) {
      timeMap.set(time, { usedMemory: 0, totalMemory: 0, fragmentationRatio: 0 })
    }
    const entry = timeMap.get(time)!
    switch (s.metricName) {
      case 'memory.used_memory':
        entry.usedMemory = s.metricValue
        break
      case 'memory.total_system_memory':
        entry.totalMemory = s.metricValue
        break
      case 'memory.mem_fragmentation_ratio':
        entry.fragmentationRatio = s.metricValue
        break
    }
  }

  return Array.from(timeMap.entries())
    .sort(([a], [b]) => a.localeCompare(b))
    .map(([time, entry]) => ({
      time,
      memoryUsage:
        entry.totalMemory > 0
          ? Math.round((entry.usedMemory / entry.totalMemory) * 10000) / 100
          : 0,
      fragmentationRatio: Math.round(entry.fragmentationRatio * 100) / 100,
      usedMemoryBytes: entry.usedMemory,
      totalMemoryBytes: entry.totalMemory
    }))
}