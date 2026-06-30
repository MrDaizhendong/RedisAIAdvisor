<script setup lang="ts">
/**
 * 环形图图表组件（通用）。
 * <p>
 * 基于 vue-echarts 渲染 ECharts 环形图（pie, radius: ['40%', '70%']），
 * 通过 useChartTheme 自动适配明暗主题。
 * </p>
 */
import { computed } from 'vue'
import VChart from 'vue-echarts'
import { use } from 'echarts/core'
import { PieChart as EChartsPie } from 'echarts/charts'
import { TitleComponent, TooltipComponent, LegendComponent } from 'echarts/components'
import { CanvasRenderer } from 'echarts/renderers'
import { useChartTheme } from '@/composables/useChartTheme'

use([EChartsPie, TitleComponent, TooltipComponent, LegendComponent, CanvasRenderer])

const { chartTheme } = useChartTheme()

interface PieDataItem {
  name: string
  value: number
}

interface Props {
  /** 图表数据 */
  data: PieDataItem[]
  /** 图表标题 */
  title: string
  /** 玫瑰图类型：'area' 为南丁格尔玫瑰图，默认不启用 */
  roseType?: 'area' | 'radius' | false
  /** 提示框单位 */
  unit?: string
}

const props = withDefaults(defineProps<Props>(), {
  roseType: false,
  unit: 'MB'
})

const colors = ['#4F46E5', '#818CF8', '#0EA5E9', '#10B981', '#F59E0B', '#EF4444']

const option = computed(() => ({
  backgroundColor: chartTheme.value.backgroundColor,
  title: {
    text: props.title,
    left: 'center',
    textStyle: { color: chartTheme.value.textStyle.color, fontSize: 14 }
  },
  tooltip: {
    trigger: 'item',
    formatter: `{b}: {c} ${props.unit} ({d}%)`
  },
  legend: {
    orient: 'vertical',
    right: '5%',
    top: 'center',
    textStyle: { color: chartTheme.value.textStyle.color }
  },
  series: [
    {
      type: 'pie',
      radius: props.roseType ? ['20%', '70%'] : ['45%', '72%'],
      roseType: props.roseType || undefined,
      center: ['40%', '55%'],
      avoidLabelOverlap: false,
      itemStyle: {
        borderRadius: 4,
        borderColor: chartTheme.value.backgroundColor,
        borderWidth: 3
      },
      label: { show: false },
      emphasis: {
        label: {
          show: true,
          fontSize: 14,
          fontWeight: 'bold'
        }
      },
      data: props.data.map((item, index) => ({
        ...item,
        itemStyle: { color: colors[index % colors.length] }
      }))
    }
  ]
}))
</script>

<template>
  <div class="pie-chart">
    <v-chart v-if="data.length > 0" :option="option" autoresize />
    <n-empty v-else description="暂无数据" />
  </div>
</template>

<style scoped>
.pie-chart {
  width: 100%;
  height: 280px;
}
</style>