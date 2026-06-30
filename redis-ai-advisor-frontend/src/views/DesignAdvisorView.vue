<script setup lang="ts">
/**
 * 数据结构设计助手页面。
 * <p>
 * 提供对话式业务场景分析与 Redis 数据结构推荐，支持多轮对话、
 * 会话管理和 Markdown 渲染（通过 marked 库解析为 HTML）。
 * </p>
 */
import { ref, nextTick, onMounted, watch } from 'vue'
import { marked } from 'marked'
import hljs from 'highlight.js'
import 'highlight.js/styles/github-dark.css'
import { useAppStore } from '@/stores/app'
import {
  getDesignAdvice,
  getDesignSessions,
  getSessionMessages,
  deleteDesignSession,
  type DesignSession,
  type DesignMessage
} from '@/api/design'

const appStore = useAppStore()

// ==================== 状态 ====================

/** 本地消息 */
interface LocalMessage {
  id: number
  role: 'user' | 'assistant' | 'system'
  content: string
}

/** 会话 ID */
const sessionId = ref<string | null>(null)

/** 消息列表 */
const messages = ref<LocalMessage[]>([])

/** 输入框内容 */
const inputText = ref('')

/** 加载状态 */
const loading = ref(false)

/** 错误消息 */
const errorMsg = ref('')

/** 消息列表容器引用 */
const chatContainer = ref<HTMLElement | null>(null)

/** 示例问题列表 */
const exampleQuestions = [
  '记录用户最近 50 条浏览记录，支持按时间查询',
  '实现一个分布式锁，支持超时自动释放',
  '设计一个实时排行榜，数据量千万级',
  '缓存用户登录 Token，支持主动失效'
]

/** localStorage 键（仅用于保存当前 sessionId，不用于历史会话列表） */
const SESSION_KEY = 'redis-ai-advisor-design-session-id'

/** 历史侧边栏可见性 */
const historySidebarVisible = ref(true)

/** 历史会话列表（从后端 API 获取） */
const historySessions = ref<DesignSession[]>([])

/** 当前会话 ID */
const currentSessionId = ref<string | null>(null)

// ==================== 工具函数 ====================

/** 滚动到消息列表底部 */
async function scrollToBottom(): Promise<void> {
  await nextTick()
  if (chatContainer.value) {
    chatContainer.value.scrollTop = chatContainer.value.scrollHeight
  }
}

/** 消息 ID 计数器 */
let msgIdCounter = 0

/** 格式化历史会话时间 */
function formatHistoryTime(dateStr: string): string {
  try {
    const d = new Date(dateStr)
    const month = d.getMonth() + 1
    const day = d.getDate()
    const hours = d.getHours().toString().padStart(2, '0')
    const minutes = d.getMinutes().toString().padStart(2, '0')
    return `${month}-${day} ${hours}:${minutes}`
  } catch {
    return dateStr
  }
}

/** 将 Markdown 文本渲染为 HTML */
function renderMarkdown(content: string): string {
  marked.setOptions({
    highlight: function (code: string, lang: string) {
      if (lang && hljs.getLanguage(lang)) {
        return hljs.highlight(code, { language: lang }).value
      }
      return hljs.highlightAuto(code).value
    }
  })
  return marked.parse(content, { async: false }) as string
}

/** 为 AI 回复中的代码块添加复制按钮 */
function addCopyButtons() {
  nextTick(() => {
    const blocks = document.querySelectorAll('.assistant-content pre')
    blocks.forEach((block) => {
      if (block.querySelector('.copy-btn')) return
      const btn = document.createElement('button')
      btn.className = 'copy-btn'
      btn.textContent = '复制'
      btn.onclick = async () => {
        const code = block.querySelector('code')?.textContent || ''
        try {
          await navigator.clipboard.writeText(code)
          btn.textContent = '已复制'
          setTimeout(() => { btn.textContent = '复制' }, 2000)
        } catch {
          const textarea = document.createElement('textarea')
          textarea.value = code
          document.body.appendChild(textarea)
          textarea.select()
          document.execCommand('copy')
          document.body.removeChild(textarea)
          btn.textContent = '已复制'
          setTimeout(() => { btn.textContent = '复制' }, 2000)
        }
      }
      block.appendChild(btn)
    })
  })
}

