<script setup lang="ts">
/**
 * 自然语言查询页面。
 * <p>
 * 提供自然语言 → Redis 命令的翻译、查询执行和历史记录。
 * 翻译按钮仅展示命令预览，查询按钮展示命令预览 + 确认执行按钮，两者独立渲染互不干扰。
 * 危险命令红色警告，写命令需二次确认后执行。
 * </p>
 */
import { ref, onMounted } from 'vue'
import { useAppStore } from '@/stores/app'
import QueryResultTable from '@/components/query/QueryResultTable.vue'
import {
  translateQuery,
  executeCommand,
  fullQuery,
  getQueryHistory,
  type TranslateResult,
  type QueryHistoryItem
} from '@/api/query'

const appStore = useAppStore()

// ==================== 常量 ====================

const TAG_DANGEROUS = '##DANGEROUS:'
const TAG_NEED_CLARIFICATION = '##NEED_CLARIFICATION:'

// ==================== 状态 ====================

/** 当前实例 */
const instanceId = ref('default')

/** 自然语言输入 */
const naturalQuery = ref('')

/** 翻译/查询加载状态 */
const translating = ref(false)

/** 执行加载状态 */
const executing = ref(false)

/** 翻译结果 */
const translateResult = ref<TranslateResult | null>(null)

/** 查询结果 */
const queryResult = ref<unknown>(null)

/** 查询预览结果（独立于翻译结果） */
const queryPreviewResult = ref<TranslateResult | null>(null)

/** 错误消息 */
const errorMsg = ref('')

/** 历史记录 */
const history = ref<QueryHistoryItem[]>([])

/** 历史加载状态 */
const historyLoading = ref(false)

/** 历史分页 */
const historyPage = ref(1)
const historyPageSize = 10

// ==================== 计算属性 ====================

/** 是否为危险命令 */
const isDangerous = (r: TranslateResult | null): boolean => {
  if (!r) return false
  return r.command.startsWith(TAG_DANGEROUS)
}

/** 是否需要澄清 */
const needsClarification = (r: TranslateResult | null): boolean => {
  if (!r) return false
  return r.command.startsWith(TAG_NEED_CLARIFICATION)
}

/** 是否为写命令（需确认） */
const isWriteCommand = (r: TranslateResult | null): boolean => {
  if (!r) return false
  return !r.readOnly && !isDangerous(r) && !needsClarification(r)
}

/** 危险命令消息 */
const dangerousMessage = (r: TranslateResult | null): string => {
  if (!r || !isDangerous(r)) return ''
  return r.command.substring(TAG_DANGEROUS.length).trim()
}

/** 澄清消息 */
const clarificationMessage = (r: TranslateResult | null): string => {
  if (!r || !needsClarification(r)) return ''
  return r.command.substring(TAG_NEED_CLARIFICATION.length).trim()
}

/** 历史记录分页数据 */
const pagedHistory = () => {
  const start = (historyPage.value - 1) * historyPageSize
  return history.value.slice(start, start + historyPageSize)
}

/** 历史表格列定义 */
const historyColumns = [
  { title: '时间', key: 'createdAt', width: 160, render: (row: QueryHistoryItem) => formatTime(row.createdAt) },
  { title: '自然语言', key: 'naturalQuery', ellipsis: { tooltip: true }, width: 200 },
  { title: '生成命令', key: 'generatedCommand', ellipsis: { tooltip: true }, width: 180 },
  {
    title: '执行状态',
    key: 'executed',
    width: 90,
    render: (row: QueryHistoryItem) => row.executed ? '已执行' : '未执行'
  },
  {
    title: '结果摘要',
    key: 'resultSummary',
    ellipsis: { tooltip: true },
    render: (row: QueryHistoryItem) => {
      const summary = row.resultSummary ?? '-'
      return summary.length > 100 ? summary.substring(0, 100) + '...' : summary
    }
  }
]

// ==================== 方法 ====================

/** 格式化时间 */
function formatTime(iso: string): string {
  if (!iso) return '-'
  const d = new Date(iso)
  const pad = (n: number) => n.toString().padStart(2, '0')
  return `${d.getMonth() + 1}/${d.getDate()} ${pad(d.getHours())}:${pad(d.getMinutes())}:${pad(d.getSeconds())}`
}

