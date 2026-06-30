import type { GlobalThemeOverrides } from 'naive-ui'

/**
 * 亮色主题覆盖配置。
 * <p>
 * 与 codingrules.md 第四章 4.1 节完全一致。
 * 定义靛蓝主色系、圆角、阴影、字体等全局设计令牌。
 * Naive UI 所有组件自动应用此覆盖。
 * </p>
 */
export const lightThemeOverrides: GlobalThemeOverrides = {
  common: {
    primaryColor: '#4F46E5',
    primaryColorHover: '#6366F1',
    primaryColorPressed: '#4338CA',
    primaryColorSuppl: '#818CF8',
    infoColor: '#0EA5E9',
    successColor: '#10B981',
    warningColor: '#F59E0B',
    errorColor: '#EF4444',
    borderRadius: '8px',
    fontSize: '14px',
    fontFamily: '-apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, "PingFang SC", "Microsoft YaHei", sans-serif'
  },
  Card: {
    borderRadius: '12px',
    boxShadow: '0 1px 3px 0 rgba(0, 0, 0, 0.04), 0 1px 2px -1px rgba(0, 0, 0, 0.03)',
    boxShadowHover: '0 4px 12px 0 rgba(0, 0, 0, 0.06), 0 2px 4px -2px rgba(0, 0, 0, 0.04)'
  },
  Button: {
    borderRadiusMedium: '8px',
    boxShadow: '0 1px 2px 0 rgba(0, 0, 0, 0.03)',
    boxShadowHover: '0 2px 6px 0 rgba(0, 0, 0, 0.05)'
  }
}