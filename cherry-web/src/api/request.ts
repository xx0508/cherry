import axios, { type AxiosError, type AxiosInstance, type InternalAxiosRequestConfig } from 'axios'
import { getToken, setToken, removeToken } from '@/utils/auth'
import type { LoginResponse, ProblemDetail } from './types'

/**
 * 归一化 API 错误（后端 ProblemDetail + 安全头）。
 * - detail：后端 ProblemDetail.detail（i18n 已本地化，§10.5），前端直接渲染。
 * - captchaRequired：登录 401 时后端可能置 X-Captcha-Required: true（失败升级验证码，§6.3）。
 * - retryAfter：429 限流的 Retry-After（秒，§8/§10.4；429 非 401、不触发 refresh）。
 */
export interface ApiError {
  status: number
  code?: number
  detail?: string
  captchaRequired?: boolean
  retryAfter?: number
}

/** 由 store 注入的回调（避 request <-> store 循环依赖）。 */
interface AuthHandlers {
  onTokenRefreshed: (token: string) => void
  onForceLogout: () => void | Promise<void>
}

let handlers: AuthHandlers | null = null
export function setAuthHandlers(h: AuthHandlers): void {
  handlers = h
}

/**
 * 显式 refresh 标志：guard 重建会话时置 true -> refresh 401 不触发 onForceLogout
 * （由 guard 自身带 redirect 查询重定向至登录页）。会话期 access 过期自动续期（隐式）
 * 置 false -> refresh 401 触发 onForceLogout 强制登出（CAS used=0 失配=被踢/重放，§6.3）。
 */
let explicitRefresh = false
export function beginExplicitRefresh(): void {
  explicitRefresh = true
}
export function endExplicitRefresh(): void {
  explicitRefresh = false
}

const service: AxiosInstance = axios.create({
  baseURL: import.meta.env.VITE_BASE || '/',
  timeout: 30000,
  withCredentials: true // 带 refresh httpOnly cookie（同源/同站，§9）
})

// 请求拦截：附 access token（refresh 走 cookie 自动携带，§9）
service.interceptors.request.use((config: InternalAxiosRequestConfig) => {
  const token = getToken()
  if (token) {
    config.headers.set('Authorization', `Bearer ${token}`)
  }
  return config
})

// ---- 401 单飞 refresh（§9：并发 401 共享一个 refresh promise、仅发一次） ----
// 多标签协调为 v1 已知限制：两标签各发 /auth/refresh 并发同 refresh_id、CAS used=0->1
// 次失配判重放误触全踢（§6.3）。单飞仅管单标签内并发 401；跨标签须 BroadcastChannel
// 串行化（TODO P7/P8）。v1 显式记为限制、勿默写单标签假设（§9）。
let refreshing: Promise<string> | null = null

async function refreshToken(): Promise<string> {
  // refresh 自身经 service 发出 -> 其 401 由拦截器 isRefresh 分支处理（onForceLogout + reject）
  const res = await service.post<LoginResponse, LoginResponse>('/auth/refresh')
  setToken(res.accessToken)
  handlers?.onTokenRefreshed(res.accessToken)
  return res.accessToken
}

function toApiError(error: AxiosError<ProblemDetail>): ApiError {
  if (error.response) {
    const { status, data, headers } = error.response
    return {
      status,
      code: data?.code,
      detail: data?.detail,
      captchaRequired: headers?.['x-captcha-required'] === 'true',
      retryAfter: headers?.['retry-after'] ? Number(headers['retry-after']) : undefined
    }
  }
  return { status: 0, detail: '网络错误，请检查连接' }
}

// 响应拦截：成功解包 response.data；错误归一化 + 401 refresh 重试
service.interceptors.response.use(
  (response) => {
    const body = response.data
    // Unwrap /system/* success wrappers (code always 200; errors -> ProblemDetail via HTTP status, §8).
    // Result<T>={code,msg,data} -> data; PageResult<T>={code,msg,rows,total} -> {rows,total}.
    // /auth/* direct objects (no numeric code) pass through unchanged.
    if (body && typeof body === 'object' && !Array.isArray(body)) {
      const obj = body as Record<string, unknown>
      if (typeof obj.code === 'number') {
        if (obj.code !== 200) {
          // business-error fallback (normative path is ProblemDetail via HTTP status)
          return Promise.reject({ status: response.status, code: obj.code, detail: obj.msg as string })
        }
        if ('rows' in obj && 'total' in obj) return { rows: obj.rows, total: obj.total }
        if ('data' in obj) return obj.data
      }
    }
    return body
  },
  async (error: AxiosError<ProblemDetail>) => {
    const original = error.config as InternalAxiosRequestConfig & { _retry?: boolean }
    const status = error.response?.status
    const url = original?.url ?? ''

    if (status === 401) {
      // refresh 自身 401 -> CAS used=0 失配=被重放/被踢触发全踢（§6.3）
      if (url.includes('/auth/refresh')) {
        removeToken()
        if (!explicitRefresh) await handlers?.onForceLogout()
        return Promise.reject(toApiError(error))
      }
      // 登录 401 -> 正常凭据错误（后端空体、不 refresh、不登出），交登录页处理
      if (url.includes('/auth/login')) {
        return Promise.reject(toApiError(error))
      }
      // 普通 API 401（access 过期）-> 单飞 refresh + 重试（_retry 防重入死循环）
      if (!original._retry) {
        original._retry = true
        if (!refreshing) {
          refreshing = refreshToken().finally(() => {
            refreshing = null
          })
        }
        try {
          const newToken = await refreshing
          original.headers.set('Authorization', `Bearer ${newToken}`)
          return service(original)
        } catch {
          return Promise.reject(toApiError(error))
        }
      }
    }

    return Promise.reject(toApiError(error))
  }
)

export default service