/** 添加消息并返回新消息 */
function addMessage(role: LocalMessage['role'], content: string): LocalMessage {
  const msg: LocalMessage = { id: ++msgIdCounter, role, content }
  messages.value.push(msg)
  return msg
}

/** 保存 sessionId 到 localStorage */
function persistSessionId(): void {
  if (sessionId.value) {
    localStorage.setItem(SESSION_KEY, sessionId.value)
  } else {
    localStorage.removeItem(SESSION_KEY)
  }
}

/** 从后端加载历史会话列表 */
async function loadHistorySessions(): Promise<void> {
  try {
    historySessions.value = await getDesignSessions()
  } catch {
    historySessions.value = []
  }
}

/** 保存当前会话到历史列表（后端已自动保存，此函数保留为空桩） */
function saveCurrentSessionToHistory(): void {
  // 后端 POST /advise 已自动保存会话和消息，前端无需手动持久化
}

/** 切换到指定历史会话 */
async function switchSession(sessionId: string): Promise<void> {
  if (sessionId === currentSessionId.value) return
  currentSessionId.value = sessionId
  inputText.value = ''
  errorMsg.value = ''
  await restoreSession(sessionId)
  await scrollToBottom()
}

/** 删除历史会话 */
async function deleteHistorySession(sessionId: string): Promise<void> {
  try {
    await deleteDesignSession(sessionId)
  } catch {
    // 即使后端删除失败，也刷新列表
  }
  await loadHistorySessions()
  // 如果删除的是当前会话，新建会话
  if (sessionId === currentSessionId.value) {
    handleNewSession()
  }
}

// ==================== 方法 ====================

/** 发送消息 */
async function handleSend(): Promise<void> {
  const text = inputText.value.trim()
  if (!text || loading.value) return

  errorMsg.value = ''
  inputText.value = ''

  // 添加用户消息
  addMessage('user', text)
  await scrollToBottom()

  loading.value = true
  try {
    const result = await getDesignAdvice(sessionId.value, text)

    // 首次对话，保存 sessionId
    if (!sessionId.value) {
      sessionId.value = result.sessionId
      currentSessionId.value = result.sessionId
      persistSessionId()
    }

    // 添加 AI 回复
    addMessage('assistant', result.content)
    addCopyButtons()
    await scrollToBottom()

    // 刷新历史会话列表（后端已在 advise 中自动保存）
    await loadHistorySessions()
  } catch (err: unknown) {
    const msg = err instanceof Error ? err.message : '请求失败，请重试'
    errorMsg.value = msg
    addMessage('system', `请求失败：${msg}`)
    await scrollToBottom()
  } finally {
    loading.value = false
  }
}

/** 新建会话 */
function handleNewSession(): void {
  sessionId.value = null
  currentSessionId.value = null
  messages.value = []
  inputText.value = ''
  errorMsg.value = ''
  localStorage.removeItem(SESSION_KEY)
}

/** 结束会话 */
async function handleEndSession(): Promise<void> {
  if (!sessionId.value) return
  try {
    await deleteDesignSession(sessionId.value)
  } catch {
    // 即使后端删除失败，也清空前端状态
  }
  await loadHistorySessions()
  handleNewSession()
}

/** 恢复历史会话 */
async function restoreSession(sid: string): Promise<void> {
  sessionId.value = sid
  persistSessionId()
  try {
    const history = await getSessionMessages(sid)
    messages.value = []
    history
      .filter((m: DesignMessage) => m.role !== 'system')
      .forEach((m: DesignMessage) => {
        addMessage(m.role as 'user' | 'assistant', m.content)
      })
    addCopyButtons()
  } catch {
    // 历史加载失败，不阻塞
    sessionId.value = null
    currentSessionId.value = null
    localStorage.removeItem(SESSION_KEY)
  }
}

/** 输入框键盘事件 */
function handleKeydown(e: KeyboardEvent): void {
  if (e.key === 'Enter' && !e.shiftKey) {
    e.preventDefault()
    handleSend()
  }
}

