// access token 仅存内存（XSS 防护，§9：不落 localStorage/JS 可读 cookie）。
// 关页/刷新即失 -> 由 refresh httpOnly cookie 经 /auth/refresh 重建（router guard 启动期触发）。
let accessToken: string | null = null

export function getToken(): string | null {
  return accessToken
}

export function setToken(token: string): void {
  accessToken = token
}

export function removeToken(): void {
  accessToken = null
}
