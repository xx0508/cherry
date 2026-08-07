import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'

// 常量路由：登录/401/404 + 首页（登录后布局内固定，不进动态菜单）
export const constantRoutes: RouteRecordRaw[] = [
  {
    path: '/login',
    name: 'Login',
    component: () => import('@/views/login/index.vue'),
    meta: { hidden: true }
  },
  {
    path: '/',
    component: () => import('@/layout/index.vue'),
    redirect: '/index',
    children: [
      {
        path: 'index',
        name: 'Dashboard',
        component: () => import('@/views/index.vue'),
        meta: { title: '首页', icon: 'dashboard' }
      }
    ]
  },
  {
    path: '/401',
    name: 'NoAuth',
    component: () => import('@/views/error/401.vue'),
    meta: { hidden: true }
  },
  {
    path: '/:pathMatch(.*)*',
    name: 'NotFound',
    component: () => import('@/views/error/404.vue'),
    meta: { hidden: true }
  }
]

const router = createRouter({
  history: createWebHistory(import.meta.env.VITE_BASE || '/'),
  routes: constantRoutes,
  scrollBehavior: () => ({ top: 0 })
})

export default router
