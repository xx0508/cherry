import type { RouteRecordRaw } from 'vue-router'
import Layout from '@/layout/index.vue'
import type { RouterVo } from '@/api/types'

// 视图懒加载映射：RouterVo.component（如 'system/user/index'）-> src/views/<component>.vue
const modules = import.meta.glob('../views/**/*.vue')

function loadView(component: string) {
  const key = `../views/${component}.vue`
  const mod = modules[key]
  if (mod) return mod
  // 组件未实现（P7 各系统/监控页落地前）-> 兜底占位，避免动态路由解析失败
  return modules['../views/error/placeholder.vue']
}

/**
 * 后端 RouterVo 树 -> vue-router RouteRecordRaw（§6.3/§9）。
 * - 顶层 M（component=null）-> Layout 容器，其下 C 菜单按 component 懒加载视图。
 * - F 按钮后端不进 getRouters 树、前端不路由。
 */
export function generateRoutes(routers: RouterVo[]): RouteRecordRaw[] {
  const routes: RouteRecordRaw[] = []
  for (const r of routers) {
    routes.push({
      path: r.path,
      name: r.name,
      meta: {
        title: r.meta?.title,
        icon: r.meta?.icon,
        noCache: r.meta?.noCache ?? false
      },
      component: r.component ? loadView(r.component) : Layout,
      children: r.children?.length ? generateRoutes(r.children) : undefined
    })
  }
  return routes
}
