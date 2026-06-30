<script setup lang="ts">
/**
 * 查询结果表格组件。
 * <p>
 * 智能判断数据类型并以最佳方式渲染：
 * <ul>
 *   <li>数组对象（表格数据）→ n-data-table 渲染</li>
 *   <li>数组字符串/数字 → 序号 + 值表格</li>
 *   <li>JSON 对象 → JsonTree 渲染</li>
 *   <li>简单字符串 → 直接显示</li>
 * </ul>
 * 同时显示执行的命令作为提示。
 * </p>
 */
import { computed, h } from 'vue'
import JsonTree from '@/components/common/JsonTree.vue'

interface Props {
  /** 查询结果数据（字符串或可解析的 JSON） */
  data: unknown
  /** 执行的 Redis 命令 */
  command?: string
}

const props = withDefaults(defineProps<Props>(), {
  command: ''
})

/** 解析后的数据 */
const parsed = computed(() => {
  const d = props.data
  if (d === null || d === undefined) return null
  if (typeof d === 'string') {
    try {
      return JSON.parse(d)
    } catch {
      return d
    }
  }
  return d
})

/** 数据类型分类 */
const dataType = computed<'table' | 'list' | 'object' | 'string'>(() => {
  const d = parsed.value
  if (d === null || d === undefined) return 'string'
  if (Array.isArray(d)) {
    if (d.length === 0) return 'table'
    // 数组元素是对象 → 表格
    if (d.every((item) => item !== null && typeof item === 'object' && !Array.isArray(item))) {
      return 'table'
    }
    return 'list'
  }
  if (typeof d === 'object') return 'object'
  return 'string'
})

/** 表格列定义（数组对象模式） */
const tableColumns = computed(() => {
  const d = parsed.value
  if (!Array.isArray(d) || d.length === 0) return []
  const first = d[0]
  if (typeof first !== 'object' || first === null) return []
  return Object.keys(first as object).map((key) => ({
    title: key,
    key,
    ellipsis: { tooltip: true },
    width: undefined as number | undefined,
    render: (row: Record<string, unknown>) => {
      const val = row[key]
      return formatCellValue(val)
    }
  }))
})

/** 表格数据（数组对象模式） */
const tableData = computed(() => {
  if (dataType.value !== 'table') return []
  return parsed.value as Record<string, unknown>[]
})

/** 列表数据（简单数组模式） */
const listData = computed(() => {
  if (dataType.value !== 'list') return []
  return (parsed.value as unknown[]).map((item, index) => ({
    index: index + 1,
    value: String(item)
  }))
})

/** 列表列定义 */
const listColumns = [
  { title: '#', key: 'index', width: 60 },
  { title: '值', key: 'value', ellipsis: { tooltip: true } }
]

/** 格式化单元格值 */
function formatCellValue(val: unknown): string {
  if (val === null || val === undefined) return '-'
  if (typeof val === 'object') return JSON.stringify(val)
  return String(val)
}

/** 是否为成功的 JSON 解析 */
const isJsonParsed = computed(() => {
  const d = props.data
  if (typeof d !== 'string') return false
  try {
    JSON.parse(d)
    return true
  } catch {
    return false
  }
})
</script>

<template>
  <div class="query-result">
    <!-- 命令提示 -->
    <div v-if="command" class="command-hint">
      <span class="hint-label">执行命令：</span>
      <code class="hint-code">{{ command }}</code>
    </div>

    <!-- 表格模式：数组对象 -->
    <template v-if="dataType === 'table' && tableData.length > 0">
      <n-data-table
        :columns="tableColumns"
        :data="tableData"
        :bordered="false"
        :single-line="false"
        size="small"
        :max-height="400"
        class="result-table"
      />
    </template>

    <!-- 列表模式：简单数组 -->
    <template v-else-if="dataType === 'list' && listData.length > 0">
      <n-data-table
        :columns="listColumns"
        :data="listData"
        :bordered="false"
        :single-line="false"
        size="small"
        :max-height="400"
        class="result-table"
      />
    </template>

    <!-- 对象模式：JSON 树 -->
    <template v-else-if="dataType === 'object'">
      <JsonTree :data="parsed" />
    </template>

    <!-- 字符串模式 -->
    <template v-else>
      <pre class="raw-text">{{ parsed }}</pre>
    </template>

    <!-- 空结果 -->
    <n-empty
      v-if="
        (dataType === 'table' && tableData.length === 0) ||
        (dataType === 'list' && listData.length === 0)
      "
      description="无结果"
      size="small"
    />
  </div>
</template>

<style scoped>
.query-result {
  width: 100%;
}

.command-hint {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 12px;
  padding: 6px 12px;
  background: var(--n-color-embedded, #f0f0f0);
  border-radius: 6px;
  font-size: 13px;
}

.hint-label {
  color: var(--n-text-color-3, #999);
  flex-shrink: 0;
}

.hint-code {
  font-family: 'Consolas', 'Monaco', 'Courier New', monospace;
  font-size: 13px;
  color: var(--n-text-color, #333);
  word-break: break-all;
}

.result-table {
  margin-top: 4px;
}

.raw-text {
  margin: 0;
  padding: 12px;
  background: var(--n-color-embedded, #f6f8fa);
  border-radius: 8px;
  font-family: 'Consolas', 'Monaco', 'Courier New', monospace;
  font-size: 13px;
  line-height: 1.6;
  white-space: pre-wrap;
  word-break: break-all;
  max-height: 400px;
  overflow-y: auto;
}
</style>