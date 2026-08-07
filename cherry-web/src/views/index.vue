<script setup lang="ts">
import { useUserStore } from '@/store/modules/user'

const userStore = useUserStore()
</script>

<template>
  <div class="dashboard">
    <el-card>
      <h2>欢迎，{{ userStore.userInfo?.username || 'admin' }}</h2>
      <p>Cherry 企业脚手架 — 首页占位（P7 接入 echarts 监控看板）。</p>
    </el-card>
  </div>
</template>

<style scoped lang="scss">
.dashboard {
  h2 { margin-top: 0; }
}
</style>
