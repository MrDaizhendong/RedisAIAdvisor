import type { GlobalThemeOverrides } from 'naive-ui'

/**
 * 暗色主题覆盖配置。
 * <p>
 * 基于亮色主题覆盖，保持主色系不变。
 * Naive UI 暗色主题（darkTheme）会自动调整大部分颜色，
 * 此处仅微调卡片和按钮的阴影，使其在暗色背景下更柔和。
 * </p>
 */
export const darkThemeOverrides: GlobalThemeOverrides = {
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
    boxShadow: '0 1px 3px 0 rgba(0, 0, 0, 0.12), 0 1px 2px -1px rgba(0, 0, 0, 0.10)',
    boxShadowHover: '0 4px 12px 0 rgba(0, 0, 0, 0.18), 0 2px 4px -2px rgba(0, 0, 0, 0.12)'
  },
  Button: {
    borderRadiusMedium: '8px',
    boxShadow: '0 1px 2px 0 rgba(0, 0, 0, 0.10)',
    boxShadowHover: '0 2px 6px 0 rgba(0, 0, 0, 0.15)'
  }
}