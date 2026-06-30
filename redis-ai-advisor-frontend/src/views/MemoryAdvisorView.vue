<script setup lang="ts">
/**
 * 内存优化顾问页面。
 * <p>
 * 展示 Redis 内存使用趋势、大 Key 分析和 AI 优化报告。
 * 包含控制栏、统计卡片、趋势图、双轴图、大 Key 分析区域和 AI 报告生成。
 * </p>
 */
import { ref, onMounted, computed } from 'vue'
import { useAppStore } from '@/stores/app'
import StatCard from '@/components/common/StatCard.vue'
import TrendChart from '@/components/charts/TrendChart.vue'
import BarChart from '@/components/charts/BarChart.vue'
import PieChart from '@/components/charts/PieChart.vue'
import {
  getMemorySnapshot,
  getMemoryTrend,
  getBigKeys,
  generateReport,
  type MemorySnapshotSummary,
  type TrendPoint,
  type BigKey
} from '@/api/memory'
import { formatBytes } from '@/utils/formatters'

const appStore = useAppStore()

// ==================== 状态 ====================

/** 当前实例 */
const instanceId = ref('default')

/** 时间范围 */
const dateRange = ref<[number, number] | null>([
  Date.now() - 7 * 24 * 60 * 60 * 1000,
  Date.now()
])

/** 加载状态 */
const loading = ref(true)
const trendLoading = ref(false)
const bigKeysLoading = ref(false)
const reportLoading = ref(false)

/** 错误消息 */
const errorMsg = ref('')

/** 内存快照汇总 */
const snapshot = ref<MemorySnapshotSummary | null>(null)

/** 趋势数据 */
const trendData = ref<TrendPoint[]>([])

/** 大 Key 列表 */
const bigKeys = ref<BigKey[]>([])

/** AI 报告 */
const report = ref('')

// ==================== 计算属性 ====================

/** 内存使用率趋势（单系列） */
const memoryUsageTrend = computed(() =>
  trendData.value.map((d) => ({ time: formatTimeShort(d.time), value: d.memoryUsage }))
)

/** 双轴趋势数据 */
const dualTrendData = computed(() =>
  trendData.value.map((d) => ({
    time: formatTimeShort(d.time),
    value1: d.usedMemoryBytes / (1024 * 1024),
    value2: d.fragmentationRatio
  }))
)

/** 大 Key 玫瑰图数据 */
const bigKeyPieData = computed(() =>
  bigKeys.value.map((bk) => ({
    name: bk.key.length > 20 ? bk.key.substring(0, 18) + '...' : bk.key,
    value: Math.round(bk.sizeBytes / (1024 * 1024))
  }))
)

/** Top 10 大 Key 柱状图数据 */
const bigKeyBarData = computed(() =>
  bigKeys.value.slice(0, 10).map((bk) => ({
    name: bk.key.length > 15 ? bk.key.substring(0, 13) + '...' : bk.key,
    value: Math.round(bk.sizeBytes / (1024 * 1024))
  }))
)

/** 大 Key 表格列定义 */
const bigKeyColumns = [
  { title: 'Key 名', key: 'key', ellipsis: { tooltip: true }, width: 250 },
  { title: '类型', key: 'type', width: 80 },
  {
    title: '大小',
    key: 'sizeBytes',
    width: 120,
    render: (row: BigKey) => formatBytes(row.sizeBytes)
  },
  {
    title: 'TTL',
    key: 'ttl',
    width: 100,
    render: (row: BigKey) => (row.ttl === -1 ? '永不过期' : `${row.ttl}s`)
  },
  { title: '元素数', key: 'elements', width: 80 }
]

// ==================== 方法 ====================

/** 格式化 ISO 时间为简短格式 */
function formatTimeShort(iso: string): string {
  if (!iso) return '-'
  const d = new Date(iso)
  return `${d.getMonth() + 1}/${d.getDate()} ${d.getHours().toString().padStart(2, '0')}:${d.getMinutes().toString().padStart(2, '0')}`
}

/** 获取 ISO 时间范围的字符串 */
function getTimeRange(): { from: string; to: string } {
  const [start, end] = dateRange.value ?? [Date.now() - 7 * 86400000, Date.now()]
  return {
    from: new Date(start).toISOString(),
    to: new Date(end).toISOString()
  }
}

/** 加载内存快照 */
async function loadSnapshot(): Promise<void> {
  try {
    snapshot.value = await getMemorySnapshot(instanceId.value)
  } catch (err: unknown) {
    const msg = err instanceof Error ? err.message : '获取内存快照失败'
    errorMsg.value = msg
  }
}

/** 加载趋势数据 */
async function loadTrend(): Promise<void> {
  trendLoading.value = true
  try {
    const { from, to } = getTimeRange()
    trendData.value = await getMemoryTrend(instanceId.value, from, to)
  } catch (err: unknown) {
    const msg = err instanceof Error ? err.message : '获取趋势数据失败'
    errorMsg.value = msg
  } finally {
    trendLoading.value = false
  }
}

/** 加载大 Key 数据 */
async function loadBigKeys(): Promise<void> {
  bigKeysLoading.value = true
  try {
    bigKeys.value = await getBigKeys(instanceId.value)
  } catch (err: unknown) {
    const msg = err instanceof Error ? err.message : '获取大 Key 数据失败'
    errorMsg.value = msg
  } finally {
    bigKeysLoading.value = false
  }
}

/** 生成 AI 报告 */
async function handleGenerateReport(): Promise<void> {
  reportLoading.value = true
  report.value = ''
  try {
    report.value = await generateReport(instanceId.value)
  } catch (err: unknown) {
    const msg = err instanceof Error ? err.message : '生成报告失败'
    errorMsg.value = msg
  } finally {
    reportLoading.value = false
  }
}

