<script setup lang="ts">
/**
 * 仪表盘图表组件。
 * <p>
 * 基于 vue-echarts 渲染 ECharts 仪表盘（gauge），
 * 通过 useChartTheme 自动适配明暗主题。
 * </p>
 */
import { computed } from 'vue'
import VChart from 'vue-echarts'
import { use } from 'echarts/core'
import { GaugeChart as EChartsGauge } from 'echarts/charts'
import { CanvasRenderer } from 'echarts/renderers'
import { useChartTheme } from '@/composables/useChartTheme'

use([EChartsGauge, CanvasRenderer])

const { chartTheme } = useChartTheme()

interface Props {
  /** 健康评分值（0-100） */
  value: number
  /** 图表标题 */
  title: string
}

const props = defineProps<Props>()

const option = computed(() => {
  const color =
    props.value >= 80 ? '#10B981' : props.value >= 60 ? '#F59E0B' : '#EF4444'

  return {
    backgroundColor: chartTheme.value.backgroundColor,
    title: {
      text: props.title,
      left: 'center',
      textStyle: { color: chartTheme.value.textStyle.color, fontSize: 14 }
    },
    series: [
      {
        type: 'gauge',
        startAngle: 210,
        endAngle: -30,
        center: ['50%', '60%'],
        radius: '90%',
        min: 0,
        max: 100,
        progress: {
          show: true,
          width: 12,
          roundCap: true,
          itemStyle: { color }
        },
        axisLine: {
          lineStyle: { width: 12, color: [[1, '#f0f0f0']] }
        },
        axisTick: { show: false },
        axisLabel: {
          show: true,
          fontSize: 10,
          color: chartTheme.value.textStyle.color
        },
        pointer: { show: false },
        detail: {
          valueAnimation: true,
          fontSize: 28,
          fontWeight: 'bold',
          offsetCenter: [0, '70%'],
          color: chartTheme.value.textStyle.color,
          formatter: '{value}'
        },
        data: [{ value: props.value }]
      }
    ]
  }
})
</script>

<template>
  <div class="gauge-chart">
    <v-chart :option="option" autoresize />
  </div>
</template>

<style scoped>
.gauge-chart {
  width: 100%;
  height: 280px;
}
</style>