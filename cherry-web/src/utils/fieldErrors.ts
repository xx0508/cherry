import { reactive } from 'vue'
import i18n from '@/locales'
import type { FieldErrorInfo } from '@/api/types'

/**
 * 字段级校验错误回显（§8/§10.5）。
 *
 * 后端 400 VALIDATION_FAILED 返回 ProblemDetail.errors = FieldErrorInfo[]，
 * 每项携 field + code（Spring FieldError.getCode()，如 NotBlank.userDto.userName，
 * 含字段名前缀）。前端按 field 回显到 el-form-item :error，文案按 code 查 i18n validation 字典。
 *
 * 用法：
 *   const { fieldErrors, setFieldErrors, clearFieldErrors } = useFieldErrors()
 *   <el-form-item prop="userName" :error="fieldErrors.userName">
 *   try { await save(...) } catch (e) { setFieldErrors(toApiError(e).errors) }
 *
 * code 解析：先查全码（validation.NotBlank.userDto.userName，te 判存在），
 * 再退前缀（validation.NotBlank）；均无则空串（el-form-item :error="" 即无错误，不覆盖表单自身校验）。
 */
export function useFieldErrors() {
  const fieldErrors = reactive<Record<string, string>>({})

  function resolveMessage(code?: string): string {
    if (!code) return ''
    const { t, te } = i18n.global
    const fullKey = `validation.${code}`
    if (te(fullKey)) return t(fullKey)
    const prefix = code.split('.')[0]
    const prefixKey = `validation.${prefix}`
    if (te(prefixKey)) return t(prefixKey)
    return ''
  }

  function setFieldErrors(errors?: FieldErrorInfo[]) {
    clearFieldErrors()
    if (!errors?.length) return
    for (const e of errors) {
      const msg = resolveMessage(e.code)
      if (e.field && msg) fieldErrors[e.field] = msg
    }
  }

  function clearFieldErrors() {
    for (const key of Object.keys(fieldErrors)) delete fieldErrors[key]
  }

  return { fieldErrors, setFieldErrors, clearFieldErrors }
}
