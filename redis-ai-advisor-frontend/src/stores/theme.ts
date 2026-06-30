import { defineStore } from 'pinia'
import { ref, computed, watch } from 'vue'
import type { GlobalThemeOverrides } from 'naive-ui'
import { lightThemeOverrides } from '@/styles/light-overrides'
import { darkThemeOverrides } from '@/styles/dark-overrides'

/**
 * 主题状态管理 Store。
 * <p>
 * 管理明暗模式切换，状态持久化到 localStorage。
 * 初始化时优先读取 localStorage 中的偏好，否则检测系统偏好。
 * 导出 themeOverrides 计算属性，供 App.vue 的 n-config-provider 使用。
 * </p>
 */
export const useThemeStore = defineStore('theme', () => {
  /** 是否为暗色模式 */
  const isDark = ref<boolean>(loadThemePreference())

  /**
   * 读取主题偏好：localStorage > 系统偏好 > 默认浅色。
   */
  function loadThemePreference(): boolean {
    const stored = localStorage.getItem('theme-preference')
    if (stored !== null) {
      return stored === 'dark'
    }
    // 检测系统偏好
    if (window.matchMedia && window.matchMedia('(prefers-color-scheme: dark)').matches) {
      return true
    }
    return false
  }

  /**
   * 切换明暗模式。
   */
  function toggleTheme(): void {
    isDark.value = !isDark.value
  }

  /**
   * Naive UI 全局主题覆盖。
   * <p>
   * 根据当前明暗模式动态返回对应的 themeOverrides 对象。
   * 绑定到 n-config-provider 的 :theme-overrides 属性。
   * </p>
   */
  const themeOverrides = computed<GlobalThemeOverrides>(() =>
    isDark.value ? darkThemeOverrides : lightThemeOverrides
  )

  // 持久化到 localStorage
  watch(isDark, (val) => {
    localStorage.setItem('theme-preference', val ? 'dark' : 'light')
  })

  return { isDark, themeOverrides, toggleTheme }
})