/** 重置状态 */
function resetState(): void {
  translateResult.value = null
  queryPreviewResult.value = null
  queryResult.value = null
  errorMsg.value = ''
}

/** 处理翻译 */
async function handleTranslate(): Promise<void> {
  if (!naturalQuery.value.trim()) {
    errorMsg.value = '请输入自然语言查询'
    return
  }
  resetState()
  translating.value = true
  try {
    translateResult.value = await translateQuery(naturalQuery.value.trim())
  } catch (err: unknown) {
    const msg = err instanceof Error ? err.message : '翻译失败'
    errorMsg.value = msg
  } finally {
    translating.value = false
  }
}

/** 确认执行命令 */
async function handleConfirmExecute(result: TranslateResult): Promise<void> {
  executing.value = true
  try {
    const executedResult = await executeCommand(result.command)
    queryResult.value = executedResult.result
    // 更新对应的预览结果为已执行状态
    if (queryPreviewResult.value && queryPreviewResult.value.command === result.command) {
      queryPreviewResult.value = executedResult
    }
  } catch (err: unknown) {
    const msg = err instanceof Error ? err.message : '执行失败'
    errorMsg.value = msg
  } finally {
    executing.value = false
  }
}

/** 完整查询流程：翻译并展示命令预览，等待用户确认 */
async function handleQuery(): Promise<void> {
  if (!naturalQuery.value.trim()) {
    errorMsg.value = '请输入自然语言查询'
    return
  }
  resetState()
  translating.value = true
  try {
    queryPreviewResult.value = await fullQuery(
      instanceId.value,
      naturalQuery.value.trim()
    )
    await loadHistory()
  } catch (err: unknown) {
    const msg = err instanceof Error ? err.message : '查询失败'
    errorMsg.value = msg
  } finally {
    translating.value = false
  }
}

/** 加载历史记录 */
async function loadHistory(): Promise<void> {
  historyLoading.value = true
  try {
    history.value = await getQueryHistory(instanceId.value, 100)
    historyPage.value = 1
  } catch (err: unknown) {
    // 历史加载失败不阻塞主流程
    console.warn('加载历史记录失败:', err)
  } finally {
    historyLoading.value = false
  }
}

onMounted(async () => {
  appStore.setPageTitle('自然语言查询')
  await loadHistory()
})
</script>

