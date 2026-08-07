import request from '@/api/request'
import type { ConfigBody, ConfigQuery, PageData, SysConfigVo } from '@/api/types'

export function listConfigs(params: ConfigQuery) {
  return request.get<PageData<SysConfigVo>, PageData<SysConfigVo>>('/system/config/list', { params })
}
export function getConfig(id: number) {
  return request.get<SysConfigVo, SysConfigVo>(`/system/config/${id}`)
}
export function getConfigByKey(configKey: string) {
  return request.get<string, string>(`/system/config/configKey/${configKey}`)
}
export function addConfig(data: ConfigBody) {
  return request.post<number, number>('/system/config', data)
}
export function updateConfig(data: ConfigBody) {
  return request.put<void, void>('/system/config', data)
}
export function removeConfigs(ids: number[]) {
  return request.delete<void, void>(`/system/config/${ids.join(',')}`)
}
export function refreshConfigCache() {
  return request.put<void, void>('/system/config/refreshCache')
}
