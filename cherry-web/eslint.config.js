import js from '@eslint/js'
import tseslint from 'typescript-eslint'
import pluginVue from 'eslint-plugin-vue'
import vueParser from 'vue-eslint-parser'
import globals from 'globals'

// §12 前端 lint 门禁：ESLint 9 flat config + eslint-plugin-vue + typescript-eslint。
// 聚焦潜在 bug 与 Vue 反模式（未声明变量/未用变量/模板错误），风格交给编辑器；CI npm run lint 阻断 error。
export default [
  {
    ignores: ['dist/**', 'node_modules/**', 'dev-dist/**', 'eslint.config.js', 'vite.config.ts']
  },
  js.configs.recommended,
  ...tseslint.configs.recommended,
  ...pluginVue.configs['flat/recommended'],
  {
    files: ['**/*.vue'],
    languageOptions: {
      parser: vueParser,
      parserOptions: {
        parser: tseslint.parser,
        sourceType: 'module',
        ecmaVersion: 'latest'
      },
      globals: { ...globals.browser }
    }
  },
  {
    files: ['**/*.{ts,tsx,js,mjs,vue}'],
    languageOptions: {
      globals: { ...globals.browser, ...globals.node }
    }
  },
  {
    rules: {
      // 页面 index.vue 单词组件名常见（系统约定路由页），放行多词组件名限制
      'vue/multi-word-component-names': 'off',
      // 模板风格交给编辑器/Prettier，lint 聚焦潜在 bug（单行多属性/标签换行为 EP 惯用写法，非错误）
      'vue/max-attributes-per-line': 'off',
      'vue/singleline-html-element-content-newline': 'off',
      'vue/multiline-html-element-content-newline': 'off',
      'vue/html-indent': 'off',
      'vue/html-self-closing': 'off',
      // 脚手架与后端契约对接处暂留 any（如 ProblemDetail 动态属性 / EP slot row），不强制 no-explicit-any
      '@typescript-eslint/no-explicit-any': 'off',
      // 未用变量：_ 前缀豁免（框架回调签名常留占位参数）
      '@typescript-eslint/no-unused-vars': ['warn', { argsIgnorePattern: '^_', varsIgnorePattern: '^_', caughtErrorsIgnorePattern: '^_' }]
    }
  }
]
