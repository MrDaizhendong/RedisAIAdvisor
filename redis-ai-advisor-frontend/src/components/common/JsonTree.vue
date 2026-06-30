<script setup lang="ts">
/**
 * JSON 树组件。
 * <p>
 * 递归渲染 JSON 对象或数组，支持折叠/展开节点，键和值使用不同颜色，
 * 通过 Naive UI 主题变量自动适配明暗主题。
 * 默认展开前 2 层，非 JSON 数据直接显示纯文本。
 * </p>
 */
import { ref, computed } from 'vue'
import { useThemeStore } from '@/stores/theme'

const themeStore = useThemeStore()

interface Props {
  /** JSON 数据（对象、数组或基本类型） */
  data: unknown
  /** 当前嵌套层级（内部使用） */
  depth?: number
  /** 最大自动展开层级 */
  maxExpandDepth?: number
}

const props = withDefaults(defineProps<Props>(), {
  depth: 0,
  maxExpandDepth: 2
})

/** 节点是否折叠 */
const collapsed = ref(props.depth >= props.maxExpandDepth)

/** 是否为可展开的复合类型 */
const isExpandable = computed(() => {
  const d = props.data
  return d !== null && typeof d === 'object'
})

/** 是否为数组 */
const isArray = computed(() => Array.isArray(props.data))

/** 子节点条目列表 */
const entries = computed(() => {
  const d = props.data
  if (d === null || typeof d !== 'object') return []
  if (Array.isArray(d)) {
    return d.map((v, i) => ({ key: String(i), value: v }))
  }
  return Object.entries(d as Record<string, unknown>).map(([k, v]) => ({
    key: k,
    value: v
  }))
})

/** 节点类型标签 */
const typeLabel = computed(() => {
  if (props.data === null) return 'null'
  if (Array.isArray(props.data)) return `Array [${props.data.length}]`
  if (typeof props.data === 'object') {
    const keys = Object.keys(props.data as object)
    return `Object {${keys.length}}`
  }
  return ''
})

/** 主题感知颜色 */
const themeColors = computed(() => ({
  keyColor: themeStore.isDark ? '#7ec699' : '#22863a',
  stringColor: themeStore.isDark ? '#ce9178' : '#d14',
  numberColor: themeStore.isDark ? '#b5cea8' : '#005cc5',
  booleanColor: themeStore.isDark ? '#569cd6' : '#005cc5',
  nullColor: themeStore.isDark ? '#808080' : '#999',
  bracketColor: themeStore.isDark ? '#888' : '#666',
  bgColor: themeStore.isDark ? '#1e1e2e' : '#f6f8fa',
  hoverBg: themeStore.isDark ? '#2a2a3e' : '#f0f0f0'
}))

/** 切换折叠 */
function toggle(): void {
  if (isExpandable.value) {
    collapsed.value = !collapsed.value
  }
}

/** 获取值的 CSS 颜色 */
function getValueColor(value: unknown): string {
  if (value === null || value === undefined) return themeColors.value.nullColor
  if (typeof value === 'string') return themeColors.value.stringColor
  if (typeof value === 'number') return themeColors.value.numberColor
  if (typeof value === 'boolean') return themeColors.value.booleanColor
  return ''
}

/** 格式化值用于显示 */
function formatValue(value: unknown): string {
  if (value === null) return 'null'
  if (value === undefined) return 'undefined'
  if (typeof value === 'string') return `"${value}"`
  return String(value)
}
</script>

<template>
  <div class="json-tree" :style="{ backgroundColor: themeColors.bgColor }">
    <!-- 可展开的复合类型 -->
    <template v-if="isExpandable">
      <div
        class="json-node-header"
        :style="{ paddingLeft: depth * 16 + 'px' }"
        @click="toggle"
      >
        <span class="toggle-icon">{{ collapsed ? '\u25B6' : '\u25BC' }}</span>
        <span class="type-label" :style="{ color: themeColors.bracketColor }">
          {{ typeLabel }}
        </span>
      </div>
      <div v-if="!collapsed" class="json-node-children">
        <div
          v-for="entry in entries"
          :key="entry.key"
          class="json-entry"
          :style="{ paddingLeft: (depth + 1) * 16 + 'px' }"
        >
          <span class="json-key" :style="{ color: themeColors.keyColor }">
            {{ entry.key }}
          </span>
          <span class="json-separator" :style="{ color: themeColors.bracketColor }">
            :
          </span>
          <template v-if="entry.value !== null && typeof entry.value === 'object'">
            <JsonTree
              :data="entry.value"
              :depth="depth + 1"
              :max-expand-depth="maxExpandDepth"
            />
          </template>
          <span
            v-else
            class="json-value"
            :style="{ color: getValueColor(entry.value) }"
          >
            {{ formatValue(entry.value) }}
          </span>
        </div>
      </div>
      <div
        v-if="collapsed"
        class="json-node-footer"
        :style="{ paddingLeft: depth * 16 + 'px', color: themeColors.bracketColor }"
      >
        {{ isArray ? '[...]' : '{...}' }}
      </div>
    </template>

    <!-- 基本类型直接显示 -->
    <template v-else>
      <span class="json-value" :style="{ color: getValueColor(data) }">
        {{ formatValue(data) }}
      </span>
    </template>
  </div>
</template>

<style scoped>
.json-tree {
  font-family: 'Consolas', 'Monaco', 'Courier New', monospace;
  font-size: 13px;
  line-height: 1.6;
  border-radius: 8px;
  padding: 8px 0;
  overflow-x: auto;
  max-height: 500px;
  overflow-y: auto;
}

.json-node-header {
  cursor: pointer;
  user-select: none;
  padding: 2px 0;
  border-radius: 4px;
  transition: background-color 0.15s;
}

.json-node-header:hover {
  background-color: v-bind('themeColors.hoverBg');
}

.toggle-icon {
  display: inline-block;
  width: 14px;
  font-size: 10px;
  color: #888;
  margin-right: 4px;
}

.type-label {
  font-size: 12px;
}

.json-node-children {
  border-left: 1px dashed #444;
  margin-left: 6px;
}

.json-node-footer {
  font-size: 12px;
  padding: 2px 0;
  margin-left: 20px;
}

.json-entry {
  padding: 1px 0;
  white-space: nowrap;
}

.json-key {
  font-weight: 500;
}

.json-separator {
  margin: 0 4px;
}

.json-value {
  word-break: break-all;
}
</style>