/** 刷新全部数据 */
async function refreshAll(): Promise<void> {
  loading.value = true
  errorMsg.value = ''
  await Promise.allSettled([loadSnapshot(), loadTrend(), loadBigKeys()])
  loading.value = false
}

/** 实例变化时重新加载 */
async function onInstanceChange(): Promise<void> {
  await refreshAll()
}

/** 时间范围变化时重新加载趋势 */
async function onDateRangeChange(): Promise<void> {
  await loadTrend()
}

onMounted(async () => {
  appStore.setPageTitle('内存优化顾问')
  await refreshAll()
})
</script>

<template>
  <div class="memory-advisor">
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
      <n-space align="center">
        <n-select
          v-model:value="instanceId"
          :options="[{ label: '默认实例', value: 'default' }]"
          placeholder="选择实例"
          style="width: 160px"
          @update:value="onInstanceChange"
        />
        <n-date-picker
          v-model:value="dateRange"
          type="daterange"
          clearable
          style="width: 260px"
          @update:value="onDateRangeChange"
        />
        <n-button type="primary" :loading="loading" @click="refreshAll">
          刷新
        </n-button>
      </n-space>
    </n-card>

    <n-spin :show="loading" size="large">
      <template v-if="snapshot">
        <!-- 统计卡片 -->
        <n-grid :cols="4" :x-gap="16" :y-gap="16" class="section">
          <n-grid-item>
            <StatCard
              title="内存使用率"
              :value="snapshot.memoryUsagePercent"
              color="#4F46E5"
              suffix="%"
            />
          </n-grid-item>
          <n-grid-item>
            <StatCard
              title="已用内存"
              :value="Math.round(snapshot.usedMemoryBytes / (1024 * 1024))"
              color="#0EA5E9"
              suffix="MB"
            />
          </n-grid-item>
          <n-grid-item>
            <StatCard
              title="碎片率"
              :value="snapshot.fragmentationRatio"
              :color="snapshot.fragmentationRatio > 1.5 ? '#EF4444' : '#10B981'"
            />
          </n-grid-item>
          <n-grid-item>
            <StatCard
              title="总 Key 数"
              :value="snapshot.totalKeys"
              color="#F59E0B"
              suffix="个"
            />
          </n-grid-item>
        </n-grid>

        <!-- 内存使用率趋势 -->
        <n-card title="内存使用率趋势" class="section">
          <n-spin :show="trendLoading">
            <TrendChart
              :data="memoryUsageTrend"
              title="内存使用率 (%)"
              unit="%"
              :warning-threshold="80"
              :critical-threshold="95"
              color="#4F46E5"
            />
          </n-spin>
        </n-card>

        <!-- 双轴趋势图 -->
        <n-card title="内存使用量 & 碎片率趋势" class="section">
          <n-spin :show="trendLoading">
            <TrendChart
              :dual-data="dualTrendData"
              title=""
              unit1="MB"
              unit2=""
              name1="内存使用量"
              name2="碎片率"
              :dual-axis="true"
              color="#4F46E5"
              color2="#10B981"
            />
          </n-spin>
        </n-card>

        <!-- 大 Key 分析 -->
        <n-card title="大 Key 分析" class="section">
          <n-spin :show="bigKeysLoading">
            <template v-if="bigKeys.length > 0">
              <n-grid :cols="2" :x-gap="16" :y-gap="16">
                <n-grid-item>
                  <PieChart
                    :data="bigKeyPieData"
                    title="大 Key 内存占比（玫瑰图）"
                    :rose-type="'area'"
                    unit="MB"
                  />
                </n-grid-item>
                <n-grid-item>
                  <BarChart
                    :data="bigKeyBarData"
                    title="Top 10 大 Key"
                    unit="MB"
                    :horizontal="true"
                    color="#EF4444"
                  />
                </n-grid-item>
              </n-grid>

              <!-- 大 Key 详细表格 -->
              <n-data-table
                :columns="bigKeyColumns"
                :data="bigKeys"
                :bordered="false"
                :single-line="false"
                size="small"
                class="big-key-table"
              />
            </template>
            <n-empty v-else description="未检测到大 Key" />
          </n-spin>
        </n-card>

        <!-- AI 优化报告 -->
        <n-card title="AI 内存优化报告" class="section">
          <template v-if="!report">
            <n-button
              type="primary"
              :loading="reportLoading"
              @click="handleGenerateReport"
            >
              生成 AI 优化报告
            </n-button>
          </template>
          <template v-else>
            <n-spin :show="reportLoading">
              <pre class="report-content">{{ report }}</pre>
            </n-spin>
          </template>
        </n-card>
      </template>

      <!-- 空状态 -->
      <n-empty
        v-if="!loading && !errorMsg && !snapshot"
        description="暂无内存数据"
      />
    </n-spin>
  </div>
</template>

<style scoped>
.memory-advisor {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.error-alert {
  margin-bottom: 0;
}

.control-bar {
  margin-bottom: 0;
}

.section {
  margin-top: 0;
}

.big-key-table {
  margin-top: 16px;
}

.report-content {
  white-space: pre-wrap;
  word-break: break-word;
  font-family: 'Consolas', 'Monaco', monospace;
  font-size: 13px;
  line-height: 1.6;
  color: var(--n-text-color);
  background: var(--n-color-embedded);
  padding: 16px;
  border-radius: 8px;
  max-height: 600px;
  overflow-y: auto;
}
</style>