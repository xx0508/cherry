<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { addMenu, listMenus, menuTreeselect, removeMenu, updateMenu } from '@/api/system/menu'
import { buildTree } from '@/utils/tree'
import { useDict } from '@/utils/dict'
import type { MenuBody, MenuQuery, SysMenuVo, TreeSelectVo } from '@/api/types'

const { label } = useDict('sys_normal_disable')

const loading = ref(false)
const rows = ref<SysMenuVo[]>([])
const treeData = computed(() => buildTree(rows.value))
const query = reactive<MenuQuery>({ menuName: '', status: undefined })

async function load() {
  loading.value = true
  try {
    rows.value = await listMenus({ menuName: query.menuName || undefined, status: query.status })
  } finally { loading.value = false }
}
function search() { load() }
function reset() { query.menuName = ''; query.status = undefined; load() }

const dialog = reactive({ visible: false, title: '' })
const formRef = ref<FormInstance>()
const submitting = ref(false)
const form = reactive<MenuBody>({ parentId: 0, menuName: '', orderNum: 0, path: '', component: '', menuType: 'M', visible: 0, status: 0, perms: '', icon: '', isCache: 0 })
const rules: FormRules = {
  menuName: [{ required: true, message: '请输入菜单名称', trigger: 'blur' }],
  orderNum: [{ required: true, message: '请输入显示排序', trigger: 'blur' }]
}
const menuOptions = ref<TreeSelectVo[]>([])

function openAdd(row?: SysMenuVo) {
  Object.assign(form, { id: undefined, parentId: row?.id ?? 0, menuName: '', orderNum: 0, path: '', component: '', menuType: 'M', visible: 0, status: 0, perms: '', icon: '', isCache: 0 })
  dialog.title = '新增菜单'; dialog.visible = true
}
function openEdit(row: SysMenuVo) {
  Object.assign(form, { id: row.id, parentId: row.parentId, menuName: row.menuName, orderNum: row.orderNum, path: row.path ?? '', component: row.component ?? '', menuType: row.menuType, visible: row.visible, status: row.status, perms: row.perms ?? '', icon: row.icon ?? '', isCache: row.isCache })
  dialog.title = '修改菜单'; dialog.visible = true
}
async function submit() {
  if (!await formRef.value?.validate?.()) return
  submitting.value = true
  try {
    if (form.id) await updateMenu(form)
    else await addMenu(form)
    ElMessage.success(form.id ? '修改成功' : '新增成功')
    dialog.visible = false; load()
  } finally { submitting.value = false }
}
async function handleDelete(row: SysMenuVo) {
  await ElMessageBox.confirm(`确认删除菜单「${row.menuName}」？存在子菜单将一并删除。`, '提示', { type: 'warning' })
  await removeMenu(row.id)
  ElMessage.success('删除成功'); load()
}
onMounted(async () => {
  await load()
  menuOptions.value = await menuTreeselect()
})
</script>

