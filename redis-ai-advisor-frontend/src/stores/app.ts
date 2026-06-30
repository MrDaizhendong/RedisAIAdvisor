import { defineStore } from 'pinia'
import { ref } from 'vue'

/**
 * 应用全局状态管理 Store。
 * <p>
 * 管理侧边栏折叠状态和当前页面标题。
 * </p>
 */
export const useAppStore = defineStore('app', () => {
  /** 侧边栏是否折叠 */
  const collapsed = ref<boolean>(false)

  /** 当前页面标题 */
  const pageTitle = ref<string>('Redis AI Advisor')

  /** 切换侧边栏折叠状态 */
  function toggleCollapsed(): void {
    collapsed.value = !collapsed.value
  }

  /** 设置当前页面标题 */
  function setPageTitle(title: string): void {
    pageTitle.value = title
  }

  return { collapsed, pageTitle, toggleCollapsed, setPageTitle }
})