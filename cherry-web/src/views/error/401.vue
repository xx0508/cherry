<script setup lang="ts">
import { useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'

const router = useRouter()
const { t } = useI18n()
</script>

<template>
  <div class="error-page">
    <h1>401</h1>
    <p>{{ t('error.unauthorized') }}</p>
    <el-button type="primary" @click="router.push('/')">{{ t('error.backHome') }}</el-button>
  </div>
</template>

<style scoped lang="scss">
.error-page {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  height: 80vh;
  gap: 16px;
  h1 { font-size: 80px; margin: 0; color: #f56c6c; }
}
</style>
