<script setup lang="ts">
/**
 * 侧边导航组件。
 * <p>
 * 使用 Naive UI n-menu 渲染 6 个功能菜单项，
 * 通过 vue-router 当前路径高亮对应菜单。
 * 顶部显示项目名称，折叠时显示缩写。
 * </p>
 */
import { h, computed } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import type { Component } from 'vue'
import { useAppStore } from '@/stores/app'

const router = useRouter()
const route = useRoute()
const appStore = useAppStore()

/** 菜单项配置 */
interface MenuItem {
  label: string
  key: string
  icon: () => Component
}

/** 简单的图标占位函数（@vicons 未安装时使用文字占位） */
function renderIcon(text: string): () => Component {
  return () => h('span', { class: 'menu-icon-placeholder' }, text)
}

const menuItems: MenuItem[] = [
  { label: '仪表板总览', key: '/dashboard', icon: renderIcon('📊') },
  { label: '内存优化', key: '/memory-advisor', icon: renderIcon('💾') },
  { label: '自然语言查询', key: '/nl-query', icon: renderIcon('🔍') },
  { label: '故障诊断', key: '/fault-diagnoser', icon: renderIcon('⚠️') },
  { label: '设计助手', key: '/design-advisor', icon: renderIcon('🛠') },
  { label: '设置', key: '/settings', icon: renderIcon('⚙') }
]

/** 当前激活菜单项 */
const activeKey = computed(() => route.path)

/** 菜单点击跳转 */
function handleMenuClick(key: string): void {
  router.push(key)
}
</script>

<template>
  <div class="side-nav">
    <!-- 项目名称 -->
    <div class="side-nav-brand">
      <span v-if="!appStore.collapsed" class="brand-text">Redis AI Advisor</span>
      <span v-else class="brand-abbr">RAA</span>
    </div>

    <n-menu
      :value="activeKey"
      :collapsed="appStore.collapsed"
      :collapsed-width="64"
      :collapsed-icon-size="22"
      :options="menuItems"
      :render-label="undefined"
      @update:value="handleMenuClick"
    />
  </div>
</template>

<style scoped>
.side-nav {
  display: flex;
  flex-direction: column;
  height: 100%;
}

.side-nav-brand {
  display: flex;
  align-items: center;
  justify-content: center;
  height: 48px;
  border-bottom: 1px solid var(--n-border-color);
  flex-shrink: 0;
}

.brand-text {
  font-size: 14px;
  font-weight: 600;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.brand-abbr {
  font-size: 16px;
  font-weight: 700;
  letter-spacing: 1px;
}

.menu-icon-placeholder {
  font-size: 16px;
  line-height: 1;
}
</style>