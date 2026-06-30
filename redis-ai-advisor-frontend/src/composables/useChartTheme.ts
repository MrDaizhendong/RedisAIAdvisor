import { computed, watch, ref } from 'vue'
import type { Ref } from 'vue'
import { useThemeStore } from '@/stores/theme'

/**
 * ECharts 主题配色方案。
 */
export interface ChartTheme {
  backgroundColor: string
  textStyle: { color: string }
  axisLine: { lineStyle: { color: string } }
  splitLine: { lineStyle: { color: string } }
}

/**
 * 亮色 ECharts 配色方案。
 */
const lightChartTheme: ChartTheme = {
  backgroundColor: 'transparent',
  textStyle: { color: '#333333' },
  axisLine: { lineStyle: { color: '#e0e0e0' } },
  splitLine: { lineStyle: { color: '#f0f0f0' } }
}

/**
 * 暗色 ECharts 配色方案。
 * <p>
 * 与 codingrules.md 第四章 4.3 节一致。
 * 背景 #1a1a2e，文字 #e0e0e0，轴线 #333，分割线 #2a2a3e。
 * </p>
 */
const darkChartTheme: ChartTheme = {
  backgroundColor: '#1a1a2e',
  textStyle: { color: '#e0e0e0' },
  axisLine: { lineStyle: { color: '#333333' } },
  splitLine: { lineStyle: { color: '#2a2a3e' } }
}

/**
 * ECharts 主题适配组合式函数。
 * <p>
 * 内部 watch themeStore.isDark，动态返回对应的 ECharts 配色方案。
 * 后续图表页面直接引入此 composable 即可获得自动适配的图表主题。
 * </p>
 *
 * @returns chartTheme — 响应式 ECharts 配色方案
 */
export function useChartTheme(): { chartTheme: Ref<ChartTheme> } {
  const themeStore = useThemeStore()
  const chartTheme = ref<ChartTheme>(
    themeStore.isDark ? darkChartTheme : lightChartTheme
  ) as Ref<ChartTheme>

  watch(
    () => themeStore.isDark,
    (isDark) => {
      chartTheme.value = isDark ? darkChartTheme : lightChartTheme
    }
  )

  return { chartTheme }
}