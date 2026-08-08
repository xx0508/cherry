import axios, { type AxiosError, type AxiosInstance, type InternalAxiosRequestConfig } from 'axios'
import { getToken, setToken, removeToken } from '@/utils/auth'
import { isCryptoPath, prepareCryptoRequest, decryptResponseBody } from '@/utils/crypto'
import i18n from '@/locales'
import type { FieldErrorInfo, LoginResponse, ProblemDetail } from './types'

/**
 * 归一化 API 错误（后端 ProblemDetail + 安全头）。
 * - detail：后端 ProblemDetail.detail（i18n 已本地化，§10.5），前端直接渲染。
 * - captchaRequired：登录 401 时后端可能置 X-Captcha-Required: true（失败升级验证码，§6.3）。
 * - retryAfter：429 限流的 Retry-After（秒，§8/§10.4；429 非 401、不触发 refresh）。
 * - errors：字段级校验错误（400 VALIDATION_FAILED，§8/§10.5；前端表单按 field 回显）。
 */
export interface ApiError {
  status: number
  code?: number
  detail?: string
  captchaRequired?: boolean
  retryAfter?: number
  /** 字段级校验错误（400 VALIDATION_FAILED，§8/§10.5；前端表单按 field 回显） */
  errors?: FieldErrorInfo[]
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

// 请求拦截：附 access token（refresh 走 cookie 自动携带，§9）；§7 命中加密路径 -> AES-GCM 加密 body + RSA 包裹 AES 密钥
service.interceptors.request.use(async (config: InternalAxiosRequestConfig) => {
  const token = getToken()
  if (token) {
    config.headers.set('Authorization', `Bearer ${token}`)
  }
  // §10.5：Accept-Language 同步前端 i18n locale -> 后端 ProblemDetail.detail 本地化与 UI 语言一致
  config.headers.set('Accept-Language', i18n.global.locale.value)
  // §7 业务报文加密（VITE_CRYPTO_ENABLED=true 启用）：命中路径随机 AES 密钥 -> RSA 公钥包裹置 X-Crypto-Key、
  // body AES-GCM 加密、iv 置 X-Crypto-Iv；GET 无 body 仅置 X-Crypto-Key 供响应加密。responseType=arraybuffer 以取原始密文。
  // retry（401 refresh 后）复用已加密体（_cryptoEncrypted 标记避对 ciphertext 二次加密，§9）。
  if (isCryptoPath(config.url)) {
    const cryptoConfig = config as InternalAxiosRequestConfig & { _cryptoKey?: CryptoKey; _cryptoEncrypted?: boolean }
    if (!cryptoConfig._cryptoEncrypted) {
      const ctx = await prepareCryptoRequest(config, config.data)
      config.headers.set('X-Crypto-Key', ctx.xCryptoKey)
      if (ctx.xCryptoIv) {
        config.headers.set('X-Crypto-Iv', ctx.xCryptoIv)
      }
      if (ctx.body) {
        config.data = ctx.body
        config.headers.set('Content-Type', 'application/json')
      }
      config.responseType = 'arraybuffer'
      cryptoConfig._cryptoKey = ctx.aesKey
      cryptoConfig._cryptoEncrypted = true
    }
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

export function toApiError(error: unknown): ApiError {
  // axios 错误：带 response（ProblemDetail 或 filter 级 {code,msg}）
  if (error && typeof error === 'object' && 'response' in error) {
    const { status, data, headers } = (error as AxiosError<ProblemDetail>).response!
    return {
      status,
      code: data?.code,
      // ProblemDetail.detail 优先；filter 级 {code,msg} 响应无 detail -> 回退 msg（§8/§10.5 双形态兼容）
      detail: data?.detail ?? (data as { msg?: string } | undefined)?.msg,
      captchaRequired: headers?.['x-captcha-required'] === 'true',
      retryAfter: headers?.['retry-after'] ? Number(headers['retry-after']) : undefined,
      errors: data?.errors
    }
  }
  // 拦截器 success handler 归一化的业务错误（{status,code,detail}）或已归一的 ApiError（含 errors）：透传字段
  if (error && typeof error === 'object' && 'status' in error) {
    const e = error as ApiError
    return {
      status: e.status,
      code: e.code,
      detail: e.detail,
      errors: e.errors,
      captchaRequired: e.captchaRequired,
      retryAfter: e.retryAfter
    }
  }
  return { status: 0, detail: '网络错误，请检查连接' }
}

/**
 * 解析错误展示文案（§10.5「后端主导 + 前端兜底」）。
 * 优先用后端 ProblemDetail.detail（已按 Accept-Language 本地化、前端直渲染）；
 * detail 缺失（filter 级 {code,msg} 响应未带 detail、网络错误）-> 按业务码/HTTP 码查前端
 * apiError 字典兜底（zh/en，键对齐 ResultCode.code）；再缺失 -> 网络错误文案。
 */
export function resolveApiErrorDetail(err: ApiError): string {
  if (err.detail) return err.detail
  const g = i18n.global
  if (err.code != null && g.te(`apiError.${err.code}`)) return g.t(`apiError.${err.code}`)
  if (err.status != null && g.te(`apiError.${err.status}`)) return g.t(`apiError.${err.status}`)
  return g.t('error.networkError')
}

// 响应拦截：成功解包 response.data；错误归一化 + 401 refresh 重试
service.interceptors.response.use(
  async (response) => {
    // §7 加密路径：先按 X-Crypto-Iv 头解密（缺则明文 security 旁路），再按 Result<T>/ProblemDetail 解析
    const cryptoConfig = response.config as InternalAxiosRequestConfig & { _cryptoKey?: CryptoKey }
    if (cryptoConfig._cryptoKey) {
      const text = await decryptResponseBody(response, cryptoConfig._cryptoKey)
      response.data = JSON.parse(text)
    }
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
    const original = error.config as InternalAxiosRequestConfig & { _retry?: boolean; _cryptoKey?: CryptoKey }
    const status = error.response?.status
    const url = original?.url ?? ''

    // §7 加密路径错误体先解密（401/403 security 旁路无 X-Crypto-Iv -> 明文；业务 4xx/5xx 经加密 -> 密文）
    if (original?._cryptoKey && error.response) {
      const text = await decryptResponseBody(error.response, original._cryptoKey)
      error.response.data = JSON.parse(text) as ProblemDetail
    }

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
