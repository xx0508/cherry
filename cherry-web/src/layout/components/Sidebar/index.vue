<script setup lang="ts">
import { useRoute } from 'vue-router'
import { useUserStore } from '@/store/modules/user'
import { useAppStore } from '@/store/modules/app'
import SidebarItem from './SidebarItem.vue'

const route = useRoute()
const userStore = useUserStore()
const appStore = useAppStore()

// 首页（常量路由）+ 后端动态菜单树（RouterVo，§6.3）
const dashboard = {
  name: 'Dashboard',
  path: '/index',
  meta: { title: '首页', icon: 'dashboard', noCache: false },
  children: []
}
</script>

<template>
  <el-menu
    :default-active="route.path"
    :collapse="appStore.sidebarCollapsed"
    :collapse-transition="false"
    router
    background-color="#304156"
    text-color="#bfcbd9"
    active-text-color="#409eff"
  >
    <SidebarItem :item="dashboard" />
    <SidebarItem v-for="r in userStore.routers" :key="r.path" :item="r" />
  </el-menu>
</template>
