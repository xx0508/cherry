import request from '@/api/request'
import type { MenuBody, MenuQuery, SysMenuVo, TreeSelectVo } from '@/api/types'

export function listMenus(params?: MenuQuery) {
  return request.get<SysMenuVo[], SysMenuVo[]>('/system/menu/list', { params })
}
export function getMenu(menuId: number) {
  return request.get<SysMenuVo, SysMenuVo>(`/system/menu/${menuId}`)
}
export function addMenu(data: MenuBody) {
  return request.post<number, number>('/system/menu', data)
}
export function updateMenu(data: MenuBody) {
  return request.put<void, void>('/system/menu', data)
}
export function removeMenu(menuId: number) {
  return request.delete<void, void>(`/system/menu/${menuId}`)
}
export function menuTreeselect() {
  return request.get<TreeSelectVo[], TreeSelectVo[]>('/system/menu/treeselect')
}
