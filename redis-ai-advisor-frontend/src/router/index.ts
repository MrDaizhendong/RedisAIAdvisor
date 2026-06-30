import { createRouter, createWebHistory } from 'vue-router'
import type { RouteRecordRaw } from 'vue-router'

/**
 * 路由配置。
 * <p>
 * 使用 HTML5 History 模式，基路径为 /。
 * 根路由使用 AppLayout 作为布局组件，所有功能页面作为子路由。
 * 首页默认重定向到仪表板。
 * 所有页面组件使用路由懒加载。
 * </p>
 */

/** 各功能页面的路由 meta title */
const PAGE_TITLES: Record<string, string> = {
  dashboard: '仪表板总览',
  'memory-advisor': '内存优化顾问',
  'nl-query': '自然语言查询',
  'fault-diagnoser': '故障解释器',
  'design-advisor': '数据结构设计助手',
  settings: '设置'
}

const routes: RouteRecordRaw[] = [
  {
    path: '/',
    component: () => import('@/components/layout/AppLayout.vue'),
    redirect: '/dashboard',
    children: [
      {
        path: 'dashboard',
        name: 'Dashboard',
        component: () => import('@/views/DashboardView.vue'),
        meta: { title: PAGE_TITLES['dashboard'] }
      },
      {
        path: 'memory-advisor',
        name: 'MemoryAdvisor',
        component: () => import('@/views/MemoryAdvisorView.vue'),
        meta: { title: PAGE_TITLES['memory-advisor'] }
      },
      {
        path: 'nl-query',
        name: 'NlQuery',
        component: () => import('@/views/NlQueryView.vue'),
        meta: { title: PAGE_TITLES['nl-query'] }
      },
      {
        path: 'fault-diagnoser',
        name: 'FaultDiagnoser',
        component: () => import('@/views/FaultDiagnoserView.vue'),
        meta: { title: PAGE_TITLES['fault-diagnoser'] }
      },
      {
        path: 'design-advisor',
        name: 'DesignAdvisor',
        component: () => import('@/views/DesignAdvisorView.vue'),
        meta: { title: PAGE_TITLES['design-advisor'] }
      },
      {
        path: 'settings',
        name: 'Settings',
        component: () => import('@/views/SettingsView.vue'),
        meta: { title: PAGE_TITLES['settings'] }
      }
    ]
  }
]

const router = createRouter({
  history: createWebHistory(),
  routes
})

export default router