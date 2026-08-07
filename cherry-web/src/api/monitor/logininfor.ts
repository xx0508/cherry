import request from '@/api/request'
import type { LogininforQuery, PageData, SysLogininforVo } from '@/api/types'

export function listLogininfors(params: LogininforQuery) {
  return request.get<PageData<SysLogininforVo>, PageData<SysLogininforVo>>('/monitor/logininfor/list', { params })
}
export function removeLogininfors(infoIds: number[]) {
  return request.delete<void, void>(`/monitor/logininfor/${infoIds.join(',')}`)
}
export function cleanLogininfors() {
  return request.delete<void, void>('/monitor/logininfor/clean')
}
export function unlockLogininfor(userName: string) {
  return request.delete<void, void>(`/monitor/logininfor/unlock`, { params: { userName } })
}
