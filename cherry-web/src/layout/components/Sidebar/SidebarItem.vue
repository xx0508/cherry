<script setup lang="ts">
import { computed } from 'vue'
import type { RouterVo } from '@/api/types'
import Icon from './Icon.vue'
// 递归菜单项：自身引用（Vue SFC 递归组件标准写法）
import SidebarItem from './SidebarItem.vue'

const props = defineProps<{ item: RouterVo; basePath?: string }>()

const fullPath = computed(() => {
  // 后端 path 多为绝对（'/system'），直接用；相对则拼 basePath
  if (props.item.path.startsWith('/')) return props.item.path
  const base = (props.basePath ?? '').replace(/\/$/, '')
  return `${base}/${props.item.path}`
})

const visibleChildren = computed(() => props.item.children ?? [])
</script>

<template>
  <el-sub-menu v-if="visibleChildren.length" :index="item.path">
    <template #title>
      <Icon :name="item.meta?.icon" />
      <span>{{ item.meta?.title }}</span>
    </template>
    <SidebarItem
      v-for="child in visibleChildren"
      :key="child.path"
      :item="child"
      :base-path="fullPath"
    />
  </el-sub-menu>
  <el-menu-item v-else :index="fullPath">
    <Icon :name="item.meta?.icon" />
    <template #title>{{ item.meta?.title }}</template>
  </el-menu-item>
</template>
