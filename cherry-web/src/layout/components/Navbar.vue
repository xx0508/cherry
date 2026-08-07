<script setup lang="ts">
import { useUserStore } from '@/store/modules/user'
import { useAppStore } from '@/store/modules/app'
import { useRouter } from 'vue-router'
import { ElMessageBox } from 'element-plus'
import { useI18n } from 'vue-i18n'
import { Fold, Expand, ArrowDown } from '@element-plus/icons-vue'

const userStore = useUserStore()
const appStore = useAppStore()
const router = useRouter()
const { t } = useI18n()

async function handleLogout() {
  await ElMessageBox.confirm('确定退出登录？', '提示', { type: 'warning' })
  await userStore.logout()
  router.push('/login')
}
</script>

<template>
  <div class="navbar">
    <div class="hamburger" @click="appStore.toggleSidebar()">
      <el-icon><Fold v-if="!appStore.sidebarCollapsed" /><Expand v-else /></el-icon>
    </div>
    <div class="right-menu">
      <el-dropdown trigger="click" @command="(c: string) => c === 'logout' && handleLogout()">
        <span class="avatar-wrapper">
          {{ userStore.userInfo?.username || 'admin' }}
          <el-icon class="arrow"><ArrowDown /></el-icon>
        </span>
        <template #dropdown>
          <el-dropdown-menu>
            <el-dropdown-item command="logout">{{ t('navbar.logout') }}</el-dropdown-item>
          </el-dropdown-menu>
        </template>
      </el-dropdown>
    </div>
  </div>
</template>

<style scoped lang="scss">
.navbar {
  height: 50px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  background: #fff;
  box-shadow: 0 1px 4px rgba(0, 21, 41, 0.08);

  .hamburger {
    cursor: pointer;
    height: 100%;
    display: flex;
    align-items: center;
    padding: 0 15px;
    font-size: 20px;
    &:hover { background: rgba(0, 0, 0, 0.025); }
  }

  .right-menu {
    padding-right: 16px;
    .avatar-wrapper {
      display: flex;
      align-items: center;
      cursor: pointer;
      gap: 4px;
      .arrow { font-size: 12px; }
    }
  }
}
</style>