<template>
  <div class="nl-query">
    <!-- 错误提示 -->
    <n-alert
      v-if="errorMsg"
      type="error"
      :title="errorMsg"
      closable
      class="error-alert"
      @close="errorMsg = ''"
    />

    <!-- 输入区域 -->
    <n-card size="small" class="input-area">
      <n-space vertical :size="12">
        <!-- 文本输入 -->
        <n-input
          v-model:value="naturalQuery"
          type="textarea"
          placeholder="例如：查看最近 100 条慢查询"
          :autosize="{ minRows: 2, maxRows: 4 }"
          :disabled="translating"
          @keyup.enter.ctrl="handleTranslate"
        />

        <!-- 控制栏 -->
        <n-space align="center" justify="space-between">
          <n-space align="center" :size="12">
            <n-select
              v-model:value="instanceId"
              :options="[{ label: '默认实例', value: 'default' }]"
              placeholder="选择实例"
              style="width: 140px"
              size="small"
            />
          </n-space>

          <n-space :size="8">
            <n-button
              type="primary"
              :loading="translating"
              @click="handleTranslate"
            >
              翻译
            </n-button>
            <n-button
              type="primary"
              secondary
              :loading="translating"
              @click="handleQuery"
            >
              查询
            </n-button>
          </n-space>
        </n-space>
      </n-space>
    </n-card>

    <!-- 翻译预览区域 -->
    <n-card v-if="translateResult" title="翻译结果" class="preview-area">
      <n-space vertical :size="12">
        <!-- 危险命令警告 -->
        <n-alert
          v-if="isDangerous(translateResult)"
          type="error"
          title="危险命令"
          :bordered="false"
        >
          <template #default>
            <p>{{ dangerousMessage(translateResult) }}</p>
            <p style="margin-top: 8px; color: #999; font-size: 13px;">
              此命令可能造成不可逆影响，请谨慎操作。
            </p>
          </template>
        </n-alert>

        <!-- 需要澄清 -->
        <n-alert
          v-else-if="needsClarification(translateResult)"
          type="warning"
          title="需要澄清"
          :bordered="false"
        >
          {{ clarificationMessage(translateResult) }}
        </n-alert>

        <!-- 正常命令预览 -->
        <template v-else>
          <n-alert
            type="info"
            title="命令预览"
            :bordered="false"
          >
            <template #default>
              <code class="command-code">{{ translateResult.command }}</code>
              <p v-if="translateResult.message" class="command-message">
                {{ translateResult.message }}
              </p>
            </template>
          </n-alert>
        </template>
      </n-space>
    </n-card>

    <!-- 查询预览区域 -->
    <n-card v-if="queryPreviewResult" title="查询预览" class="preview-area">
      <n-space vertical :size="12">
        <!-- 危险命令警告 -->
        <n-alert
          v-if="isDangerous(queryPreviewResult)"
          type="error"
          title="危险命令"
          :bordered="false"
        >
          <template #default>
            <p>{{ dangerousMessage(queryPreviewResult) }}</p>
            <p style="margin-top: 8px; color: #999; font-size: 13px;">
              此命令可能造成不可逆影响，请谨慎操作。
            </p>
          </template>
        </n-alert>

        <!-- 需要澄清 -->
        <n-alert
          v-else-if="needsClarification(queryPreviewResult)"
          type="warning"
          title="需要澄清"
          :bordered="false"
        >
          {{ clarificationMessage(queryPreviewResult) }}
        </n-alert>

        <!-- 正常命令预览 -->
        <template v-else>
          <n-alert
            type="info"
            title="命令预览"
            :bordered="false"
          >
            <template #default>
              <code class="command-code">{{ queryPreviewResult.command }}</code>
              <p v-if="queryPreviewResult.message" class="command-message">
                {{ queryPreviewResult.message }}
              </p>
            </template>
          </n-alert>

          <!-- 确认执行按钮 -->
          <div v-if="!queryPreviewResult.executed" class="confirm-row">
            <n-popconfirm
              @positive-click="() => handleConfirmExecute(queryPreviewResult!)"
            >
              <template #trigger>
                <n-button type="warning" :loading="executing">
                  确认执行
                </n-button>
              </template>
              确认执行此命令？请确保已了解命令影响。
            </n-popconfirm>
            <span class="confirm-hint">命令将发送到 Redis 执行，请确认后继续</span>
          </div>
        </template>
      </n-space>
    </n-card>

    <!-- 结果展示区域 -->
    <n-card v-if="queryResult !== null" title="查询结果" class="result-area">
      <QueryResultTable
        :data="queryResult"
        :command="translateResult?.command ?? ''"
      />
    </n-card>

    <!-- 历史记录 -->
    <n-collapse class="history-area">
      <n-collapse-item title="查询历史" name="history">
        <n-spin :show="historyLoading">
          <template v-if="history.length > 0">
            <n-data-table
              :columns="historyColumns"
              :data="pagedHistory()"
              :bordered="false"
              :single-line="false"
              size="small"
              :max-height="300"
            />
            <n-pagination
              v-if="history.length > historyPageSize"
              v-model:page="historyPage"
              :page-size="historyPageSize"
              :item-count="history.length"
              size="small"
              class="history-pagination"
            />
          </template>
          <n-empty v-else description="暂无查询历史" size="small" />
        </n-spin>
      </n-collapse-item>
    </n-collapse>
  </div>
</template>

<style scoped>
.nl-query {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.error-alert {
  margin-bottom: 0;
}

.input-area {
  /* 输入区域 */
}

.preview-area {
  /* 预览区域 */
}

.result-area {
  /* 结果区域 */
}

.command-code {
  display: block;
  font-family: 'Consolas', 'Monaco', 'Courier New', monospace;
  font-size: 14px;
  color: var(--n-text-color);
  background: var(--n-color-embedded);
  padding: 8px 12px;
  border-radius: 6px;
  margin-top: 4px;
  word-break: break-all;
}

.command-message {
  margin-top: 8px;
  font-size: 13px;
  color: var(--n-text-color-3);
}

.confirm-row {
  display: flex;
  align-items: center;
  gap: 12px;
}

.confirm-hint {
  font-size: 13px;
  color: var(--n-text-color-3);
}

.history-area {
  margin-top: 0;
}

.history-pagination {
  margin-top: 12px;
  justify-content: flex-end;
}
</style>