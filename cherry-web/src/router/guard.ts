import type { Router } from 'vue-router'
import NProgress from 'nprogress'
import { useUserStore } from '@/store/modules/user'
import { beginExplicitRefresh, endExplicitRefresh } from '@/api/request'

// 免鉴权白名单（登录页/错误页）
const WHITE_LIST = ['/login', '/401', '/404']

/**
 * 全局前置守卫（§9）。
 * - 有 access token：拉用户信息+动态路由（首次）后放行；已加载直放行。
 * - 无 token（关页/刷新后内存丢失）：尝试 /auth/refresh 重建会话（显式 refresh、
 *   不触发 onForceLogout）-> 成功载路由放行；失败重定向登录（带 redirect 查询）。
 */
export function setupRouterGuard(router: Router): void {
  router.beforeEach(async (to, _from, next) => {
    NProgress.start()
    const userStore = useUserStore()

    if (userStore.token) {
      if (to.path === '/login') {
        next({ path: '/' })
        return
      }
      if (userStore.routesLoaded) {
        next()
        return
      }
      try {
        await userStore.fetchUserInfo()
        const dynamic = await userStore.fetchRoutes()
        dynamic.forEach((r) => router.addRoute(r))
        next({ ...to, replace: true })
      } catch {
        await userStore.logout()
        next(`/login?redirect=${encodeURIComponent(to.fullPath)}`)
      }
      return
    }

    // 无 token
    if (WHITE_LIST.includes(to.path)) {
      next()
      return
    }
    beginExplicitRefresh()
    try {
      await userStore.refreshToken()
      await userStore.fetchUserInfo()
      const dynamic = await userStore.fetchRoutes()
      dynamic.forEach((r) => router.addRoute(r))
      next({ ...to, replace: true })
    } catch {
      next(`/login?redirect=${encodeURIComponent(to.fullPath)}`)
    } finally {
      endExplicitRefresh()
    }
  })

  router.afterEach(() => {
    NProgress.done()
  })
}
