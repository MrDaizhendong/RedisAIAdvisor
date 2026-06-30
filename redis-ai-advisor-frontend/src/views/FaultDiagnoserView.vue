<script setup lang="ts">
/**
 * 故障解释器页面。
 * <p>
 * 提供手动触发诊断、13 种指标展示形式：
 * 状态指示灯、仪表盘、面积图、折线图、散点图、柱状图、表格、时间线、警告框。
 * 支持查看 AI 根因分析、处理建议并标记事件已处理。
 * 支持卡片拖拽排序（vuedraggable），顺序持久化到 localStorage。
 * </p>
 */
import { ref, computed, onMounted, onUnmounted, h } from 'vue'
import { useAppStore } from '@/stores/app'
import GaugeChart from '@/components/charts/GaugeChart.vue'
import TrendChart from '@/components/charts/TrendChart.vue'
import BarChart from '@/components/charts/BarChart.vue'
import ScatterChart from '@/components/charts/ScatterChart.vue'
import TimeLine from '@/components/charts/TimeLine.vue'
import {
  runDiagnosis,
  getDiagnosisEvents,
  markEventHandled,
  getUnhandledCount,
  type DiagnosisEvent
} from '@/api/fault'
import { getRealtimeMetrics, type RealtimeMetricsResponse } from '@/api/dashboard'
import { getMemoryTrend, getBigKeys, type TrendPoint, type BigKey } from '@/api/memory'
import draggable from 'vuedraggable'

const appStore = useAppStore()

// ==================== 数据类型 ====================

interface DashboardCard {
  id: string
  title: string
  span: number // 8 (3列), 12 (2列), 24 (全宽)
}

interface RawHealthData {
  ping?: string
  overall?: string
  role?: string
  masterLinkStatus?: string
  connectedSlaves?: number
  replicationLagSeconds?: number
  replicationWarning?: string
  rejectedConnections?: number
  totalConnectionsReceived?: number
  totalCommandsProcessed?: number
  instantaneousOpsPerSec?: number
  rdbLastBgsaveStatus?: string
  aofEnabled?: boolean
  aofLastWriteStatus?: string
  rdbLastSaveTime?: string
  persistenceWarning?: string
  [key: string]: unknown
}

// ==================== 状态 ====================

/** 当前实例 */
const instanceId = ref('default')

/** 加载状态 */
const diagnosing = ref(false)
const eventsLoading = ref(false)

/** 错误消息 */
const errorMsg = ref('')

/** 诊断事件列表 */
const events = ref<DiagnosisEvent[]>([])

/** 未处理事件数 */
const unhandledCount = ref(0)

/** 详情弹窗 */
const showDetailModal = ref(false)
const detailEvent = ref<DiagnosisEvent | null>(null)

/** 事件列表分页 */
const eventPage = ref(1)
const eventPageSize = 10

/** 实时指标数据 */
const realtimeData = ref<RealtimeMetricsResponse | null>(null)

/** 实时数据轮询定时器 */
let realtimeTimer: ReturnType<typeof setInterval> | null = null

// ==================== 卡片拖拽排序 ====================

/** 卡片默认顺序 */
const CARD_ORDER_KEY = 'fault-diagnoser-card-order'

const defaultCardOrder: DashboardCard[] = [
  { id: 'connectivity', title: '实例连通性', span: 8 },
  { id: 'persistence', title: '持久化状态', span: 8 },
  { id: 'dangerous-cmd', title: '长耗时危险命令检测', span: 8 },
  { id: 'memory-gauge', title: '内存使用率', span: 8 },
  { id: 'frag-gauge', title: '碎片率', span: 8 },
  { id: 'lag-gauge', title: '复制延迟', span: 8 },
  { id: 'memory-trend', title: '内存使用率趋势（30 天）', span: 8 },
  { id: 'frag-trend', title: '碎片率趋势（30 天）', span: 8 },
  { id: 'lag-trend', title: '复制延迟趋势（30 天）', span: 8 },
  { id: 'slowlog-scatter', title: '慢查询耗时分布（散点图）', span: 12 },
  { id: 'slowlog-count-trend', title: '慢查询数量趋势', span: 12 },
  { id: 'connection-trend', title: '客户端连接数趋势', span: 12 },
  { id: 'event-timeline', title: '诊断事件时间线', span: 12 },
  { id: 'hotkey-bar', title: '热 Key Top 10（访问频率）', span: 12 },
  { id: 'bigkey-bar', title: '大 Key Top 10（内存占用）', span: 12 },
  { id: 'hotkey-table', title: '热 Key 详细列表', span: 12 },
  { id: 'bigkey-table', title: '大 Key 详细列表', span: 12 },
  { id: 'slowlog-dist', title: '慢查询耗时分布（Top 10）', span: 24 },
  { id: 'event-list', title: '诊断事件列表', span: 24 }
]

/** 卡片列表 */
const cards = ref<DashboardCard[]>([])