// ==================== 初始化 ====================

onMounted(async () => {
  appStore.setPageTitle('数据结构设计助手')
  await loadHistorySessions()

  const savedId = localStorage.getItem(SESSION_KEY)
  if (savedId) {
    currentSessionId.value = savedId
    await restoreSession(savedId)
  }
})

// 消息变化时自动滚动
watch(
  () => messages.value.length,
  () => scrollToBottom()
)
</script>

<template>
  <div class="design-advisor">
    <!-- 顶部标题栏 -->
    <div class="advisor-header">
      <h2 class="advisor-title">数据结构设计助手</h2>
      <div class="header-actions">
        <n-button
          size="small"
          :disabled="loading"
          @click="handleNewSession"
        >
          新建会话
        </n-button>
        <n-button
          size="small"
          :disabled="!sessionId || loading"
          @click="handleEndSession"
        >
          结束会话
        </n-button>
      </div>
    </div>

    <!-- 错误提示 -->
    <n-alert
      v-if="errorMsg"
      type="error"
      :title="errorMsg"
      closable
      class="error-alert"
      @close="errorMsg = ''"
    />

    <!-- 主体：聊天区 + 历史侧边栏 -->
    <div class="advisor-body">
      <!-- 左侧聊天区域 -->
      <div class="chat-main">
        <div class="chat-messages-container">
          <div ref="chatContainer" class="chat-messages">
            <!-- 空状态 -->
            <div v-if="messages.length === 0 && !loading" class="empty-state">
              <div class="empty-state-title">开始一段新对话吧</div>
              <div class="empty-state-subtitle">请描述你的业务场景，AI 将为你推荐最适合的 Redis 数据结构</div>
              <div class="empty-state-tags">
                <n-tag
                  v-for="tag in exampleQuestions"
                  :key="tag"
                  class="example-tag"
                  @click="inputText = tag"
                >
                  {{ tag }}
                </n-tag>
              </div>
            </div>

            <!-- 消息列表 -->
            <div
              v-for="msg in messages"
              :key="msg.id"
              :class="['message-row', `message-${msg.role}`]"
            >
              <!-- 系统消息 -->
              <div v-if="msg.role === 'system'" class="message-system">
                <n-text depth="3" class="system-text">{{ msg.content }}</n-text>
              </div>

              <!-- 用户消息 -->
              <div v-else-if="msg.role === 'user'" class="message-user-wrapper">
                <div class="message-user-content">
                  <div class="message-bubble user-bubble">
                    {{ msg.content }}
                  </div>
                </div>
              </div>

              <!-- AI 消息 -->
              <div v-else class="message-assistant">
                <div class="assistant-content">
                  <div v-html="renderMarkdown(msg.content)" />
                </div>
              </div>
            </div>

            <!-- 加载状态 -->
            <div v-if="loading" class="message-row message-assistant">
              <div class="assistant-content loading-bubble">
                <n-skeleton
                  text
                  :repeat="3"
                  :animated="true"
                  style="width: 100%"
                />
              </div>
            </div>
          </div>
        </div>

        <!-- 底部输入区域 -->
        <div class="input-area">
          <n-input
            v-model:value="inputText"
            type="textarea"
            :autosize="{ minRows: 2, maxRows: 5 }"
            placeholder="描述你的业务场景，例如：记录用户最近 50 条浏览记录，支持按时间查询"
            :disabled="loading"
            @keydown="handleKeydown"
          />
          <n-button
            type="primary"
            :loading="loading"
            :disabled="!inputText.trim()"
            class="send-btn"
            @click="handleSend"
          >
            <template #icon>
              <span class="send-icon">&#9654;</span>
            </template>
            发送
          </n-button>
        </div>
      </div>

      <!-- 右侧历史会话侧边栏 -->
      <div v-if="historySidebarVisible" class="chat-history-sidebar">
        <div class="history-sidebar-header">
          <span>历史会话</span>
          <n-button text size="small" @click="historySidebarVisible = false">
            &#10005;
          </n-button>
        </div>
        <div class="history-list">
          <div
            v-for="s in historySessions"
            :key="s.sessionId"
            class="history-item"
            :class="{ active: s.sessionId === currentSessionId }"
            @click="switchSession(s.sessionId)"
          >
            <div class="history-item-title">{{ s.title }}</div>
            <div class="history-item-meta">
              <span class="history-item-time">{{ formatHistoryTime(s.lastActiveAt) }}</span>
              <n-button text size="tiny" class="history-delete-btn" @click.stop="deleteHistorySession(s.sessionId)">
                &#128465;
              </n-button>
            </div>
          </div>
          <div v-if="historySessions.length === 0" class="history-empty">
            暂无历史会话
          </div>
        </div>
      </div>

      <!-- 折叠态展开按钮 -->
      <div v-if="!historySidebarVisible" class="history-toggle" @click="historySidebarVisible = true">
        &#9664;
      </div>
    </div>
  </div>
