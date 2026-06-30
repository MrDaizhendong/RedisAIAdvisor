<script setup lang="ts">
/**
 * 根组件。
 * <p>
 * 使用 Naive UI 的 n-config-provider 包裹整个应用，
 * 从主题 Store 读取明暗模式状态和 themeOverrides，
 * 实现全局主题切换 + 自定义设计令牌覆盖。
 * </p>
 */
import { useThemeStore } from '@/stores/theme'
import { darkTheme, dateZhCN, zhCN } from 'naive-ui'

const themeStore = useThemeStore()
</script>

<template>
  <n-config-provider
    :theme="themeStore.isDark ? darkTheme : undefined"
    :theme-overrides="themeStore.themeOverrides"
    :locale="zhCN"
    :date-locale="dateZhCN"
  >
    <n-message-provider>
      <n-dialog-provider>
        <n-notification-provider>
          <router-view />
        </n-notification-provider>
      </n-dialog-provider>
    </n-message-provider>
  </n-config-provider>
</template>

<style>
body {
  margin: 0;
  padding: 0;
  font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto,
    'PingFang SC', 'Microsoft YaHei', sans-serif;
  -webkit-font-smoothing: antialiased;
  -moz-osx-font-smoothing: grayscale;
}
</style>