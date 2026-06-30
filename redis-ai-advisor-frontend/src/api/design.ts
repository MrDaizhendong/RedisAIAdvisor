import apiClient, { ApiResponse } from './index'

/**
 * 数据结构设计助手 API 响应类型。
 */

/** 设计建议对话消息 */
export interface ConversationMessage {
  role: string
  content: string
}

/** 设计建议返回结果 */
export interface AdviceResponse {
  sessionId: string
  content: string
}

/** 标准 API 响应包装 */

/**
 * 获取设计建议。获取数据结构设计建议（多轮对话）。
 * 如果 sessionId 为 null，前端自动生成新会话 ID。
 */
export async function getDesignAdvice(
  sessionId: string | null,
  userInput: string
): Promise<AdviceResponse> {
  const sid = sessionId ?? generateSessionId()
  const response = await apiClient.post<ApiResponse<string>>(
    '/design/advise',
    null,
    { params: { sessionId: sid, userInput } }
  )
  return {
    sessionId: sid,
    content: response.data.data
  }
}

/**
 * 结束并清理指定会话。
 */
export async function endConversation(sessionId: string): Promise<void> {
  await apiClient.delete(`/design/conversation/${sessionId}`)
}

/**
 * 获取指定会话的对话历史。
 */
export async function getConversationHistory(
  sessionId: string
): Promise<ConversationMessage[]> {
  const response = await apiClient.get<ApiResponse<ConversationMessage[]>>(
    `/design/history/${sessionId}`
  )
  return response.data.data
}

/** 会话列表项 */
export interface DesignSession {
  sessionId: string
  title: string
  messageCount: number
  lastActiveAt: string
}

/** 会话消息 */
export interface DesignMessage {
  role: string
  content: string
}

/**
 * 获取当前用户的所有历史会话列表。
 */
export async function getDesignSessions(): Promise<DesignSession[]> {
  const response = await apiClient.get<ApiResponse<DesignSession[]>>('/design/sessions')
  return response.data.data
}

/**
 * 获取指定会话的所有消息。
 */
export async function getSessionMessages(
  sessionId: string
): Promise<DesignMessage[]> {
  const response = await apiClient.get<ApiResponse<DesignMessage[]>>(
    `/design/sessions/${sessionId}/messages`
  )
  return response.data.data
}

/**
 * 删除指定会话及其所有消息。
 */
export async function deleteDesignSession(sessionId: string): Promise<void> {
  await apiClient.delete(`/design/sessions/${sessionId}`)
}

/** 生成唯一会话 ID */
function generateSessionId(): string {
  return `session-${Date.now().toString(36)}-${Math.random().toString(36).substring(2, 8)}`
}