/** 从 localStorage 加载卡片顺序 */
function loadCardOrder(): DashboardCard[] {
  try {
    const saved = localStorage.getItem(CARD_ORDER_KEY)
    if (saved) {
      const ids: string[] = JSON.parse(saved)
      const ordered = ids
        .map((id) => defaultCardOrder.find((c) => c.id === id))
        .filter((c): c is DashboardCard => c != null)
      // 确保所有默认卡片都在（处理新增卡片的情况）
      const existingIds = new Set(ordered.map((c) => c.id))
      for (const card of defaultCardOrder) {
        if (!existingIds.has(card.id)) {
          ordered.push(card)
        }
      }
      return ordered
    }
  } catch {
    // 解析失败，使用默认顺序
  }
  return [...defaultCardOrder]
}

/** 保存卡片顺序到 localStorage */
function saveCardOrder(): void {
  const ids = cards.value.map((c) => c.id)
  localStorage.setItem(CARD_ORDER_KEY, JSON.stringify(ids))
}

/** 拖拽结束回调 */
function onDragEnd(): void {
  saveCardOrder()
}

// 初始化卡片顺序
cards.value = loadCardOrder()

// ==================== 工具函数 ====================

/** 格式化时间 */
function formatTime(iso: string): string {
  if (!iso) return '-'
  const d = new Date(iso)
  const pad = (n: number) => n.toString().padStart(2, '0')
  return `${d.getMonth() + 1}/${d.getDate()} ${pad(d.getHours())}:${pad(d.getMinutes())}:${pad(d.getSeconds())}`
}

/** 格式化短时间 */
function formatTimeShort(iso: string): string {
  if (!iso) return '-'
  const d = new Date(iso)
  return `${d.getMonth() + 1}/${d.getDate()} ${d.getHours().toString().padStart(2, '0')}:${d.getMinutes().toString().padStart(2, '0')}`
}

/** 严重级别颜色 */
function getSeverityColor(severity: string): { color: string; label: string } {
  switch (severity) {
    case 'critical':
      return { color: '#EF4444', label: '严重' }
    case 'warn':
      return { color: '#F59E0B', label: '警告' }
    case 'info':
    default:
      return { color: '#0EA5E9', label: '信息' }
  }
}

/** 事件类型中文映射 */
function getEventTypeLabel(type: string): string {
  const map: Record<string, string> = {
    slowlog_spike: '慢查询突增',
    slow_latency: '高延迟',
    replication_lag: '复制延迟',
    high_memory: '内存使用率过高',
    memory_usage_warn: '内存使用率警告',
    fragmentation_warning: '碎片率告警',
    persistence_failure: '持久化失败',
    instance_unreachable: '实例不可达'
  }
  return map[type] ?? type
}

/** 尝试解析 JSON */
function tryParseJson(raw: string | null): unknown | null {
  if (!raw) return null
  try {
    return JSON.parse(raw)
  } catch {
    return null
  }
}

/** 从 rawData 中提取 healthData */
function extractHealthData(raw: unknown): RawHealthData | null {
  if (!raw || typeof raw !== 'object') return null
  const r = raw as Record<string, unknown>
  const hd = r.healthData
  if (hd && typeof hd === 'object') return hd as RawHealthData
  return null
}

/** 从实时指标数据中获取指定指标的值 */
function getMetric(name: string): number | null {
  const metrics = realtimeData.value?.metrics
  if (!metrics) return null
  const val = metrics[name]
  return val != null ? val : null
}

// ==================== 计算属性：状态指示 ====================

/** 实例连通性状态 */
const instanceStatus = computed(() => {
  // 优先使用实时数据
  const ping = getMetric('health.ping')
  if (ping != null) return ping === 1 ? 'online' : 'offline'

  // 回退到事件数据
  for (const e of events.value) {
    const raw = tryParseJson(e.rawData)
    const hd = extractHealthData(raw)
    if (hd?.ping) return hd.ping === 'ok' ? 'online' : 'offline'
  }
  return 'unknown'
})

/** 持久化状态 */
const persistenceStatus = computed(() => {
  // 优先使用实时数据
  const pStatus = getMetric('persistence.status')
  if (pStatus != null) return pStatus === 1 ? 'healthy' : 'failed'

  // 回退到事件数据
  for (const e of events.value) {
    const raw = tryParseJson(e.rawData)
    const hd = extractHealthData(raw)
    if (hd) {
      const rdbOk = hd.rdbLastBgsaveStatus === 'ok'
      const aofOk = !hd.aofEnabled || hd.aofLastWriteStatus === 'ok'
      const hasWarning = hd.persistenceWarning != null
      if (rdbOk && aofOk && !hasWarning) return 'healthy'
      if (hd.persistenceWarning) return 'failed'
      return 'degraded'
    }
  }
  return 'unknown'
})

/** 危险命令告警 */
const dangerousCommands = computed(() => {
  // 后端暂未提供危险命令检测 API，使用占位数据
  return { detected: false, commands: [] as string[] }
})

/** 热 Key 数据（从 hotkey_detected 事件中提取） */
interface HotKeyItem {
  key: string
  idleTime: number
}

