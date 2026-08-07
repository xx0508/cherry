<script setup lang="ts">
import { computed } from 'vue'
import {
  HomeFilled, User, Tools, Menu as MenuIcon, Odometer, Monitor,
  Document, Connection, DataLine, Setting, Bell, Reading, EditPen
} from '@element-plus/icons-vue'

const props = defineProps<{ name?: string }>()

// 菜单图标名 -> EP 图标组件（seed_menu 用到的图标子集，未命中兜底 Odometer）
const ICON_MAP: Record<string, unknown> = {
  dashboard: HomeFilled,
  user: User,
  peoples: User,
  'tree-table': Tools,
  tree: MenuIcon,
  post: Document,
  job: Bell,
  log: Document,
  online: Connection,
  monitor: Monitor,
  server: Setting,
  redis: DataLine,
  system: Setting,
  chart: DataLine,
  setting: Setting,
  dict: Reading,
  edit: EditPen,
  form: Document,
  logininfor: Document
}

const icon = computed(() => (props.name && ICON_MAP[props.name]) || Odometer)
</script>

<template>
  <el-icon v-if="props.name"><component :is="icon" /></el-icon>
</template>
