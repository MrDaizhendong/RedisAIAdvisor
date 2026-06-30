<script setup lang="ts">
/**
 * 趋势图组件（通用）。
 * <p>
 * 基于 vue-echarts 渲染面积图 + 折线图，支持单系列和双 Y 轴模式。
 * 支持告警阈值线（warningThreshold / criticalThreshold），
 * 通过 useChartTheme 自动适配明暗主题。
 * </p>
 */
import { computed } from 'vue'
import * as echarts from 'echarts'
import VChart from 'vue-echarts'
import { use } from 'echarts/core'
import { LineChart } from 'echarts/charts'
import {
  TitleComponent,
  TooltipComponent,
  LegendComponent,
  GridComponent,
  MarkLineComponent
} from 'echarts/components'
import { CanvasRenderer } from 'echarts/renderers'
import { useChartTheme } from '@/composables/useChartTheme'

use([
  LineChart,
  TitleComponent,
  TooltipComponent,
  LegendComponent,
  GridComponent,
  MarkLineComponent,
  CanvasRenderer
])

const { chartTheme } = useChartTheme()

/** 单系列数据点 */
interface TrendDataItem {
  time: string
  value: number
}

/** 双系列数据点 */
interface DualTrendDataItem {
  time: string
  value1: number
  value2: number
}

interface Props {
  /** 单系列数据 */
  data?: TrendDataItem[]
  /** 双系列数据（双 Y 轴模式） */
  dualData?: DualTrendDataItem[]
  /** 图表标题 */
  title: string
  /** 单系列 Y 轴单位 */
  unit?: string
  /** 双系列 Y1 轴单位 */
  unit1?: string
  /** 双系列 Y2 轴单位 */
  unit2?: string
  /** 双系列 Y1 名称 */
  name1?: string
  /** 双系列 Y2 名称 */
  name2?: string
  /** 告警阈值（黄色虚线） */
  warningThreshold?: number
  /** 严重阈值（红色虚线） */
  criticalThreshold?: number
  /** 是否启用双 Y 轴模式 */
  dualAxis?: boolean
  /** 系列颜色 */
  color?: string
  /** 双系列 Y2 颜色 */
  color2?: string
}

const props = withDefaults(defineProps<Props>(), {
  data: () => [],
  dualData: () => [],
  unit: '',
  unit1: '',
  unit2: '',
  name1: '系列1',
  name2: '系列2',
  warningThreshold: undefined,
  criticalThreshold: undefined,
  dualAxis: false,
  color: '#4F46E5',
  color2: '#10B981'
})

const option = computed(() => {
  const textColor = chartTheme.value.textStyle.color
  const bgColor = chartTheme.value.backgroundColor
  const splitColor = chartTheme.value.splitLine.lineStyle.color

  const baseGrid = {
    left: '3%',
    right: props.dualAxis ? '8%' : '4%',
    top: 50,
    bottom: 40,
    containLabel: true
  }

  if (props.dualAxis) {
    return buildDualAxisOption(textColor, bgColor, splitColor, baseGrid)
  }
  return buildSingleAxisOption(textColor, bgColor, splitColor, baseGrid)
})

function buildSingleAxisOption(
  textColor: string,
  bgColor: string,
  splitColor: string,
  grid: Record<string, unknown>
) {
  const markLines = buildMarkLines()
  const seriesData = (props.data ?? []).map((d) => [d.time, d.value])

  return {
    backgroundColor: bgColor,
    title: {
      text: props.title,
      left: 'center',
      textStyle: { color: textColor, fontSize: 14 }
    },
    tooltip: {
      trigger: 'axis',
      formatter: (params: Array<{ data: [string, number] }>) => {
        const p = params[0]
        if (!p) return ''
        return `${p.data[0]}<br/>${props.title}: ${p.data[1]}${props.unit}`
      }
    },
    grid,
    xAxis: {
      type: 'category',
      axisLine: { lineStyle: { color: chartTheme.value.axisLine.lineStyle.color } },
      axisLabel: { color: textColor, fontSize: 10, rotate: 30 }
    },
    yAxis: {
      type: 'value',
      name: props.unit,
      nameTextStyle: { color: textColor, fontSize: 11 },
      axisLabel: { color: textColor, fontSize: 10 },
      splitLine: { lineStyle: { color: splitColor } }
    },
    series: [
      {
        type: 'line',
        data: seriesData,
        smooth: true,
        symbol: 'none',
        lineStyle: { color: props.color, width: 2 },
        areaStyle: {
          color: echartsColorStops(props.color)
        },
        markLine: markLines.length > 0 ? { silent: true, data: markLines } : undefined
      }
    ]
  }
}

