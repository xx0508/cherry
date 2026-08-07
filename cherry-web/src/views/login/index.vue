<script setup lang="ts">
import { ref, reactive } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import type { FormInstance, FormRules } from 'element-plus'
import { login as apiLogin, getCaptcha } from '@/api/auth'
import { useUserStore } from '@/store/modules/user'
import { useI18n } from 'vue-i18n'
import type { ApiError } from '@/api/request'

const router = useRouter()
const route = useRoute()
const userStore = useUserStore()
const { t } = useI18n()

const formRef = ref<FormInstance>()
const loading = ref(false)
// 验证码懒加载：仅当后端 X-Captcha-Required 升级时展示（§6.3 失败升级）
const captchaRequired = ref(false)
const captchaImg = ref('')
const captchaId = ref('')

const form = reactive({
  tenantCode: 'default',
  username: '',
  password: '',
  captcha: ''
})

const rules: FormRules = {
  tenantCode: [{ required: true, message: '请输入租户编码', trigger: 'blur' }],
  username: [{ required: true, message: '请输入用户名', trigger: 'blur' }],
  password: [{ required: true, message: '请输入密码', trigger: 'blur' }]
}

async function fetchCaptcha() {
  const cap = await getCaptcha()
  captchaImg.value = cap.image
  captchaId.value = cap.captchaId
}

async function handleLogin() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return
  if (captchaRequired.value && !form.captcha) {
    ElMessage.warning('请输入验证码')
    return
  }
  loading.value = true
  try {
    const res = await apiLogin({
      tenantCode: form.tenantCode,
      username: form.username,
      password: form.password,
      // 仅 captcha 升级后带上（后端 LoginRequest.captchaId/captcha，§6.3）
      captchaId: captchaRequired.value ? captchaId.value : undefined,
      captcha: captchaRequired.value ? form.captcha : undefined
    })
    userStore.setAccessToken(res.accessToken)
    // 守卫在导航时载入 userInfo + 动态路由（routesLoaded=false 触发）
    const redirect = (route.query.redirect as string) || '/'
    await router.push(redirect)
  } catch (e) {
    const err = e as ApiError
    if (err.captchaRequired) {
      captchaRequired.value = true
      await fetchCaptcha()
      ElMessage.warning('请完成验证码后重试')
    } else {
      ElMessage.error(err.detail || t('login.failed'))
    }
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <div class="login-container">
    <el-form ref="formRef" :model="form" :rules="rules" class="login-form" @submit.prevent="handleLogin">
      <h3 class="title">{{ t('login.title') }}</h3>
      <el-form-item prop="tenantCode">
        <el-input v-model="form.tenantCode" :placeholder="t('login.tenantCode')" />
      </el-form-item>
      <el-form-item prop="username">
        <el-input v-model="form.username" :placeholder="t('login.username')" @keyup.enter="handleLogin" />
      </el-form-item>
      <el-form-item prop="password">
        <el-input v-model="form.password" type="password" show-password :placeholder="t('login.password')" @keyup.enter="handleLogin" />
      </el-form-item>
      <el-form-item v-if="captchaRequired" prop="captcha">
        <div class="captcha-row">
          <el-input v-model="form.captcha" :placeholder="t('login.captchaPlaceholder')" @keyup.enter="handleLogin" />
          <img v-if="captchaImg" :src="captchaImg" class="captcha-img" alt="captcha" @click="fetchCaptcha" />
        </div>
      </el-form-item>
      <el-button type="primary" :loading="loading" class="login-btn" @click="handleLogin">
        {{ loading ? t('login.loading') : t('login.submit') }}
      </el-button>
    </el-form>
  </div>
</template>

<style scoped lang="scss">
.login-container {
  height: 100vh;
  display: flex;
  align-items: center;
  justify-content: center;
  background: linear-gradient(135deg, #2b5876, #4e4376);
}
.login-form {
  width: 360px;
  padding: 30px;
  background: #fff;
  border-radius: 8px;
  box-shadow: 0 6px 20px rgba(0, 0, 0, 0.15);
  .title {
    text-align: center;
    margin-bottom: 24px;
    color: #303133;
  }
  .login-btn {
    width: 100%;
  }
  .captcha-row {
    display: flex;
    gap: 8px;
    width: 100%;
    .captcha-img {
      height: 32px;
      width: 120px;
      cursor: pointer;
      border: 1px solid #dcdfe6;
      border-radius: 4px;
    }
  }
}
</style>
