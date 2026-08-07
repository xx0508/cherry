import { fileURLToPath, URL } from 'node:url'
import { defineConfig, loadEnv } from 'vite'
import vue from '@vitejs/plugin-vue'
import Components from 'unplugin-vue-components/vite'
import { ElementPlusResolver } from 'unplugin-vue-components/resolvers'

// https://vite.dev/config/
// dev proxy：/auth /system /monitor /openapi -> 后端 8080（同源、refresh cookie path=/auth 透传，§9/§6.3）。
// VITE_BACKEND 可覆盖（指向其它后端实例）；VITE_BASE 决定 base 路径（默认 /）。
export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), '')
  const backend = env.VITE_BACKEND || 'http://localhost:8080'
  return {
    base: env.VITE_BASE || '/',
    plugins: [
      vue(),
      // Element Plus 组件按需自动导入（运行期 tree-shake）。
      // 样式：main.ts 全量引入 element-plus/dist/index.css（避 per-component 样式遗漏）。
      // 类型：tsconfig types:["element-plus/global"] 声明全局 EP 组件（vue-tsc 识别、无需 components.d.ts）。
      Components({
        resolvers: [ElementPlusResolver({ importStyle: false })],
        dts: false,
        dirs: ['src/components']
      })
    ],
    resolve: {
      alias: {
        '@': fileURLToPath(new URL('./src', import.meta.url))
      }
    },
    server: {
      port: 5173,
      host: true,
      // 后端 API 经 vite 代理（避开发期 CORS；refresh cookie path=/auth 跨代理透传、同站 SameSite=Strict 不拦）
      proxy: {
        '/auth': { target: backend, changeOrigin: true },
        '/system': { target: backend, changeOrigin: true },
        '/monitor': { target: backend, changeOrigin: true },
        '/openapi': { target: backend, changeOrigin: true }
      }
    },
    build: {
      outDir: 'dist',
      sourcemap: false,
      target: 'es2020',
      chunkSizeWarningLimit: 1500
    }
  }
})
