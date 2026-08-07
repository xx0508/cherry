import request from '@/api/request'
import type { DeptBody, DeptQuery, SysDeptVo, TreeSelectVo } from '@/api/types'

export function listDepts(params?: DeptQuery) {
  return request.get<SysDeptVo[], SysDeptVo[]>('/system/dept/list', { params })
}
export function getDept(deptId: number) {
  return request.get<SysDeptVo, SysDeptVo>(`/system/dept/${deptId}`)
}
export function addDept(data: DeptBody) {
  return request.post<number, number>('/system/dept', data)
}
export function updateDept(data: DeptBody) {
  return request.put<void, void>('/system/dept', data)
}
export function removeDept(deptId: number) {
  return request.delete<void, void>(`/system/dept/${deptId}`)
}
export function deptTreeselect() {
  return request.get<TreeSelectVo[], TreeSelectVo[]>('/system/dept/treeselect')
}
