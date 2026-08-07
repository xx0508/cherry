import request from '@/api/request'
import type { PageData, SysTenantVo, TenantBody, TenantQuery } from '@/api/types'

export function listTenants(params: TenantQuery) {
  return request.get<PageData<SysTenantVo>, PageData<SysTenantVo>>('/system/tenant/list', { params })
}
export function getTenant(id: number) {
  return request.get<SysTenantVo, SysTenantVo>(`/system/tenant/${id}`)
}
export function addTenant(data: TenantBody) {
  return request.post<number, number>('/system/tenant', data)
}
export function updateTenant(data: TenantBody) {
  return request.put<void, void>('/system/tenant', data)
}
export function removeTenants(ids: number[]) {
  return request.delete<void, void>(`/system/tenant/${ids.join(',')}`)
}
