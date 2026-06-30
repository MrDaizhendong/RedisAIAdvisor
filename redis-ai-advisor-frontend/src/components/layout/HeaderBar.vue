<script setup lang="ts">
/**
 * 顶栏组件。
 * <p>
 * 左侧：侧边栏折叠/展开按钮。
 * 中间：当前页面标题（从路由 meta 或 appStore 读取）。
 * 右侧：明暗主题切换按钮。
 * </p>
 */
import { useAppStore } from '@/stores/app'
import { useThemeStore } from '@/stores/theme'

const appStore = useAppStore()
const themeStore = useThemeStore()
</script>

<template>
  <div class="header-bar">
    <!-- 左侧：折叠按钮 -->
    <div class="header-left">
      <n-button
        text
        @click="appStore.toggleCollapsed"
        class="collapse-btn"
      >
        <span class="collapse-icon">{{ appStore.collapsed ? '☰' : '☰' }}</span>
      </n-button>
    </div>

    <!-- 中间：页面标题 -->
    <div class="header-center">
      <n-text class="page-title" depth="1" strong>
        {{ appStore.pageTitle }}
      </n-text>
    </div>

    <!-- 右侧：主题切换 -->
    <div class="header-right">
      <n-button
        text
        @click="themeStore.toggleTheme"
        class="theme-btn"
      >
        <span class="theme-icon">{{ themeStore.isDark ? '☀' : '🌙' }}</span>
      </n-button>
    </div>
  </div>
</template>

<style scoped>
.header-bar {
  display: flex;
  align-items: center;
  height: 48px;
  padding: 0 16px;
  background: var(--n-color);
}

.header-left {
  flex-shrink: 0;
}

.collapse-btn {
  font-size: 18px;
}

.collapse-icon {
  display: inline-block;
  width: 20px;
  text-align: center;
}

.header-center {
  flex: 1;
  display: flex;
  justify-content: center;
}

.page-title {
  font-size: 15px;
}

.header-right {
  flex-shrink: 0;
}

.theme-icon {
  font-size: 18px;
}
</style>