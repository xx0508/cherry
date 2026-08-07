import type { Directive, DirectiveBinding } from 'vue'
import { hasPerm } from '@/utils/permission'

/**
 * v-permission（§6.2）：元素级权限守护。
 * - 无权限移除节点（DOM detach、非仅 v-if；避免占位渲染泄露结构）。
 * - 用法：v-permission="'system:user:add'" 或 v-permission="['system:user:add','system:user:edit']"
 */
export const permission: Directive = {
  mounted(el: HTMLElement, binding: DirectiveBinding<string | string[]>) {
    const value = binding.value
    const perms = Array.isArray(value) ? value : [value]
    if (!perms.some((p) => hasPerm(p))) {
      el.parentNode?.removeChild(el)
    }
  }
}
