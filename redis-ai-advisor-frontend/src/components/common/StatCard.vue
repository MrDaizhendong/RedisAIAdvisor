<script setup lang="ts">
/**
 * 统计卡片组件。
 * <p>
 * 使用 n-card 包裹，内部使用 vue-countup-v3 实现数字滚动动画。
 * 左侧彩色边框指示类别，鼠标悬浮微动效果。
 * </p>
 */
import CountUp from 'vue-countup-v3'

interface Props {
  /** 卡片标题 */
  title: string
  /** 数值 */
  value: number
  /** 数值前缀 */
  prefix?: string
  /** 数值后缀 */
  suffix?: string
  /** 左侧边框颜色 */
  color?: string
}

const props = withDefaults(defineProps<Props>(), {
  prefix: '',
  suffix: '',
  color: '#4F46E5'
})
</script>

<template>
  <n-card
    class="stat-card"
    :style="{ borderLeft: `4px solid ${props.color}` }"
  >
    <div class="stat-title">{{ props.title }}</div>
    <div class="stat-value">
      <span v-if="props.prefix" class="stat-prefix">{{ props.prefix }}</span>
      <CountUp :end-val="props.value" :duration="1.5" />
      <span v-if="props.suffix" class="stat-suffix">&nbsp;{{ props.suffix }}</span>
    </div>
  </n-card>
</template>

<style scoped>
.stat-card {
  transition: transform 0.2s var(--transition-standard);
}

.stat-card:hover {
  transform: translateY(-2px);
}

.stat-title {
  font-size: 13px;
  color: var(--n-text-color-3);
  margin-bottom: 8px;
}

.stat-value {
  font-size: 28px;
  font-weight: 600;
  color: var(--n-text-color);
  display: flex;
  align-items: baseline;
}

.stat-prefix,
.stat-suffix {
  font-size: 14px;
  font-weight: 400;
  color: var(--n-text-color-3);
}
</style>