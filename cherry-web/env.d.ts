/// <reference types="vite/client" />

declare module '*.vue' {
  import type { DefineComponent } from 'vue'
  // eslint-disable-next-line @typescript-eslint/no-explicit-any
  const component: DefineComponent<Record<string, never>, Record<string, never>, any>
  export default component
}

interface ImportMetaEnv {
  readonly VITE_BACKEND?: string
  readonly VITE_BASE?: string
  /** §7 业务报文加密开关（true 启用；缺省关闭，零开销透传） */
  readonly VITE_CRYPTO_ENABLED?: string
  /** §7 RSA 公钥（base64 X.509 SubjectPublicKeyInfo；与后端 cherry.crypto.rsa-public-key 同密钥对） */
  readonly VITE_CRYPTO_RSA_PUBLIC_KEY?: string
  /** §7 加密路径（逗号分隔 Ant 模式；缺省 /auth/login,/system/**） */
  readonly VITE_CRYPTO_PATHS?: string
}

interface ImportMeta {
  readonly env: ImportMetaEnv
}
