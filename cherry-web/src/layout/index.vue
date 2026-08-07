<script setup lang="ts">
import { useAppStore } from '@/store/modules/app'
import Sidebar from './components/Sidebar/index.vue'
import Navbar from './components/Navbar.vue'
import AppMain from './components/AppMain.vue'

const appStore = useAppStore()
</script>

<template>
  <div class="app-wrapper" :class="{ collapsed: appStore.sidebarCollapsed }">
    <aside class="sidebar-container">
      <Sidebar />
    </aside>
    <div class="main-container">
      <Navbar />
      <AppMain />
    </div>
  </div>
</template>

<style scoped lang="scss">
.app-wrapper {
  display: flex;
  height: 100vh;
}
.sidebar-container {
  width: 210px;
  height: 100%;
  background: #304156;
  transition: width 0.28s;
  overflow: hidden;
}
.collapsed .sidebar-container {
  width: 64px;
}
.main-container {
  flex: 1;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}
</style>
