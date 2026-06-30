<script setup lang="ts">
/**
 * 诊断事件时间轴组件。
 * <p>
 * 基于 Naive UI n-timeline 渲染诊断事件，不同 severity 使用不同图标和颜色。
 * 点击事件可展开查看 AI 诊断详情、处理建议和原始数据。
 * </p>
 */
import { ref } from 'vue'
import type { DiagnosisEvent } from '@/api/fault'

interface Props {
  /** 诊断事件列表 */
  events: DiagnosisEvent[]
  /** 最大显示条数 */
  maxItems?: number
}

const props = withDefaults(defineProps<Props>(), {
  maxItems: 20
})

/** 展开的事件 ID 集合 */
const expandedIds = ref<Set<number>>(new Set())

/** 显示的事件（限制数量） */
const displayEvents = () => props.events.slice(0, props.maxItems)

/** 切换事件展开 */
function toggleExpand(eventId: number): void {
  const newSet = new Set(expandedIds.value)
  if (newSet.has(eventId)) {
    newSet.delete(eventId)
  } else {
    newSet.add(eventId)
  }
  expandedIds.value = newSet
}

/** 是否已展开 */
function isExpanded(eventId: number): boolean {
  return expandedIds.value.has(eventId)
}

/** 严重级别配置 */
function getSeverityConfig(severity: string) {
  switch (severity) {
    case 'critical':
      return { color: '#EF4444', icon: '⚠', label: '严重' }
    case 'warn':
      return { color: '#F59E0B', icon: '⚡', label: '警告' }
    case 'info':
    default:
      return { color: '#0EA5E9', icon: 'ℹ', label: '信息' }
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

/** 格式化时间 */
function formatTime(iso: string): string {
  if (!iso) return '-'
  const d = new Date(iso)
  const pad = (n: number) => n.toString().padStart(2, '0')
  return `${d.getMonth() + 1}/${d.getDate()} ${pad(d.getHours())}:${pad(d.getMinutes())}`
}

/** 尝试解析 rawData 为 JSON */
function tryParseJson(raw: string | null): unknown | null {
  if (!raw) return null
  try {
    return JSON.parse(raw)
  } catch {
    return null
  }
}
</script>

<template>
  <div class="timeline">
    <template v-if="displayEvents().length > 0">
      <n-timeline>
        <n-timeline-item
          v-for="event in displayEvents()"
          :key="event.id"
          :color="getSeverityConfig(event.severity).color"
          :time="formatTime(event.createdAt)"
        >
          <template #header>
            <div
              class="timeline-header"
              :style="{ color: getSeverityConfig(event.severity).color }"
              @click="toggleExpand(event.id)"
            >
              <span class="severity-icon">
                {{ getSeverityConfig(event.severity).icon }}
              </span>
              <span class="event-type">
                {{ getEventTypeLabel(event.eventType) }}
              </span>
              <n-tag
                :type="event.severity === 'critical' ? 'error' : event.severity === 'warn' ? 'warning' : 'info'"
                size="tiny"
                :bordered="false"
              >
                {{ getSeverityConfig(event.severity).label }}
              </n-tag>
              <n-tag
                v-if="event.isHandled"
                type="success"
                size="tiny"
                :bordered="false"
              >
                已处理
              </n-tag>
              <span class="expand-icon">
                {{ isExpanded(event.id) ? '▾' : '▸' }}
              </span>
            </div>
          </template>

          <!-- 展开详情 -->
          <template v-if="isExpanded(event.id)">
            <div class="timeline-detail">
              <div v-if="event.aiDiagnosis" class="detail-section">
                <div class="detail-label">AI 诊断</div>
                <pre class="detail-content">{{ event.aiDiagnosis }}</pre>
              </div>
              <div v-if="event.suggestion" class="detail-section">
                <div class="detail-label">处理建议</div>
                <pre class="detail-content">{{ event.suggestion }}</pre>
              </div>
              <div v-if="event.rawData" class="detail-section">
                <div class="detail-label">原始数据</div>
                <pre class="detail-content raw-data">{{ tryParseJson(event.rawData) ? JSON.stringify(tryParseJson(event.rawData), null, 2) : event.rawData }}</pre>
              </div>
              <div v-if="event.isHandled" class="detail-section">
                <div class="detail-label">处理信息</div>
                <span class="detail-text">
                  处理人：{{ event.handledBy ?? '-' }}，
                  处理时间：{{ formatTime(event.handledAt ?? '') }}
                </span>
              </div>
            </div>
          </template>
        </n-timeline-item>
      </n-timeline>
    </template>
    <n-empty v-else description="暂无诊断事件" size="small" />
  </div>
</template>

<style scoped>
.timeline {
  max-height: 600px;
  overflow-y: auto;
}

.timeline-header {
  display: flex;
  align-items: center;
  gap: 6px;
  cursor: pointer;
  user-select: none;
  padding: 2px 0;
  font-size: 13px;
  flex-wrap: wrap;
}

.timeline-header:hover {
  opacity: 0.8;
}

.severity-icon {
  font-size: 14px;
}

.event-type {
  font-weight: 500;
}

.expand-icon {
  font-size: 11px;
  margin-left: auto;
  color: var(--n-text-color-3);
}

.timeline-detail {
  margin-top: 8px;
  padding: 8px 0;
}

.detail-section {
  margin-bottom: 8px;
}

.detail-label {
  font-size: 12px;
  font-weight: 600;
  color: var(--n-text-color-2);
  margin-bottom: 4px;
}

.detail-content {
  margin: 0;
  padding: 8px 10px;
  background: var(--n-color-embedded);
  border-radius: 6px;
  font-family: 'Consolas', 'Monaco', 'Courier New', monospace;
  font-size: 12px;
  line-height: 1.5;
  white-space: pre-wrap;
  word-break: break-all;
  max-height: 200px;
  overflow-y: auto;
}

.raw-data {
  max-height: 150px;
  font-size: 11px;
}

.detail-text {
  font-size: 12px;
  color: var(--n-text-color-3);
}
</style>