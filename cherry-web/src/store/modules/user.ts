import { defineStore } from 'pinia'
import { ref } from 'vue'
import { getToken, setToken, removeToken } from '@/utils/auth'
import { getUserInfo, getRouters, logout as apiLogout, refresh as apiRefresh } from '@/api/auth'
import type { UserInfoVo, RouterVo } from '@/api/types'
import { generateRoutes } from '@/router/dynamic'

export const useUserStore = defineStore('user', () => {
  // access token 仅驻内存（§9：关页/刷新丢失，靠 httpOnly refresh cookie 重建）
  const token = ref<string | null>(getToken())
  const userInfo = ref<UserInfoVo | null>(null)
  const roles = ref<string[]>([])
  const perms = ref<string[]>([])
  const routers = ref<RouterVo[]>([])
  /** 动态路由是否已载入（防每次导航重复拉 getRouters） */
  const routesLoaded = ref(false)

  async function fetchUserInfo(): Promise<void> {
    const info = await getUserInfo()
    userInfo.value = info
    roles.value = info.roles ?? []
    perms.value = info.perms ?? []
  }

  async function fetchRoutes() {
    const list = await getRouters()
    routers.value = list
    routesLoaded.value = true
    return generateRoutes(list)
  }

  function setAccessToken(t: string): void {
    token.value = t
    setToken(t)
  }

  async function refreshToken(): Promise<void> {
    const res = await apiRefresh()
    setAccessToken(res.accessToken)
  }

  function reset(): void {
    token.value = null
    userInfo.value = null
    roles.value = []
    perms.value = []
    routers.value = []
    routesLoaded.value = false
    removeToken()
  }

  async function logout(): Promise<void> {
    try {
      await apiLogout()
    } catch {
      // 登出失败亦清前端态（refresh cookie 由后端清）
    }
    reset()
  }

  return {
    token,
    userInfo,
    roles,
    perms,
    routers,
    routesLoaded,
    fetchUserInfo,
    fetchRoutes,
    setAccessToken,
    refreshToken,
    logout,
    reset
  }
})
