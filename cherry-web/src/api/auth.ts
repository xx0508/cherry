import request from './request'
import type { CaptchaVo, LoginRequest, LoginResponse, RouterVo, UserInfoVo } from './types'

// /auth/* 端点返回直出对象（不经 Result 包裹，§6.3）。
// 双泛型：第二参 R 指定返回类型（拦截器已解包 response.data -> Promise<R>）。

export function getCaptcha() {
  return request.get<CaptchaVo, CaptchaVo>('/auth/captcha')
}

export function login(data: LoginRequest) {
  return request.post<LoginResponse, LoginResponse>('/auth/login', data)
}

export function logout() {
  return request.post('/auth/logout')
}

export function refresh() {
  return request.post<LoginResponse, LoginResponse>('/auth/refresh')
}

export function getUserInfo() {
  return request.get<UserInfoVo, UserInfoVo>('/auth/userInfo')
}

export function getRouters() {
  return request.get<RouterVo[], RouterVo[]>('/auth/getRouters')
}