<template>
  <div class="page">
    <el-form :inline="true" @submit.prevent="search">
      <el-form-item label="菜单名称"><el-input v-model="query.menuName" clearable /></el-form-item>
      <el-form-item label="状态">
        <el-select v-model="query.status" placeholder="全部" clearable style="width: 120px">
          <el-option label="正常" :value="0" /><el-option label="停用" :value="1" />
        </el-select>
      </el-form-item>
      <el-form-item>
        <el-button type="primary" @click="search">搜索</el-button>
        <el-button @click="reset">重置</el-button>
      </el-form-item>
    </el-form>

    <el-row :gutter="10" class="toolbar">
      <el-button v-permission="'system:menu:add'" type="primary" @click="openAdd()">新增</el-button>
    </el-row>

    <el-table v-loading="loading" :data="treeData" row-key="id" :tree-props="{ children: 'children' }" default-expand-all>
      <el-table-column prop="menuName" label="菜单名称" min-width="180" />
      <el-table-column prop="icon" label="图标" width="80" />
      <el-table-column prop="orderNum" label="排序" width="70" />
      <el-table-column label="类型" width="80">
        <template #default="{ row }">
          <el-tag :type="row.menuType === 'M' ? 'info' : row.menuType === 'C' ? 'success' : 'warning'">
            {{ row.menuType === 'M' ? '目录' : row.menuType === 'C' ? '菜单' : '按钮' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="perms" label="权限标识" min-width="180" show-overflow-tooltip />
      <el-table-column prop="path" label="路径" min-width="140" show-overflow-tooltip />
      <el-table-column prop="component" label="组件" min-width="160" show-overflow-tooltip />
      <el-table-column label="状态" width="80">
        <template #default="{ row }"><el-tag :type="row.status === 0 ? 'success' : 'danger'">{{ label('sys_normal_disable', row.status) }}</el-tag></template>
      </el-table-column>
      <el-table-column label="操作" width="220" fixed="right">
        <template #default="{ row }">
          <el-button v-permission="'system:menu:add'" link type="primary" @click="openAdd(row as SysMenuVo)">新增</el-button>
          <el-button v-permission="'system:menu:edit'" link type="primary" @click="openEdit(row as SysMenuVo)">修改</el-button>
          <el-button v-permission="'system:menu:remove'" link type="danger" @click="handleDelete(row as SysMenuVo)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-dialog v-model="dialog.visible" :title="dialog.title" width="640px" @closed="formRef?.resetFields()">
      <el-form ref="formRef" :model="form" :rules="rules" label-width="100px">
        <el-form-item label="上级菜单" prop="parentId">
          <el-tree-select v-model="form.parentId" :data="menuOptions" node-key="id" :props="{ label: 'label', children: 'children' }" check-strictly :render-after-expand="false" style="width: 100%">
            <template #default="{ data }">{{ data.label || '主类目' }}</template>
          </el-tree-select>
        </el-form-item>
        <el-form-item label="菜单类型" prop="menuType">
          <el-radio-group v-model="form.menuType"><el-radio value="M">目录</el-radio><el-radio value="C">菜单</el-radio><el-radio value="F">按钮</el-radio></el-radio-group>
        </el-form-item>
        <el-form-item label="菜单名称" prop="menuName"><el-input v-model="form.menuName" /></el-form-item>
        <el-form-item label="显示排序" prop="orderNum"><el-input-number v-model="form.orderNum" :min="0" /></el-form-item>
        <el-form-item v-if="form.menuType !== 'F'" label="路由地址" prop="path"><el-input v-model="form.path" placeholder="如 user 或 /system" /></el-form-item>
        <el-form-item v-if="form.menuType === 'C'" label="组件路径" prop="component"><el-input v-model="form.component" placeholder="如 system/user/index" /></el-form-item>
        <el-form-item v-if="form.menuType !== 'M'" label="权限标识" prop="perms"><el-input v-model="form.perms" placeholder="如 system:user:list" /></el-form-item>
        <el-form-item v-if="form.menuType !== 'F'" label="图标" prop="icon"><el-input v-model="form.icon" placeholder="EP 图标名" /></el-form-item>
        <el-form-item v-if="form.menuType !== 'F'" label="是否缓存" prop="isCache">
          <el-radio-group v-model="form.isCache"><el-radio :value="0">缓存</el-radio><el-radio :value="1">不缓存</el-radio></el-radio-group>
        </el-form-item>
        <el-form-item label="显示状态" prop="visible">
          <el-radio-group v-model="form.visible"><el-radio :value="0">显示</el-radio><el-radio :value="1">隐藏</el-radio></el-radio-group>
        </el-form-item>
        <el-form-item label="状态" prop="status">
          <el-radio-group v-model="form.status"><el-radio :value="0">正常</el-radio><el-radio :value="1">停用</el-radio></el-radio-group>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submit">确定</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.page { padding: 16px; }
.toolbar { margin-bottom: 12px; }
</style>