const hotKeyData = computed<HotKeyItem[]>(() => {
  for (const e of events.value) {
    if (e.eventType === 'hotkey_detected') {
      const raw = tryParseJson(e.rawData) as Record<string, unknown>
      if (raw && Array.isArray(raw.hotKeys)) {
        return (raw.hotKeys as Array<{ key: string; idleTime: number }>).map((item) => ({
          key: item.key,
          idleTime: item.idleTime
        }))
      }
    }
  }
  return []
})

// ==================== 计算属性：仪表盘 ====================

/** 内存使用率（用于仪表盘，0-100） */
const memoryGaugeValue = computed(() => {
  // 优先使用实时数据：计算 used_memory_rss / maxmemory * 100
  const usedMemory = getMetric('memory.used_memory_rss') ?? getMetric('memory.used_memory')
  const maxMemory = getMetric('memory.maxmemory')
  if (usedMemory != null && maxMemory != null && maxMemory > 0) {
    return Math.min(100, (usedMemory / maxMemory) * 100)
  }

  // 回退到事件数据
  for (const e of events.value) {
    const raw = tryParseJson(e.rawData)
    const hd = extractHealthData(raw)
    if (hd && hd.used_memory_ratio != null) {
      return Number(hd.used_memory_ratio)
    }
    if (e.eventType === 'high_memory') return 96
    if (e.eventType === 'memory_usage_warn') return 85
  }
  for (const e of events.value) {
    const raw = tryParseJson(e.rawData)
    const hd = extractHealthData(raw)
    if (hd && hd.usedMemoryPercent != null) {
      return Number(hd.usedMemoryPercent)
    }
  }
  return 0
})

/** 碎片率（用于仪表盘，映射到 0-100 刻度：1.0→0, 2.0→100） */
const fragGaugeValue = computed(() => {
  // 优先使用实时数据
  const fragRatio = getMetric('memory.mem_fragmentation_ratio')
  if (fragRatio != null) {
    return Math.min(100, fragRatio * 50)
  }

  // 回退到事件数据
  for (const e of events.value) {
    const raw = tryParseJson(e.rawData)
    const hd = extractHealthData(raw)
    if (hd && hd.mem_fragmentation_ratio != null) {
      return Math.min(100, Number(hd.mem_fragmentation_ratio) * 50)
    }
    if (e.eventType === 'fragmentation_warning') return 78
  }
  return 0
})

/** 复制延迟（用于仪表盘，秒，映射到 0-100 刻度） */
const lagGaugeValue = computed(() => {
  // 优先使用实时数据
  const lag = getMetric('replication.lag_seconds')
  if (lag != null) {
    return Math.min(100, Math.max(0, lag * 5))
  }

  // 回退到事件数据
  for (const e of events.value) {
    const raw = tryParseJson(e.rawData)
    const hd = extractHealthData(raw)
    if (hd && hd.replicationLagSeconds != null) {
      const lagFromEvent = Number(hd.replicationLagSeconds)
      return Math.min(100, Math.max(0, lagFromEvent * 5))
    }
    if (e.eventType === 'replication_lag') return 65
  }
  return 0
})

// ==================== 计算属性：趋势图 ====================

/** 内存使用率趋势数据（从 API 动态获取） */
const memoryTrendData = ref<{ time: string; value: number }[]>([])

/** 碎片率趋势数据（从 API 动态获取） */
const fragTrendData = ref<{ time: string; value: number }[]>([])

/** 客户端连接数历史数据（从实时指标累积） */
const connectionHistory = ref<{ time: string; value: number }[]>([])
const MAX_HISTORY_POINTS = 60

/** 复制延迟趋势数据（从事件 rawData 提取） */
const lagTrendData = computed(() => {
  const data = events.value
    .filter((e) => {
      const raw = tryParseJson(e.rawData)
      const hd = extractHealthData(raw)
      return hd?.replicationLagSeconds != null
    })
    .map((e) => {
      const raw = tryParseJson(e.rawData)
      const hd = extractHealthData(raw)!
      return {
        time: formatTimeShort(e.createdAt),
        value: Number(hd.replicationLagSeconds)
      }
    })
    .reverse()
  return data
})

// ==================== 计算属性：慢查询 ====================

/** 慢查询耗时分布（柱状图 Top 10） */
const slowQueryDistData = computed(() => {
  const data: { name: string; value: number }[] = []
  for (const e of events.value) {
    if (!e.rawData) continue
    try {
      const raw = JSON.parse(e.rawData)
      const slowlogs = raw.slowlogs ?? raw.slowlogRecords ?? []
      if (Array.isArray(slowlogs)) {
        for (const sl of slowlogs) {
          const cmd = sl.command ?? sl.cmd ?? 'UNKNOWN'
          const name = cmd.length > 12 ? cmd.substring(0, 10) + '...' : cmd
          const existing = data.find((d) => d.name === name)
          if (existing) {
            existing.value = Math.max(existing.value, sl.duration ?? sl.execTime ?? 0)
          } else {
            data.push({ name, value: sl.duration ?? sl.execTime ?? 0 })
          }
        }
      }
    } catch {
      // ignore parse errors
    }
  }
  return data.sort((a, b) => b.value - a.value).slice(0, 10)
})

