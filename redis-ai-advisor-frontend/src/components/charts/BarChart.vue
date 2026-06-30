<script setup lang="ts">
/**
 * 柱状图组件（通用）。
 * <p>
 * 基于 vue-echarts 渲染柱状图，支持横向/纵向两种布局，
 * 通过 useChartTheme 自动适配明暗主题。
 * </p>
 */
import { computed } from 'vue'
import VChart from 'vue-echarts'
import { use } from 'echarts/core'
import { BarChart } from 'echarts/charts'
import {
  TitleComponent,
  TooltipComponent,
  GridComponent
} from 'echarts/components'
import { CanvasRenderer } from 'echarts/renderers'
import { useChartTheme } from '@/composables/useChartTheme'

use([BarChart, TitleComponent, TooltipComponent, GridComponent, CanvasRenderer])

const { chartTheme } = useChartTheme()

interface BarDataItem {
  name: string
  value: number
}

interface Props {
  /** 图表数据 */
  data: BarDataItem[]
  /** 图表标题 */
  title: string
  /** 数值单位 */
  unit?: string
  /** 是否横向（默认纵向） */
  horizontal?: boolean
  /** 柱状图颜色 */
  color?: string
}

const props = withDefaults(defineProps<Props>(), {
  unit: '',
  horizontal: false,
  color: '#4F46E5'
})

const option = computed(() => {
  const textColor = chartTheme.value.textStyle.color
  const bgColor = chartTheme.value.backgroundColor
  const splitColor = chartTheme.value.splitLine.lineStyle.color
  const axisColor = chartTheme.value.axisLine.lineStyle.color

  const names = props.data.map((d) => d.name)
  const values = props.data.map((d) => d.value)

  const xAxis = props.horizontal
    ? {
        type: 'value' as const,
        name: props.unit,
        nameTextStyle: { color: textColor, fontSize: 11 },
        axisLabel: { color: textColor, fontSize: 10 },
        splitLine: { lineStyle: { color: splitColor } }
      }
    : {
        type: 'category' as const,
        data: names,
        axisLabel: { color: textColor, fontSize: 10, rotate: 30 },
        axisLine: { lineStyle: { color: axisColor } }
      }

  const yAxis = props.horizontal
    ? {
        type: 'category' as const,
        data: names,
        axisLabel: { color: textColor, fontSize: 10 },
        axisLine: { lineStyle: { color: axisColor } }
      }
    : {
        type: 'value' as const,
        name: props.unit,
        nameTextStyle: { color: textColor, fontSize: 11 },
        axisLabel: { color: textColor, fontSize: 10 },
        splitLine: { lineStyle: { color: splitColor } }
      }

  return {
    backgroundColor: bgColor,
    title: {
      text: props.title,
      left: 'center',
      textStyle: { color: textColor, fontSize: 14 }
    },
    tooltip: {
      trigger: 'axis',
      axisPointer: { type: 'shadow' },
      formatter: (params: Array<{ name: string; value: number }>) => {
        const p = params[0]
        if (!p) return ''
        return `${p.name}: ${p.value}${props.unit}`
      }
    },
    grid: {
      left: '3%',
      right: '4%',
      top: 50,
      bottom: 40,
      containLabel: true
    },
    xAxis,
    yAxis,
    series: [
      {
        type: 'bar',
        data: props.horizontal ? values : values,
        barWidth: props.horizontal ? 16 : undefined,
        itemStyle: {
          color: props.color,
          borderRadius: [4, 4, 0, 0]
        }
      }
    ]
  }
})
</script>

<template>
  <div class="bar-chart">
    <v-chart v-if="data.length > 0" :option="option" autoresize />
    <n-empty v-else description="暂无数据" />
  </div>
</template>

<style scoped>
.bar-chart {
  width: 100%;
  height: 320px;
}
</style>