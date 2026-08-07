import 'vue-router'

// 路由元信息类型扩展（sidebar 标题/图标、隐藏、缓存控制）
declare module 'vue-router' {
  interface RouteMeta {
    title?: string
    icon?: string
    noCache?: boolean
    hidden?: boolean
  }
}
