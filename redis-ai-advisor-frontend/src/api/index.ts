import axios from 'axios'

/**
 * Axios 实例，统一基础 URL 和超时配置。
 * <p>
 * baseURL 为 /api/redis-ai，通过 Vite 代理转发到后端 localhost:8080。
 * </p>
 */
const apiClient = axios.create({
  baseURL: '/api/redis-ai',
  timeout: 10000,
  headers: {
    'Content-Type': 'application/json'
  }
})

export default apiClient

/** 后端统一响应包装 */
export interface ApiResponse<T> {
  code: number
  message: string
  data: T
  timestamp: number
}