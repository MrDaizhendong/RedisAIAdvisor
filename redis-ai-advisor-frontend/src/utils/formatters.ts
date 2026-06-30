/**
 * 格式化工具函数。
 * <p>
 * 提供数字格式化、内存单位转换等通用工具方法。
 * </p>
 */

/**
 * 格式化字节数为可读字符串。
 *
 * @param bytes 字节数
 * @returns 格式化后的字符串，如 "1.50 GB"
 */
export function formatBytes(bytes: number): string {
  if (bytes <= 0) return '0 B'
  const units = ['B', 'KB', 'MB', 'GB', 'TB']
  const digitGroups = Math.floor(Math.log(bytes) / Math.log(1024))
  const idx = Math.min(digitGroups, units.length - 1)
  return `${(bytes / Math.pow(1024, idx)).toFixed(2)} ${units[idx]}`
}

/**
 * 格式化数字为千分位字符串。
 *
 * @param num 数字
 * @returns 千分位格式字符串，如 "1,234,567"
 */
export function formatNumber(num: number): string {
  return num.toLocaleString('zh-CN')
}

/**
 * 格式化百分比。
 *
 * @param value 0-100 的数值
 * @returns 百分比字符串，如 "85.5%"
 */
export function formatPercent(value: number): string {
  return `${value.toFixed(1)}%`
}

/**
 * 严重级别映射。
 */
export const severityMap: Record<string, string> = {
  critical: '严重',
  warning: '警告',
  info: '信息'
}

/**
 * 严重级别颜色映射。
 */
export const severityColorMap: Record<string, string> = {
  critical: '#EF4444',
  warning: '#F59E0B',
  info: '#0EA5E9'
}