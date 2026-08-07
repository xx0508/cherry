import request from '@/api/request'
import type {
  AuthRoleBody, PageData, ResetPwdBody, StatusBody, SysUserVo, UserAuthRoleVo, UserBody, UserQuery
} from '@/api/types'

export function listUsers(params: UserQuery) {
  return request.get<PageData<SysUserVo>, PageData<SysUserVo>>('/system/user/list', { params })
}
export function getUser(userId: number) {
  return request.get<SysUserVo, SysUserVo>(`/system/user/${userId}`)
}
/** 用户-角色分配对话框初始化（当前 roleIds + 可选角色全集，§8） */
export function getUserAuthRole(userId: number) {
  return request.get<UserAuthRoleVo, UserAuthRoleVo>(`/system/user/authRole/${userId}`)
}
export function addUser(data: UserBody) {
  return request.post<number, number>('/system/user', data)
}
export function updateUser(data: UserBody) {
  return request.put<void, void>('/system/user', data)
}
export function removeUsers(userIds: number[]) {
  return request.delete<void, void>(`/system/user/${userIds.join(',')}`)
}
export function resetUserPwd(data: ResetPwdBody) {
  return request.put<void, void>('/system/user/resetPwd', data)
}
export function changeUserStatus(data: StatusBody) {
  return request.put<void, void>('/system/user/changeStatus', data)
}
export function authUserRole(data: AuthRoleBody) {
  return request.put<void, void>('/system/user/authRole', data)
}
export function refreshUserPerms(userId: number) {
  return request.put<void, void>(`/system/user/refreshPerms/${userId}`)
}