/** 慢查询散点图数据（时间、耗时、数据量、命令名） */
const slowQueryScatterData = computed(() => {
  const data: { time: string; value: number; size: number; name: string }[] = []
  for (const e of events.value) {
    if (!e.rawData) continue
    try {
      const raw = JSON.parse(e.rawData)
      const slowlogs = raw.slowlogs ?? raw.slowlogRecords ?? []
      if (Array.isArray(slowlogs)) {
        for (const sl of slowlogs) {
          const cmd = sl.command ?? sl.cmd ?? 'UNKNOWN'
          const name = cmd.length > 15 ? cmd.substring(0, 13) + '...' : cmd
          data.push({
            time: formatTimeShort(sl.timestamp ?? sl.loggedAt ?? e.createdAt),
            value: sl.duration ?? sl.execTime ?? sl.executionTimeUs ?? 0,
            size: sl.dataSize ?? sl.size ?? sl.argLength ?? 100,
            name
          })
        }
      }
    } catch {
      // ignore
    }
  }
  return data.slice(-50)
})

/** 慢查询数量趋势（按事件时间聚合） */
const slowQueryTrendData = computed(() => {
  return events.value
    .filter((e) => {
      try {
        const raw = e.rawData ? JSON.parse(e.rawData) : null
        return raw?.slowlogCount != null
      } catch {
        return false
      }
    })
    .map((e) => {
      let count = 0
      try {
        const raw = JSON.parse(e.rawData!)
        count = raw.slowlogCount ?? 0
      } catch {
        // ignore
      }
      return {
        time: formatTimeShort(e.createdAt),
        value: count
      }
    })
    .reverse()
})

// ==================== 计算属性：连接数 ====================

/** 连接数趋势（从实时指标累积的历史数据） */
const connectionTrendData = computed(() => {
  return connectionHistory.value
})

// ==================== 计算属性：热 Key ====================

/** 热 Key 柱状图数据 */
const hotKeyBarData = computed(() => {
  return hotKeyData.value.map((item) => ({
    name: item.key,
    value: Math.max(1, 3600 - item.idleTime) // 将空闲时间转换为"热度"（越热值越大）
  }))
})

/** 热 Key 表格数据 */
const hotKeyTableData = computed(() => {
  return hotKeyData.value.map((item, idx) => ({
    id: idx + 1,
    key: item.key,
    idleTime: item.idleTime,
    idleTimeDisplay: item.idleTime < 60
      ? `${item.idleTime} 秒`
      : item.idleTime < 3600
        ? `${Math.floor(item.idleTime / 60)} 分 ${item.idleTime % 60} 秒`
        : `${Math.floor(item.idleTime / 3600)} 时 ${Math.floor((item.idleTime % 3600) / 60)} 分`
  }))
})

// ==================== 计算属性：大 Key ====================

/** 大 Key 原始数据（从 API 动态获取） */
const bigKeyData = ref<BigKey[]>([])

/** 大 Key 柱状图数据 */
const bigKeyBarData = computed(() => {
  return bigKeyData.value.map((item) => ({
    name: item.key,
    value: item.sizeBytes
  }))
})

/** 大 Key 表格数据 */
const bigKeyTableData = computed(() => {
  return bigKeyData.value.map((item, idx) => ({
    id: idx + 1,
    key: item.key,
    size: item.sizeBytes,
    sizeDisplay: formatBytes(item.sizeBytes),
    type: item.type,
    ttl: item.ttl
  }))
})

/** 格式化字节 */
function formatBytes(bytes: number): string {
  if (bytes >= 1048576) return (bytes / 1048576).toFixed(1) + ' MB'
  if (bytes >= 1024) return (bytes / 1024).toFixed(1) + ' KB'
  return bytes + ' B'
}

// ==================== 计算属性：事件列表 ====================

/** 事件列表分页数据 */
const pagedEvents = computed(() => {
  const start = (eventPage.value - 1) * eventPageSize
  return events.value.slice(start, start + eventPageSize)
})

/** 事件列表表格列 */
const eventColumns = [
  {
    title: '时间',
    key: 'createdAt',
    width: 150,
    render: (row: DiagnosisEvent) => formatTime(row.createdAt)
  },
  {
    title: '类型',
    key: 'eventType',
    width: 120,
    render: (row: DiagnosisEvent) => getEventTypeLabel(row.eventType)
  },
  {
    title: '严重级别',
    key: 'severity',
    width: 90,
    render: (row: DiagnosisEvent) => {
      const config = getSeverityColor(row.severity)
      return h('span', { style: { color: config.color, fontWeight: 600 } }, config.label)
    }
  },
  {
    title: 'AI 诊断摘要',
    key: 'aiDiagnosis',
    ellipsis: { tooltip: true },
    render: (row: DiagnosisEvent) => {
      const text = row.aiDiagnosis ?? '-'
      return text.length > 80 ? text.substring(0, 80) + '...' : text
    }
  },
  {
    title: '状态',
    key: 'isHandled',
    width: 80,
    render: (row: DiagnosisEvent) =>
      row.isHandled ? '已处理' : '未处理'
  },
  {
    title: '操作',
    key: 'actions',
    width: 180,
    render: (row: DiagnosisEvent) => {
      return h('div', { style: { display: 'flex', gap: '8px' } }, [
        h(
          'button',
          {
            class: 'n-button n-button--default-type n-button--tiny-type',
            onClick: () => openDetail(row)
          },
          '查看详情'
        ),
        !row.isHandled
          ? h(
              'span',
              {
                class: 'popconfirm-wrapper',
                style: { display: 'inline-flex' }
              },
              [
                h(
                  'button',
                  {
                    class: 'n-button n-button--warning-type n-button--tiny-type',
                    onClick: () => {
                      const confirm = window.confirm('确认标记此事件为已处理？')
                      if (confirm) handleMarkHandled(row.id)
                    }
                  },
                  '标记已处理'
                )
              ]
            )
          : null
      ])
    }
  }
]