</template>

<style scoped>
.design-advisor {
  display: flex;
  flex-direction: column;
  height: 100%;
}

.advisor-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 12px;
  flex-shrink: 0;
}

.advisor-title {
  margin: 0;
  font-size: 18px;
  font-weight: 600;
  color: var(--n-text-color);
}

.header-actions {
  display: flex;
  gap: 8px;
}

.error-alert {
  margin-bottom: 12px;
  flex-shrink: 0;
}

/* ========== 主体：聊天区 + 历史侧边栏 ========== */

.advisor-body {
  display: flex;
  flex: 1;
  overflow: hidden;
  position: relative;
}

.chat-main {
  flex: 1;
  display: flex;
  flex-direction: column;
  min-width: 0;
}

.chat-messages-container {
  flex: 1;
  overflow-y: auto;
  padding: 16px 24px;
  background-color: transparent;
}

.chat-messages {
  padding: 8px 4px;
}

.empty-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  height: 100%;
  gap: 16px;
  padding: 40px 20px;
}

.empty-state-title {
  font-size: 20px;
  font-weight: 500;
  color: var(--n-text-color);
}

.empty-state-subtitle {
  font-size: 14px;
  color: var(--n-text-color-3);
  text-align: center;
  max-width: 400px;
}

.empty-state-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  justify-content: center;
  max-width: 500px;
}

.example-tag {
  cursor: pointer;
  transition: all 0.2s ease;
}

.example-tag:hover {
  transform: translateY(-1px);
  box-shadow: 0 2px 6px rgba(0, 0, 0, 0.15);
}

/* 消息行 */
.message-row {
  margin-bottom: 16px;
}

/* 系统消息 */
.message-system {
  text-align: center;
  padding: 4px 0;
}

.system-text {
  font-size: 12px;
}

/* 用户消息 - 右对齐 */
.message-user-wrapper {
  display: flex;
  justify-content: flex-end;
}

.message-user-content {
  display: inline-block;
  max-width: 75%;
}

/* AI 消息 - 左对齐 */
.message-assistant {
  max-width: 85%;
}

/* 消息气泡 */
.message-bubble {
  padding: 10px 14px;
  border-radius: 10px;
  line-height: 1.6;
  font-size: 14px;
  word-break: break-word;
}

.user-bubble {
  background: var(--n-color-target);
  color: var(--n-text-color);
  border-radius: 12px;
  padding: 10px 14px;
  word-break: normal;
  overflow-wrap: break-word;
  min-width: 2em;
}

.assistant-content {
  /* AI 消息扁平化：无背景、无边框、无阴影 */
}

.assistant-content :deep(h1),
.assistant-content :deep(h2),
.assistant-content :deep(h3) {
  margin-top: 8px;
  margin-bottom: 6px;
  font-size: 15px;
  font-weight: 600;
}

.assistant-content :deep(p) {
  margin: 4px 0;
}

.assistant-content :deep(pre) {
  position: relative;
  margin: 12px 0;
  padding: 16px;
  background-color: #1a1a2e;
  border-radius: 8px;
  overflow-x: auto;
}

