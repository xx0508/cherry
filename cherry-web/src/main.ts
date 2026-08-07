import { createApp } from 'vue'
import { createPinia } from 'pinia'
import App from './App.vue'
import router from './router'
import { setupRouterGuard } from './router/guard'
import { setupDirectives } from './directive'
import i18n from './locales'
import { setAuthHandlers } from './api/request'
import { useUserStore } from './store/modules/user'

// EP 全量样式（resolver importStyle:false，样式仅此一次引入）
import 'element-plus/dist/index.css'
import 'nprogress/nprogress.css'
import '@/styles/index.scss'

const app = createApp(App)
const pinia = createPinia()

app.use(pinia)
app.use(router)
app.use(i18n)
setupDirectives(app)

// 注入 axios 拦截器回调（request <-> store 解环：request 不直接 import store）
setAuthHandlers({
  onTokenRefreshed: (token) => useUserStore().setAccessToken(token),
  onForceLogout: () => {
    useUserStore().reset()
    router.push('/login')
  }
})

setupRouterGuard(router)
app.mount('#app')