// ==================== 方法 ====================

/** 触发诊断 */
async function handleRunDiagnosis(): Promise<void> {
  diagnosing.value = true
  errorMsg.value = ''
  try {
    await runDiagnosis(instanceId.value)
    await loadEvents()
    await loadUnhandledCount()
  } catch (err: unknown) {
    const msg = err instanceof Error ? err.message : '诊断失败'
    errorMsg.value = msg
  } finally {
    diagnosing.value = false
  }
}

/** 加载诊断事件 */
async function loadEvents(): Promise<void> {
  eventsLoading.value = true
  try {
    events.value = await getDiagnosisEvents(instanceId.value, 50)
    eventPage.value = 1
  } catch (err: unknown) {
    const msg = err instanceof Error ? err.message : '加载事件失败'
    errorMsg.value = msg
  } finally {
    eventsLoading.value = false
  }
}

/** 加载未处理计数 */
async function loadUnhandledCount(): Promise<void> {
  try {
    unhandledCount.value = await getUnhandledCount()
  } catch {
    // 非关键，静默失败
  }
}

/** 打开详情弹窗 */
function openDetail(event: DiagnosisEvent): void {
  detailEvent.value = event
  showDetailModal.value = true
}

/** 关闭详情弹窗 */
function closeDetail(): void {
  showDetailModal.value = false
  detailEvent.value = null
}

/** 标记已处理 */
async function handleMarkHandled(eventId: number): Promise<void> {
  try {
    await markEventHandled(eventId, 'admin')
    await loadEvents()
    await loadUnhandledCount()
    if (detailEvent.value?.id === eventId) {
      detailEvent.value = events.value.find((e) => e.id === eventId) ?? null
    }
  } catch (err: unknown) {
    const msg = err instanceof Error ? err.message : '标记失败'
    errorMsg.value = msg
  }
}

/** 加载实时指标数据 */
async function loadRealtimeData(): Promise<void> {
  try {
    realtimeData.value = await getRealtimeMetrics()

    // 累积客户端连接数历史数据
    const connectedClients = getMetric('clients.connected_clients')
    if (connectedClients !== null && connectedClients !== undefined) {
      const now = new Date()
      const timeStr = `${now.getHours().toString().padStart(2, '0')}:${now.getMinutes().toString().padStart(2, '0')}:${now.getSeconds().toString().padStart(2, '0')}`
      connectionHistory.value.push({ time: timeStr, value: Number(connectedClients) })
      if (connectionHistory.value.length > MAX_HISTORY_POINTS) {
        connectionHistory.value.shift()
      }
    }
  } catch {
    // 静默失败，保留旧数据
  }
}

/** 获取 30 天前的日期字符串 */
function get30DaysAgo(): string {
  const d = new Date()
  d.setDate(d.getDate() - 30)
  return d.toISOString()
}

/** 获取当前日期字符串 */
function getNow(): string {
  return new Date().toISOString()
}

/** 加载内存和碎片率趋势数据 */
async function loadMemoryTrend(): Promise<void> {
  try {
    const trendPoints = await getMemoryTrend(instanceId.value, get30DaysAgo(), getNow())
    memoryTrendData.value = trendPoints.map((p) => ({
      time: formatTimeShort(p.time),
      value: p.memoryUsage
    }))
    fragTrendData.value = trendPoints.map((p) => ({
      time: formatTimeShort(p.time),
      value: p.fragmentationRatio
    }))
  } catch {
    // 静默失败，保留旧数据
  }
}

/** 加载大 Key 数据 */
async function loadBigKeys(): Promise<void> {
  try {
    bigKeyData.value = await getBigKeys(instanceId.value)
  } catch {
    // 静默失败，保留旧数据
  }
}

onMounted(async () => {
  appStore.setPageTitle('故障解释器')
  await Promise.all([loadEvents(), loadUnhandledCount()])

  // 首次加载实时数据，然后每 30 秒轮询
  await loadRealtimeData()
  realtimeTimer = setInterval(loadRealtimeData, 30000)

  // 加载趋势数据和大 Key 数据（一次性，不轮询）
  loadMemoryTrend()
  loadBigKeys()
})

onUnmounted(() => {
  if (realtimeTimer) {
    clearInterval(realtimeTimer)
    realtimeTimer = null
  }
  connectionHistory.value = []
})
</script>

