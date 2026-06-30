<script setup lang="ts">
/**
 * 仪表板总览页面。
 * <p>
 * 展示 Redis 实例总览：统计卡片（实例数/总内存/总 Key 数/未处理事件）、
 * 健康评分仪表盘、内存分布环形图、最近诊断事件列表。
 * 数据通过 API 从后端实时获取。
 * </p>
 */
import { ref, onMounted, h } from 'vue'
import { useAppStore } from '@/stores/app'
import StatCard from '@/components/common/StatCard.vue'
import GaugeChart from '@/components/charts/GaugeChart.vue'
import PieChart from '@/components/charts/PieChart.vue'
import {
  getDashboardOverview,
  type DashboardOverview,
  type RecentDiagnosisEvent
} from '@/api/dashboard'
import { severityMap, severityColorMap } from '@/utils/formatters'

const appStore = useAppStore()

/** 加载状态 */
const loading = ref(true)

/** 仪表板数据 */
const overview = ref<DashboardOverview | null>(null)

/** 错误消息 */
const errorMsg = ref('')

/** 内存分布数据（环形图） */
const memoryDistribution = ref<{ name: string; value: number }[]>([])

/** 最近事件表格列定义 */
const eventColumns = [
  { title: '时间', key: 'createdAt', width: 180, render: (row: RecentDiagnosisEvent) => formatTime(row.createdAt) },
  { title: '事件类型', key: 'eventType', width: 120 },
  {
    title: '严重级别',
    key: 'severity',
    width: 100,
    render: (row: RecentDiagnosisEvent) => {
      const label = severityMap[row.severity] || row.severity
      const color = severityColorMap[row.severity] || '#999'
      return { children: [h('span', { style: { color } }, label)] }
    }
  },
  { title: '诊断摘要', key: 'aiDiagnosis', ellipsis: { tooltip: true } }
]

/** 格式化 ISO 时间字符串为简短格式 */
function formatTime(iso: string): string {
  if (!iso) return '-'
  const d = new Date(iso)
  return d.toLocaleString('zh-CN', {
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit'
  })
}

onMounted(async () => {
  appStore.setPageTitle('仪表板总览')
  await fetchData()
})

/** 获取仪表板数据 */
async function fetchData(): Promise<void> {
  loading.value = true
  errorMsg.value = ''
  try {
    const data = await getDashboardOverview()
    overview.value = data

    // 构建内存分布数据（后端暂未返回分布，预留接口）
    memoryDistribution.value = [
      { name: '默认实例', value: Math.round(data.totalMemory / (1024 * 1024)) }
    ]
  } catch (err: unknown) {
    const message = err instanceof Error ? err.message : '获取仪表板数据失败'
    errorMsg.value = message
  } finally {
    loading.value = false
  }
}

</script>

<template>
  <div class="dashboard">
    <!-- 加载状态 -->
    <n-spin :show="loading" size="large">
      <!-- 错误状态 -->
      <n-alert
        v-if="errorMsg"
        type="error"
        :title="errorMsg"
        closable
        class="dashboard-error"
      />

      <!-- 仪表板内容 -->
      <template v-if="overview">
        <!-- 统计卡片行 -->
        <n-grid :cols="4" :x-gap="16" :y-gap="16" responsive="screen">
          <n-grid-item>
            <StatCard
              title="实例数"
              :value="overview.instanceCount"
              color="#4F46E5"
              suffix="个"
            />
          </n-grid-item>
          <n-grid-item>
            <StatCard
              title="总内存"
              :value="Math.round(overview.totalMemory / (1024 * 1024))"
              color="#10B981"
              suffix="MB"
            />
          </n-grid-item>
          <n-grid-item>
            <StatCard
              title="总 Key 数"
              :value="overview.totalKeys"
              color="#0EA5E9"
              suffix="个"
            />
          </n-grid-item>
          <n-grid-item>
            <StatCard
              title="未处理事件"
              :value="overview.unhandledEvents"
              :color="overview.unhandledEvents > 0 ? '#EF4444' : '#10B981'"
              suffix="条"
            />
          </n-grid-item>
        </n-grid>

        <!-- 图表行：仪表盘 + 环形图 -->
        <n-grid :cols="2" :x-gap="16" :y-gap="16" class="chart-row">
          <n-grid-item>
            <n-card>
              <GaugeChart
                :value="overview.healthScore"
                title="整体健康评分"
              />
            </n-card>
          </n-grid-item>
          <n-grid-item>
            <n-card>
              <PieChart
                :data="memoryDistribution"
                title="实例内存分布"
              />
            </n-card>
          </n-grid-item>
        </n-grid>

        <!-- 最近诊断事件 -->
        <n-card title="最近诊断事件" class="events-section">
          <n-data-table
            v-if="overview.recentEvents.length > 0"
            :columns="eventColumns"
            :data="overview.recentEvents"
            :bordered="false"
            :single-line="false"
            size="small"
          />
          <n-empty v-else description="暂无诊断事件" />
        </n-card>
      </template>

      <!-- 空状态 -->
      <n-empty v-if="!loading && !errorMsg && !overview" description="暂无仪表板数据" />
    </n-spin>
  </div>
</template>

<style scoped>
.dashboard {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.dashboard-error {
  margin-bottom: 16px;
}

.chart-row {
  margin-top: 0;
}

.events-section {
  margin-top: 0;
}
</style>