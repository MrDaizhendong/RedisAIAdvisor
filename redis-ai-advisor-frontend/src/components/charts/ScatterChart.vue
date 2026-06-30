<script setup lang="ts">
/**
 * 散点图/气泡图组件。
 * <p>
 * 基于 vue-echarts 渲染 ECharts 散点图/气泡图。
 * 用于展示慢查询的耗时分布：X 轴为时间，Y 轴为耗时（微秒），气泡大小由 size 控制。
 * 通过 useChartTheme 自动适配明暗主题。
 * </p>
 */
import { computed } from 'vue'
import VChart from 'vue-echarts'
import { use } from 'echarts/core'
import { ScatterChart as EChartsScatter } from 'echarts/charts'
import {
  TitleComponent,
  TooltipComponent,
  GridComponent,
  VisualMapComponent
} from 'echarts/components'
import { CanvasRenderer } from 'echarts/renderers'
import { useChartTheme } from '@/composables/useChartTheme'

use([
  EChartsScatter,
  TitleComponent,
  TooltipComponent,
  GridComponent,
  VisualMapComponent,
  CanvasRenderer
])

const { chartTheme } = useChartTheme()

interface ScatterDataItem {
  time: string
  value: number
  size: number
  name: string
}

interface Props {
  data: ScatterDataItem[]
  title: string
  unit?: string
  color?: string
}

const props = withDefaults(defineProps<Props>(), {
  unit: 'μs',
  color: '#EF4444'
})

const option = computed(() => {
  const textColor = chartTheme.value.textStyle.color
  const bgColor = chartTheme.value.backgroundColor
  const splitColor = chartTheme.value.splitLine.lineStyle.color

  const scatterData = props.data.map((d, i) => [i, d.value, d.size, d.name, d.time])

  return {
    backgroundColor: bgColor,
    title: {
      text: props.title,
      left: 'center',
      textStyle: { color: textColor, fontSize: 14 }
    },
    tooltip: {
      trigger: 'item',
      formatter: (params: { data: number[] }) => {
        const d = params.data
        if (!d || d.length < 5) return ''
        return `<strong>${d[4]}</strong><br/>命令：${d[3]}<br/>耗时：${(d[1] / 1000).toFixed(1)} ms<br/>数据量：${d[2]} bytes`
      },
      backgroundColor: 'rgba(0, 0, 0, 0.75)',
      borderColor: 'transparent',
      textStyle: { color: '#fff', fontSize: 12 }
    },
    grid: {
      left: '8%',
      right: '8%',
      top: '14%',
      bottom: '12%'
    },
    xAxis: {
      type: 'category',
      data: props.data.map((d) => d.time),
      axisLabel: {
        color: textColor,
        fontSize: 10,
        rotate: 30,
        formatter: (value: string) => {
          if (value.length > 8) return value.substring(0, 8)
          return value
        }
      },
      axisLine: { lineStyle: { color: splitColor } }
    },
    yAxis: {
      type: 'value',
      name: props.unit,
      nameTextStyle: { color: textColor, fontSize: 11 },
      axisLabel: {
        color: textColor,
        fontSize: 10,
        formatter: (value: number) => {
          if (value >= 1000000) return (value / 1000000).toFixed(1) + 'M'
          if (value >= 1000) return (value / 1000).toFixed(0) + 'K'
          return value.toString()
        }
      },
      splitLine: { lineStyle: { color: splitColor } }
    },
    series: [
      {
        type: 'scatter',
        data: scatterData,
        symbolSize: (data: number[]) => {
          // 气泡大小映射：size 单位为字节，取对数映射到 6-40 px
          const size = data[2] ?? 1
          const mapped = Math.log2(size + 1) * 4
          return Math.max(6, Math.min(40, mapped))
        },
        itemStyle: {
          color: props.color,
          opacity: 0.7,
          shadowBlur: 4,
          shadowColor: 'rgba(0, 0, 0, 0.2)'
        },
        emphasis: {
          itemStyle: {
            opacity: 1,
            shadowBlur: 8,
            shadowColor: 'rgba(0, 0, 0, 0.4)'
          }
        }
      }
    ],
    visualMap: {
      show: false,
      min: 0,
      max: Math.max(...props.data.map((d) => d.size), 1),
      dimension: 2,
      inRange: {
        colorLightness: [0.9, 0.5]
      }
    }
  }
})
</script>

<template>
  <div class="scatter-chart">
    <v-chart v-if="data.length > 0" :option="option" autoresize />
    <n-empty v-else description="暂无散点数据" size="small" />
  </div>
</template>

<style scoped>
.scatter-chart {
  width: 100%;
  height: 320px;
}
</style>