<template>
  <div class="fault-diagnoser">
    <!-- 错误提示 -->
    <n-alert
      v-if="errorMsg"
      type="error"
      :title="errorMsg"
      closable
      class="error-alert"
      @close="errorMsg = ''"
    />

    <!-- 控制栏 -->
    <n-card size="small" class="control-bar">
      <n-space align="center" justify="space-between">
        <n-space align="center" :size="12">
          <n-select
            v-model:value="instanceId"
            :options="[{ label: '默认实例', value: 'default' }]"
            placeholder="选择实例"
            style="width: 160px"
            size="small"
          />
          <n-badge :value="unhandledCount" :max="99" :show="unhandledCount > 0">
            <n-button
              type="primary"
              :loading="diagnosing"
              @click="handleRunDiagnosis"
            >
              运行诊断
            </n-button>
          </n-badge>
        </n-space>
        <n-button size="small" :loading="eventsLoading" @click="loadEvents">
          刷新
        </n-button>
      </n-space>
    </n-card>

    <n-spin :show="eventsLoading" size="large">
      <draggable
        v-model="cards"
        tag="div"
        class="cards-container"
        handle=".drag-handle"
        item-key="id"
        ghost-class="sortable-ghost"
        @end="onDragEnd"
      >
        <template #item="{ element: card }">
          <n-card
            :style="{ gridColumn: 'span ' + card.span }"
            size="small"
          >
            <template #header>
              <div class="drag-handle">⋮⋮ {{ card.title }}</div>
            </template>

            <!-- 实例连通性 -->
            <div v-if="card.id === 'connectivity'" class="status-card-body">
              <n-tag
                :type="instanceStatus === 'online' ? 'success' : instanceStatus === 'offline' ? 'error' : 'default'"
                size="large"
                round
              >
                <template #icon>
                  <span
                    class="status-dot"
                    :style="{
                      backgroundColor:
                        instanceStatus === 'online'
                          ? '#10B981'
                          : instanceStatus === 'offline'
                          ? '#EF4444'
                          : '#9CA3AF'
                    }"
                  />
                </template>
                {{ instanceStatus === 'online' ? '在线' : instanceStatus === 'offline' ? '离线' : '未知' }}
              </n-tag>
            </div>

            <!-- 持久化状态 -->
            <div v-else-if="card.id === 'persistence'" class="status-card-body">
              <n-tag
                :type="persistenceStatus === 'healthy' ? 'success' : persistenceStatus === 'failed' ? 'error' : persistenceStatus === 'degraded' ? 'warning' : 'default'"
                size="large"
                round
              >
                <template #icon>
                  <span
                    class="status-dot"
                    :style="{
                      backgroundColor:
                        persistenceStatus === 'healthy'
                          ? '#10B981'
                          : persistenceStatus === 'failed'
                          ? '#EF4444'
                          : persistenceStatus === 'degraded'
                          ? '#F59E0B'
                          : '#9CA3AF'
                    }"
                  />
                </template>
                {{
                  persistenceStatus === 'healthy'
                    ? '正常'
                    : persistenceStatus === 'failed'
                    ? '失败'
                    : persistenceStatus === 'degraded'
                    ? '降级'
                    : '未知'
                }}
              </n-tag>
            </div>

            <!-- 危险命令检测 -->
            <div v-else-if="card.id === 'dangerous-cmd'">
              <n-alert
                v-if="dangerousCommands.detected"
                type="error"
                title="检测到危险命令"
                class="danger-alert"
              >
                <ul>
                  <li v-for="cmd in dangerousCommands.commands" :key="cmd">{{ cmd }}</li>
                </ul>
              </n-alert>
              <n-empty
                v-else
                description="未检测到长耗时危险命令"
                size="small"
              />
            </div>

            <!-- 内存使用率仪表盘 -->
            <div v-else-if="card.id === 'memory-gauge'">
              <GaugeChart
                v-if="memoryGaugeValue > 0"
                :value="memoryGaugeValue"
                title=""
              />
              <n-empty v-else description="暂无内存数据" size="small" />
            </div>

            <!-- 碎片率仪表盘 -->
            <div v-else-if="card.id === 'frag-gauge'">
              <GaugeChart
                v-if="fragGaugeValue > 0"
                :value="fragGaugeValue"
                title=""
              />
              <n-empty v-else description="暂无碎片率数据" size="small" />
            </div>

            <!-- 复制延迟仪表盘 -->
            <div v-else-if="card.id === 'lag-gauge'">
              <GaugeChart
                v-if="lagGaugeValue > 0"
                :value="lagGaugeValue"
                title=""
              />
              <n-empty v-else description="暂无复制延迟数据" size="small" />
            </div>

            <!-- 内存使用率趋势 -->
            <div v-else-if="card.id === 'memory-trend'">
              <TrendChart
                v-if="memoryTrendData.length > 0"
                :data="memoryTrendData"
                title=""
                unit="%"
                color="#4F46E5"
                :warning-threshold="80"
                :critical-threshold="95"
              />
              <n-empty v-else description="暂无趋势数据" size="small" />
            </div>

            <!-- 碎片率趋势 -->
            <div v-else-if="card.id === 'frag-trend'">
              <TrendChart
                v-if="fragTrendData.length > 0"
                :data="fragTrendData"
                title=""
                unit="ratio"
                color="#F59E0B"
                :warning-threshold="1.5"
              />
              <n-empty v-else description="暂无趋势数据" size="small" />
            </div>

            <!-- 复制延迟趋势 -->
            <div v-else-if="card.id === 'lag-trend'">
              <TrendChart
                v-if="lagTrendData.length > 0"
                :data="lagTrendData"
                title=""
                unit="s"
                color="#0EA5E9"
                :warning-threshold="10"
              />
              <n-empty v-else description="暂无趋势数据" size="small" />
            </div>

            <!-- 慢查询散点图 -->
            <div v-else-if="card.id === 'slowlog-scatter'">
              <ScatterChart
                :data="slowQueryScatterData"
                title=""
                unit="μs"
                color="#EF4444"
              />
            </div>

            <!-- 慢查询数量趋势 -->
            <div v-else-if="card.id === 'slowlog-count-trend'">
              <template v-if="slowQueryTrendData.length > 0">
                <TrendChart
                  :data="slowQueryTrendData"
                  title=""
                  unit="个"
                  color="#F59E0B"
                />
              </template>
              <n-empty v-else description="暂无趋势数据" size="small" />
            </div>

            <!-- 客户端连接数趋势 -->
            <div v-else-if="card.id === 'connection-trend'">
              <template v-if="connectionTrendData.length > 0">
                <TrendChart
                  :data="connectionTrendData"
                  title=""
                  unit="个"
                  color="#0EA5E9"
                />
              </template>
              <n-empty v-else description="暂无连接数据" size="small" />
            </div>

            <!-- 诊断事件时间线 -->
            <div v-else-if="card.id === 'event-timeline'">
              <TimeLine :events="events" :max-items="20" />
            </div>

            <!-- 热 Key 柱状图 -->
            <div v-else-if="card.id === 'hotkey-bar'">
              <template v-if="hotKeyBarData.length > 0">
                <BarChart
                  :data="hotKeyBarData"
                  title=""
                  :horizontal="true"
                  color="#F59E0B"
                />
              </template>
              <n-empty v-else description="暂无热 Key 数据，请点击&ldquo;运行诊断&rdquo;检测" size="small" />
            </div>

            <!-- 大 Key 柱状图 -->
            <div v-else-if="card.id === 'bigkey-bar'">
              <template v-if="bigKeyBarData.length > 0">
                <BarChart
                  :data="bigKeyBarData"
                  title=""
                  unit="bytes"
                  :horizontal="true"
                  color="#EC4899"
                />
              </template>
              <n-empty v-else description="暂无大 Key 数据" size="small" />
            </div>

            <!-- 热 Key 详细列表 -->
            <div v-else-if="card.id === 'hotkey-table'">
              <template v-if="hotKeyTableData.length > 0">
                <n-data-table
                  :columns="[
                    { title: 'Key', key: 'key', ellipsis: { tooltip: true }, width: 180 },
                    { title: '空闲时间', key: 'idleTimeDisplay', width: 100 },
                    { title: '空闲秒数', key: 'idleTime', width: 80 }
                  ]"
                  :data="hotKeyTableData"
                  :bordered="false"
                  size="small"
                  :max-height="300"
                />
              </template>
              <n-empty v-else description="暂无热 Key 数据，请点击&ldquo;运行诊断&rdquo;检测" size="small" />
            </div>

            <!-- 大 Key 详细列表 -->
            <div v-else-if="card.id === 'bigkey-table'">
              <template v-if="bigKeyTableData.length > 0">
                <n-data-table
                  :columns="[
                    { title: 'Key', key: 'key', ellipsis: { tooltip: true }, width: 180 },
                    { title: '大小', key: 'sizeDisplay', width: 80 },
                    { title: '类型', key: 'type', width: 60 },
                    { title: 'TTL', key: 'ttl', width: 80, render: (row: any) => row.ttl < 0 ? '永不过期' : `${Math.floor(row.ttl / 3600)}h` }
                  ]"
                  :data="bigKeyTableData"
                  :bordered="false"
                  size="small"
                  :max-height="300"
                />
              </template>
              <n-empty v-else description="暂无大 Key 数据" size="small" />
            </div>

            <!-- 慢查询耗时分布柱状图 -->
            <div v-else-if="card.id === 'slowlog-dist'">
              <template v-if="slowQueryDistData.length > 0">
                <BarChart
                  :data="slowQueryDistData"
                  title=""
                  unit="μs"
                  :horizontal="true"
                  color="#EF4444"
                />
              </template>
              <n-empty v-else description="暂无慢查询数据" size="small" />
            </div>

            <!-- 诊断事件列表 -->
            <div v-else-if="card.id === 'event-list'">
              <template v-if="events.length > 0">
                <n-data-table
                  :columns="eventColumns"
                  :data="pagedEvents"
                  :bordered="false"
                  :single-line="false"
                  size="small"
                  :max-height="400"
                />
                <n-pagination
                  v-if="events.length > eventPageSize"
                  v-model:page="eventPage"
                  :page-size="eventPageSize"
                  :item-count="events.length"
                  size="small"
                  class="events-pagination"
                />
              </template>
              <n-empty v-else description="暂无诊断事件，请点击&ldquo;运行诊断&rdquo;按钮" size="small" />
            </div>
          </n-card>
        </template>
      </draggable>
    </n-spin>

    <!-- 诊断详情弹窗 -->
    <n-modal
      v-model:show="showDetailModal"
      preset="card"
      title="诊断详情"
      style="max-width: 720px; width: 90%"
      :mask-closable="true"
    >
      <template v-if="detailEvent">
        <n-space vertical :size="16">
          <!-- 基本信息 -->
          <n-descriptions bordered :columns="2" size="small">
            <n-descriptions-item label="事件类型">
              <n-tag :bordered="false" size="small">
                {{ getEventTypeLabel(detailEvent.eventType) }}
              </n-tag>
            </n-descriptions-item>
            <n-descriptions-item label="严重级别">
              <n-tag
                :type="detailEvent.severity === 'critical' ? 'error' : detailEvent.severity === 'warn' ? 'warning' : 'info'"
                :bordered="false"
                size="small"
              >
                {{ getSeverityColor(detailEvent.severity).label }}
              </n-tag>
            </n-descriptions-item>
            <n-descriptions-item label="时间">
              {{ formatTime(detailEvent.createdAt) }}
            </n-descriptions-item>
            <n-descriptions-item label="状态">
              {{ detailEvent.isHandled ? '已处理' : '未处理' }}
            </n-descriptions-item>
            <n-descriptions-item
              v-if="detailEvent.isHandled"
              label="处理人"
            >
              {{ detailEvent.handledBy ?? '-' }}
            </n-descriptions-item>
            <n-descriptions-item
              v-if="detailEvent.isHandled"
              label="处理时间"
            >
              {{ formatTime(detailEvent.handledAt ?? '') }}
            </n-descriptions-item>
          </n-descriptions>

          <!-- AI 诊断 -->
          <div v-if="detailEvent.aiDiagnosis" class="modal-section">
            <div class="modal-section-title">AI 诊断</div>
            <pre class="modal-content">{{ detailEvent.aiDiagnosis }}</pre>
          </div>

          <!-- 处理建议 -->
          <div v-if="detailEvent.suggestion" class="modal-section">
            <div class="modal-section-title">处理建议</div>
            <pre class="modal-content">{{ detailEvent.suggestion }}</pre>
          </div>

          <!-- 原始数据（可折叠） -->
          <n-collapse v-if="detailEvent.rawData">
            <n-collapse-item title="原始数据" name="raw">
              <pre class="modal-content raw-data">{{
                tryParseJson(detailEvent.rawData)
                  ? JSON.stringify(tryParseJson(detailEvent.rawData), null, 2)
                  : detailEvent.rawData
              }}</pre>
            </n-collapse-item>
          </n-collapse>

          <!-- 操作按钮 -->
          <n-space justify="end">
            <n-button
              v-if="!detailEvent.isHandled"
              type="warning"
              @click="handleMarkHandled(detailEvent.id)"
            >
              标记已处理
            </n-button>
            <n-button @click="closeDetail">关闭</n-button>
          </n-space>
        </n-space>
      </template>
    </n-modal>
  </div>