.assistant-content :deep(code) {
  font-family: 'SFMono-Regular', 'Consolas', 'Liberation Mono', 'Menlo', monospace;
  font-size: 13px;
  line-height: 1.6;
}

.assistant-content :deep(.copy-btn) {
  position: absolute;
  top: 8px;
  right: 8px;
  padding: 4px 10px;
  font-size: 12px;
  color: rgba(255, 255, 255, 0.6);
  background-color: rgba(255, 255, 255, 0.08);
  border: 1px solid rgba(255, 255, 255, 0.12);
  border-radius: 4px;
  cursor: pointer;
  transition: all 0.2s ease;
  z-index: 10;
}

.assistant-content :deep(.copy-btn:hover) {
  color: rgba(255, 255, 255, 0.9);
  background-color: rgba(255, 255, 255, 0.15);
}

.assistant-content :deep(blockquote) {
  margin: 6px 0;
  padding: 4px 12px;
  border-left: 3px solid var(--n-color-target);
  color: var(--n-text-color-2);
}

.assistant-content :deep(ul),
.assistant-content :deep(ol) {
  padding-left: 20px;
  margin: 4px 0;
}

.assistant-content :deep(table) {
  border-collapse: collapse;
  margin: 8px 0;
  font-size: 13px;
}

.assistant-content :deep(th),
.assistant-content :deep(td) {
  border: 1px solid var(--n-border-color);
  padding: 4px 8px;
  text-align: left;
}

.assistant-content :deep(th) {
  background: var(--n-color-embedded);
  font-weight: 600;
}

.loading-bubble {
  min-width: 200px;
}

/* 底部输入区域 */
.input-area {
  position: relative;
  display: flex;
  flex-direction: column;
  flex-shrink: 0;
  border-top: 1px solid var(--n-border-color);
  padding: 12px 16px;
}

.input-area :deep(.n-input) {
  flex: 1;
}

.send-btn {
  align-self: flex-end;
  margin-top: 8px;
}

.send-icon {
  font-size: 10px;
  display: inline-block;
}

/* ========== 历史会话侧边栏 ========== */

.chat-history-sidebar {
  width: 220px;
  flex-shrink: 0;
  border-left: 1px solid var(--n-border-color);
  background: var(--n-color-embedded);
  display: flex;
  flex-direction: column;
  overflow-y: auto;
}

.history-sidebar-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 12px;
  font-size: 14px;
  font-weight: 600;
  color: var(--n-text-color);
  border-bottom: 1px solid var(--n-border-color);
  flex-shrink: 0;
}

.history-list {
  flex: 1;
  overflow-y: auto;
  padding: 8px;
}

.history-item {
  padding: 8px 10px;
  border-radius: 6px;
  cursor: pointer;
  transition: background-color 0.15s ease;
  margin-bottom: 2px;
}

.history-item:hover {
  background-color: var(--n-color-hover);
}

.history-item.active {
  background-color: var(--n-color-active);
}

.history-item-title {
  font-size: 13px;
  color: var(--n-text-color);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  margin-bottom: 2px;
}

.history-item-meta {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.history-item-time {
  font-size: 11px;
  color: var(--n-text-color-3);
}

.history-delete-btn {
  flex-shrink: 0;
  margin-left: 4px;
  opacity: 0;
  transition: opacity 0.15s ease;
}

.history-item:hover .history-delete-btn {
  opacity: 1;
}

.history-empty {
  padding: 24px 12px;
  text-align: center;
  font-size: 13px;
  color: var(--n-text-color-3);
}

/* 折叠态展开按钮 */
.history-toggle {
  position: absolute;
  right: 0;
  top: 50%;
  transform: translateY(-50%);
  width: 24px;
  height: 48px;
  display: flex;
  align-items: center;
  justify-content: center;
  background: var(--n-color-embedded);
  border: 1px solid var(--n-border-color);
  border-right: none;
  border-radius: 6px 0 0 6px;
  cursor: pointer;
  color: var(--n-text-color-3);
  font-size: 12px;
  transition: all 0.15s ease;
  z-index: 10;
}

.history-toggle:hover {
  color: var(--n-text-color);
  background: var(--n-color-hover);
}
</style>