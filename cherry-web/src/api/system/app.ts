import request from '@/api/request'
import type { AppAuthBody, AppBody, AppCreatedVo, AppQuery, PageData, SysApiVo, SysAppVo } from '@/api/types'

export function listApps(params: AppQuery) {
  return request.get<PageData<SysAppVo>, PageData<SysAppVo>>('/system/app/list', { params })
}
export function getApp(id: number) {
  return request.get<SysAppVo, SysAppVo>(`/system/app/${id}`)
}
/** 新增：后端生成 app_key + app_secret 明文（仅此回显一次，§6.4） */
export function addApp(data: AppBody) {
  return request.post<AppCreatedVo, AppCreatedVo>('/system/app', data)
}
export function updateApp(data: AppBody) {
  return request.put<void, void>('/system/app', data)
}
export function removeApps(ids: number[]) {
  return request.delete<void, void>(`/system/app/${ids.join(',')}`)
}
/** 重置 app_secret（明文仅此回显一次，§6.4） */
export function resetAppSecret(id: number) {
  return request.put<AppCreatedVo, AppCreatedVo>(`/system/app/resetSecret/${id}`)
}
/** 开放接口目录（授权矩阵勾选用） */
export function apiCatalog() {
  return request.get<SysApiVo[], SysApiVo[]>('/system/app/apiCatalog')
}
/** 取应用已授权 api_id 集 */
export function getAppAuth(appId: number) {
  return request.get<number[], number[]>(`/system/app/auth/${appId}`)
}
/** 全量替换应用授权矩阵 */
export function assignAppAuth(data: AppAuthBody) {
  return request.put<void, void>('/system/app/auth', data)
}