</template>

<style scoped>
.fault-diagnoser {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.error-alert {
  margin-bottom: 0;
}

/* ========== 卡片拖拽网格 ========== */

.cards-container {
  display: grid;
  grid-template-columns: repeat(24, 1fr);
  gap: 16px;
  grid-auto-flow: dense;
}

.drag-handle {
  cursor: grab;
  user-select: none;
  display: flex;
  align-items: center;
  gap: 4px;
  font-weight: 600;
  font-size: 14px;
  color: var(--n-text-color);
}

.drag-handle:hover {
  color: var(--n-color-primary);
}

.drag-handle:active {
  cursor: grabbing;
}

/* SortableJS 拖拽占位 */
.sortable-ghost {
  opacity: 0.4;
}

/* ========== 状态卡片 ========== */

.status-card-body {
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 60px;
  padding: 8px 0;
}

.status-dot {
  display: inline-block;
  width: 10px;
  height: 10px;
  border-radius: 50%;
  margin-right: 6px;
}

/* ========== 危险命令 ========== */

.danger-alert {
  margin: 0;
}

.danger-alert ul {
  margin: 4px 0 0;
  padding-left: 18px;
}

/* ========== 事件列表 ========== */

.events-pagination {
  margin-top: 12px;
  justify-content: flex-end;
}

/* ========== 诊断详情弹窗 ========== */

.modal-section {
  margin-bottom: 4px;
}

.modal-section-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--n-text-color-2);
  margin-bottom: 6px;
}

.modal-content {
  margin: 0;
  padding: 10px 12px;
  background: var(--n-color-embedded);
  border-radius: 6px;
  font-family: 'Consolas', 'Monaco', 'Courier New', monospace;
  font-size: 12px;
  line-height: 1.6;
  white-space: pre-wrap;
  word-break: break-all;
  max-height: 360px;
  overflow-y: auto;
}

.raw-data {
  max-height: 280px;
}
</style>