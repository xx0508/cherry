import request from '@/api/request'
import type {
  DataScopeBody, PageData, RoleBody, RoleMenuAuthBody, RoleQuery, RoleStatusBody, SysRoleDetailVo, SysRoleVo, TreeSelectVo
} from '@/api/types'

export function listRoles(params: RoleQuery) {
  return request.get<PageData<SysRoleVo>, PageData<SysRoleVo>>('/system/role/list', { params })
}
export function getRole(roleId: number) {
  return request.get<SysRoleDetailVo, SysRoleDetailVo>(`/system/role/${roleId}`)
}
export function addRole(data: RoleBody) {
  return request.post<number, number>('/system/role', data)
}
export function updateRole(data: RoleBody) {
  return request.put<void, void>('/system/role', data)
}
export function removeRoles(roleIds: number[]) {
  return request.delete<void, void>(`/system/role/${roleIds.join(',')}`)
}
export function changeRoleStatus(data: RoleStatusBody) {
  return request.put<void, void>('/system/role/changeStatus', data)
}
export function assignDataScope(data: DataScopeBody) {
  return request.put<void, void>('/system/role/dataScope', data)
}
/** 角色-菜单分配（PUT /system/role/authRole，替换 sys_role_menu + 踢受影响用户，§8/§5.4） */
export function assignRoleMenu(data: RoleMenuAuthBody) {
  return request.put<void, void>('/system/role/authRole', data)
}
export function roleMenuTreeselect() {
  return request.get<TreeSelectVo[], TreeSelectVo[]>('/system/menu/treeselect')
}
// 角色已授权 menuIds/deptIds 经 getRole(roleId) 详情取得（SysRoleDetailVo）；
// dataScope 部门树复用 deptTreeselect()（/system/dept/treeselect，无 roleId 变体）。
