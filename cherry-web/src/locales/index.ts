import { createI18n } from 'vue-i18n'
import zh from './zh'
import en from './en'

/**
 * i18n（§10.5）。静态 UI 文案前端翻译；后端 ProblemDetail.detail 已按 Accept-Language
 * 本地化、前端直接渲染 detail。locale 持久于 localStorage（仅语言偏好、非敏感态）。
 */
const i18n = createI18n({
  legacy: false,
  locale: localStorage.getItem('locale') || 'zh',
  fallbackLocale: 'en',
  messages: { zh, en }
})

export default i18n