function buildDualAxisOption(
  textColor: string,
  bgColor: string,
  splitColor: string,
  grid: Record<string, unknown>
) {
  return {
    backgroundColor: bgColor,
    title: {
      text: props.title,
      left: 'center',
      textStyle: { color: textColor, fontSize: 14 }
    },
    tooltip: {
      trigger: 'axis',
      formatter: (params: Array<{ seriesName: string; data: [string, number] }>) => {
        const parts = params.map((p) => `${p.seriesName}: ${p.data[1]}`)
        return parts.join('<br/>')
      }
    },
    legend: {
      bottom: 0,
      textStyle: { color: textColor, fontSize: 11 }
    },
    grid: { ...grid, bottom: 50 },
    xAxis: {
      type: 'category',
      axisLine: { lineStyle: { color: chartTheme.value.axisLine.lineStyle.color } },
      axisLabel: { color: textColor, fontSize: 10, rotate: 30 }
    },
    yAxis: [
      {
        type: 'value',
        name: props.unit1,
        nameTextStyle: { color: props.color, fontSize: 11 },
        axisLabel: { color: textColor, fontSize: 10 },
        splitLine: { lineStyle: { color: splitColor } }
      },
      {
        type: 'value',
        name: props.unit2,
        nameTextStyle: { color: props.color2, fontSize: 11 },
        axisLabel: { color: textColor, fontSize: 10 }
      }
    ],
    series: [
      {
        name: props.name1,
        type: 'line',
        yAxisIndex: 0,
        data: (props.dualData ?? []).map((d) => [d.time, d.value1]),
        smooth: true,
        symbol: 'none',
        lineStyle: { color: props.color, width: 2 },
        areaStyle: {
          color: echartsColorStops(props.color)
        }
      },
      {
        name: props.name2,
        type: 'line',
        yAxisIndex: 1,
        data: (props.dualData ?? []).map((d) => [d.time, d.value2]),
        smooth: true,
        symbol: 'none',
        lineStyle: { color: props.color2, width: 2, type: 'dashed' }
      }
    ]
  }
}

function buildMarkLines() {
  const lines: Array<{ yAxis: number; lineStyle: { color: string; type: string }; label: { formatter: string } }> = []
  if (props.warningThreshold !== undefined) {
    lines.push({
      yAxis: props.warningThreshold,
      lineStyle: { color: '#F59E0B', type: 'dashed' },
      label: { formatter: `告警 ${props.warningThreshold}%` }
    })
  }
  if (props.criticalThreshold !== undefined) {
    lines.push({
      yAxis: props.criticalThreshold,
      lineStyle: { color: '#EF4444', type: 'dashed' },
      label: { formatter: `严重 ${props.criticalThreshold}%` }
    })
  }
  return lines
}

/**
 * 创建 ECharts 渐变色停止点。
 * 由于 ECharts 的 color 渐变需要在 option 中作为对象传入，
 * 这里通过运行时构造返回 new echarts.graphic.LinearGradient。
 */
function echartsColorStops(color: string) {
  if (echarts.graphic?.LinearGradient) {
    return new echarts.graphic.LinearGradient(0, 0, 0, 1, [
      { offset: 0, color: color + '40' },
      { offset: 1, color: color + '05' }
    ])
  }
  return color + '20'
}
</script>

<template>
  <div class="trend-chart">
    <v-chart
      v-if="(dualAxis ? dualData.length : data.length) > 0"
      :option="option"
      autoresize
    />
    <n-empty v-else description="暂无趋势数据" />
  </div>
</template>

<style scoped>
.trend-chart {
  width: 100%;
  height: 320px;
}
</style>