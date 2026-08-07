import request from '@/api/request'
import type { OperLogQuery, PageData, SysOperLogVo } from '@/api/types'

export function listOperLogs(params: OperLogQuery) {
  return request.get<PageData<SysOperLogVo>, PageData<SysOperLogVo>>('/monitor/operlog/list', { params })
}
export function removeOperLogs(operIds: number[]) {
  return request.delete<void, void>(`/monitor/operlog/${operIds.join(',')}`)
}
export function cleanOperLogs() {
  return request.delete<void, void>('/monitor/operlog/clean')
}
