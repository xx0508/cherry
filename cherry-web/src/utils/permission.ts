import { useUserStore } from '@/store/modules/user'

/**
 * 权限判定（§6.2）。
 * - 超管短接：roles 含 'admin' 直接放行（超管全权）。
 * - 权限码：精确匹配 userStore.perms（后端 UserInfoVo.perms，形如 system:user:list）。
 */
export function hasPerm(perm: string): boolean {
  const store = useUserStore()
  if (store.roles.includes('admin')) return true
  return store.perms.includes(perm)
}

export function hasPerms(perms: string[]): boolean {
  return perms.some((p) => hasPerm(p))
}
