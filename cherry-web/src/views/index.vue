<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import type { EChartsOption } from 'echarts'
import { useUserStore } from '@/store/modules/user'
import { useECharts } from '@/utils/useECharts'
import { listUsers } from '@/api/system/user'
import { listRoles } from '@/api/system/role'
import { listApps } from '@/api/system/app'
import { listLogininfors } from '@/api/monitor/logininfor'
import type { SysLogininforVo } from '@/api/types'

const userStore = useUserStore()

// 统计卡片（best-effort：无权限返 '-' 不阻塞看板）
const stats = reactive({
  userCount: '-' as number | string,
  roleCount: '-' as number | string,
  appCount: '-' as number | string,
  todayLogin: '-' as number | string
})

const trendRef = ref<HTMLDivElement | null>(null)
const ratioRef = ref<HTMLDivElement | null>(null)
const { setOption: setTrend } = useECharts(trendRef)
const { setOption: setRatio } = useECharts(ratioRef)

function renderCharts(records: SysLogininforVo[]) {
  // 近 7 天登录趋势
  const days: string[] = []
  const success: number[] = []
  const fail: number[] = []
  for (let i = 6; i >= 0; i--) {
    const d = new Date(); d.setDate(d.getDate() - i)
    const key = d.toISOString().slice(0, 10)
    days.push(key.slice(5)) // MM-DD
    let s = 0, f = 0
    for (const r of records) {
      if ((r.loginTime ?? '').slice(0, 10) === key) { if (r.status === 0) s++; else f++ }
    }
    success.push(s); fail.push(f)
  }
  setTrend({
    tooltip: { trigger: 'axis' },
    legend: { data: ['成功', '失败'] },
    grid: { left: 40, right: 20, top: 40, bottom: 30 },
    xAxis: { type: 'category', data: days },
    yAxis: { type: 'value', minInterval: 1 },
    series: [
      { name: '成功', type: 'line', smooth: true, data: success, areaStyle: {} },
      { name: '失败', type: 'line', smooth: true, data: fail, areaStyle: {} }
    ]
  } as EChartsOption)

  // 登录成功/失败占比
  const sCount = records.filter(r => r.status === 0).length
  const fCount = records.filter(r => r.status === 1).length
  setRatio({
    tooltip: { trigger: 'item' },
    legend: { bottom: 0 },
    series: [{
      type: 'pie', radius: ['45%', '70%'], center: ['50%', '45%'],
      data: [{ value: sCount, name: '成功' }, { value: fCount, name: '失败' }]
    }]
  } as EChartsOption)
}

async function loadStats() {
  const today = new Date().toISOString().slice(0, 10)
  const [users, roles, apps, logins] = await Promise.allSettled([
    listUsers({ pageNum: 1, pageSize: 1, userName: '', phone: '', status: undefined }),
    listRoles({ pageNum: 1, pageSize: 1, roleName: '', roleKey: '', status: undefined }),
    listApps({ pageNum: 1, pageSize: 1, appName: '', status: undefined }),
    listLogininfors({ pageNum: 1, pageSize: 1000, userName: '', ipaddr: '', status: undefined })
  ])
  if (users.status === 'fulfilled') stats.userCount = users.value.total
  if (roles.status === 'fulfilled') stats.roleCount = roles.value.total
  if (apps.status === 'fulfilled') stats.appCount = apps.value.total
  if (logins.status === 'fulfilled') {
    const records = logins.value.rows
    stats.todayLogin = records.filter(r => (r.loginTime ?? '').slice(0, 10) === today).length
    renderCharts(records)
  }
}

const roleText = computed(() => userStore.roles?.length ? userStore.roles.join(' / ') : '-')

onMounted(() => loadStats())
</script>

<template>
  <div class="dashboard">
    <el-card class="welcome">
      <div class="welcome-inner">
        <h2>欢迎，{{ userStore.userInfo?.username || 'admin' }}</h2>
        <p>Cherry 企业级开发脚手架 · 角色：{{ roleText }}</p>
      </div>
    </el-card>

    <el-row :gutter="16" class="stat-row">
      <el-col :xs="12" :sm="6">
        <el-card shadow="hover"><div class="stat"><div class="stat-value">{{ stats.userCount }}</div><div class="stat-label">用户总数</div></div></el-card>
      </el-col>
      <el-col :xs="12" :sm="6">
        <el-card shadow="hover"><div class="stat"><div class="stat-value">{{ stats.roleCount }}</div><div class="stat-label">角色总数</div></div></el-card>
      </el-col>
      <el-col :xs="12" :sm="6">
        <el-card shadow="hover"><div class="stat"><div class="stat-value">{{ stats.appCount }}</div><div class="stat-label">应用总数</div></div></el-card>
      </el-col>
      <el-col :xs="12" :sm="6">
        <el-card shadow="hover"><div class="stat"><div class="stat-value">{{ stats.todayLogin }}</div><div class="stat-label">今日登录</div></div></el-card>
      </el-col>
    </el-row>

    <el-row :gutter="16" class="chart-row">
      <el-col :xs="24" :lg="16">
        <el-card shadow="never">
          <template #header>近 7 天登录趋势</template>
          <div ref="trendRef" class="chart" />
        </el-card>
      </el-col>
      <el-col :xs="24" :lg="8">
        <el-card shadow="never">
          <template #header>登录成功/失败占比</template>
          <div ref="ratioRef" class="chart" />
        </el-card>
      </el-col>
    </el-row>
  </div>
</template>

<style scoped lang="scss">
.dashboard { padding: 16px; }
.welcome-inner { h2 { margin: 0 0 6px; } p { margin: 0; color: var(--el-text-color-secondary); } }
.stat-row { margin-top: 16px; }
.stat { text-align: center; padding: 8px 0; }
.stat-value { font-size: 28px; font-weight: 600; color: var(--el-color-primary); }
.stat-label { margin-top: 6px; color: var(--el-text-color-secondary); font-size: 13px; }
.chart-row { margin-top: 16px; }
.chart { height: 320px; }
</style>
