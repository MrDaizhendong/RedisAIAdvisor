<script setup lang="ts">
/**
 * 全局应用布局。
 * <p>
 * 三栏结构：侧边导航（可折叠）+ 顶栏 + 内容区。
 * 内容区使用 page-fade 过渡动画实现页面切换效果。
 * </p>
 */
import SideNav from './SideNav.vue'
import HeaderBar from './HeaderBar.vue'
</script>

<template>
  <n-layout has-sider class="app-layout">
    <n-layout-sider
      bordered
      collapse-mode="width"
      :collapsed-width="64"
      :width="240"
    >
      <SideNav />
    </n-layout-sider>
    <n-layout>
      <n-layout-header bordered>
        <HeaderBar />
      </n-layout-header>
      <n-layout-content class="app-content">
        <router-view v-slot="{ Component }">
          <transition name="page-fade" mode="out-in">
            <component :is="Component" />
          </transition>
        </router-view>
      </n-layout-content>
    </n-layout>
  </n-layout>
</template>

<style scoped>
.app-layout {
  height: 100vh;
}

.app-content {
  padding: 24px;
  background: var(--n-color-body);
  overflow-y: auto;
}
</style>