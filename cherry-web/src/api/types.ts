// 后端 VO 对齐（AuthController / RouterVo / UserInfoVo / CaptchaVo / Result / ProblemDetail，§6.3/§8）
// 注意：/auth/* 端点返回直出对象（不经 Result 包裹）；/system/* 返回 Result<T>（P7 起消费）。

/** 统一成功响应体 Result<T>（恒 code=200；错误走 ProblemDetail） */
export interface Result<T> {
  code: number
  msg: string
  data: T
}

/** RFC 9457 ProblemDetail（后端 GlobalExceptionHandler；含业务 code 属性，§8） */
export interface ProblemDetail {
  type?: string
  title?: string
  status: number
  detail?: string
  instance?: string
  /** 后端 setProperty("code", ...)：业务/ResultCode 码 */
  code?: number
}

/** GET /auth/captcha -> CaptchaVo { captchaId, image(base64 PNG) } */
export interface CaptchaVo {
  captchaId: string
  image: string
}

/** POST /auth/login 请求体（tenantCode 缺省 'default'，后端兜底，§6.3） */
export interface LoginRequest {
  tenantCode: string
  username: string
  password: string
  captchaId?: string
  captcha?: string
}

/** POST /auth/login | /auth/refresh 响应体 LoginResponse */
export interface LoginResponse {
  accessToken: string
  /** ISO-8601 Instant（不透明 token 前端不可解码过期，仅展示用） */
  expiresAt: string
}

/** GET /auth/userInfo -> UserInfoVo */
export interface UserInfoVo {
  userId: number
  username: string
  tenantId: number
  roles: string[]
  perms: string[]
}

/** 路由元信息 MetaVo */
export interface MetaVo {
  title: string
  icon?: string
  noCache: boolean
}

/** GET /auth/getRouters -> RouterVo 树（M 目录 / C 菜单；F 按钮不入树） */
export interface RouterVo {
  name: string
  path: string
  component?: string | null
  children?: RouterVo[]
  meta?: MetaVo
}
