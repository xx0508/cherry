<script setup lang="ts">
import { nextTick, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type ElTree, type FormInstance, type FormRules } from 'element-plus'
import { addRole, assignDataScope, assignRoleMenu, changeRoleStatus, getRole, listRoles, removeRoles, updateRole } from '@/api/system/role'
import { deptTreeselect } from '@/api/system/dept'
import { menuTreeselect } from '@/api/system/menu'
import type { RoleBody, RoleQuery, SysRoleVo, TreeSelectVo } from '@/api/types'
import { useTable } from '@/utils/useTable'
import { useDict } from '@/utils/dict'
import { hasPerm } from '@/utils/permission'

const { label } = useDict('sys_normal_disable')

const { loading, rows, total, query, load, search, reset, onPageChange } = useTable<RoleQuery, SysRoleVo>(
  (params: RoleQuery) => listRoles(params),
  { pageNum: 1, pageSize: 10, roleName: '', roleKey: '', status: undefined } as RoleQuery
)

const DATA_SCOPE_OPTIONS = [
  { value: 1, label: '全部数据' },
  { value: 2, label: '自定义' },
  { value: 3, label: '本部门' },
  { value: 4, label: '本部门及以下' },
  { value: 5, label: '仅本人' }
]
function dataScopeLabel(v: number) { return DATA_SCOPE_OPTIONS.find(o => o.value === v)?.label ?? '-' }

// ---------------- 角色 CRUD ----------------
const dialog = reactive({ visible: false, title: '' })
const formRef = ref<FormInstance>()
const submitting = ref(false)
const form = reactive<RoleBody>({ roleName: '', roleKey: '', roleSort: 0 })
const rules: FormRules = {
  roleName: [{ required: true, message: '请输入角色名称', trigger: 'blur' }],
  roleKey: [{ required: true, message: '请输入权限字符', trigger: 'blur' }],
  roleSort: [{ required: true, message: '请输入显示排序', trigger: 'blur' }]
}

function openAdd() {
  Object.assign(form, { id: undefined, roleName: '', roleKey: '', roleSort: 0 })
  dialog.title = '新增角色'; dialog.visible = true
}
function openEdit(row: SysRoleVo) {
  Object.assign(form, { id: row.id, roleName: row.roleName, roleKey: row.roleKey, roleSort: row.roleSort })
  dialog.title = '修改角色'; dialog.visible = true
}
async function submit() {
  if (!await formRef.value?.validate?.()) return
  submitting.value = true
  try {
    if (form.id) await updateRole(form)
    else await addRole(form)
    ElMessage.success(form.id ? '修改成功' : '新增成功')
    dialog.visible = false; load()
  } finally { submitting.value = false }
}
async function handleDelete(row: SysRoleVo) {
  await ElMessageBox.confirm(`确认删除角色「${row.roleName}」？`, '提示', { type: 'warning' })
  await removeRoles([row.id])
  ElMessage.success('删除成功'); load()
}
async function handleStatusChange(row: SysRoleVo) {
  try { await changeRoleStatus({ roleId: row.id, status: row.status }) }
  catch { row.status = row.status === 0 ? 1 : 0; return }
  ElMessage.success('状态更新成功')
}

// ---------------- 菜单权限分配 ----------------
const menuDialog = reactive({ visible: false, roleId: 0, roleName: '' })
const menuTreeRef = ref<InstanceType<typeof ElTree>>()
const menuTreeData = ref<TreeSelectVo[]>([])
const menuSubmitting = ref(false)
async function openMenuAuth(row: SysRoleVo) {
  menuDialog.roleId = row.id; menuDialog.roleName = row.roleName; menuDialog.visible = true
  if (!menuTreeData.value.length) menuTreeData.value = await menuTreeselect()
  const detail = await getRole(row.id)
  await nextTick()
  menuTreeRef.value?.setCheckedKeys(detail.menuIds, false)
}
async function submitMenuAuth() {
  const checked = menuTreeRef.value?.getCheckedKeys() as number[]
  const half = menuTreeRef.value?.getHalfCheckedKeys() as number[]
  menuSubmitting.value = true
  try {
    await assignRoleMenu({ roleId: menuDialog.roleId, menuIds: [...checked, ...half] })
    ElMessage.success('菜单权限分配成功'); menuDialog.visible = false
  } finally { menuSubmitting.value = false }
}

// ---------------- 数据权限 ----------------
const scopeDialog = reactive({ visible: false, roleId: 0, roleName: '' })
const scopeForm = reactive({ dataScope: 1, deptIds: [] as number[] })
const deptTreeData = ref<TreeSelectVo[]>([])
const scopeTreeRef = ref<InstanceType<typeof ElTree>>()
const scopeSubmitting = ref(false)
async function openDataScope(row: SysRoleVo) {
  scopeDialog.roleId = row.id; scopeDialog.roleName = row.roleName; scopeDialog.visible = true
  if (!deptTreeData.value.length) deptTreeData.value = await deptTreeselect()
  const detail = await getRole(row.id)
  scopeForm.dataScope = row.dataScope ?? 1
  await nextTick()
  scopeTreeRef.value?.setCheckedKeys(detail.deptIds, false)
}
async function submitDataScope() {
  const deptIds = scopeForm.dataScope === 2 ? (scopeTreeRef.value?.getCheckedKeys() as number[]) : []
  scopeSubmitting.value = true
  try {
    await assignDataScope({ roleId: scopeDialog.roleId, dataScope: scopeForm.dataScope, deptIds: deptIds ?? [] })
    ElMessage.success('数据权限配置成功'); scopeDialog.visible = false; load()
  } finally { scopeSubmitting.value = false }
}

onMounted(() => load())
</script>

<template>
  <div class="page">
    <el-form :inline="true" @submit.prevent="search">
      <el-form-item label="角色名称"><el-input v-model="query.roleName" clearable /></el-form-item>
      <el-form-item label="权限字符"><el-input v-model="query.roleKey" clearable /></el-form-item>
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
      <el-button v-permission="'system:role:add'" type="primary" @click="openAdd">新增</el-button>
    </el-row>

    <el-table v-loading="loading" :data="rows">
      <el-table-column prop="roleName" label="角色名称" min-width="140" />
      <el-table-column prop="roleKey" label="权限字符" min-width="140" />
      <el-table-column prop="roleSort" label="排序" width="80" />
      <el-table-column label="状态" width="100">
        <template #default="{ row }">
          <el-switch :model-value="row.status === 0" :disabled="!hasPerm('system:role:changeStatus')"
            @change="() => { row.status = row.status === 0 ? 1 : 0; handleStatusChange(row as SysRoleVo) }" />
        </template>
      </el-table-column>
      <el-table-column label="数据范围" width="140">
        <template #default="{ row }">{{ dataScopeLabel(row.dataScope) }}</template>
      </el-table-column>
      <el-table-column prop="createTime" label="创建时间" min-width="180" />
      <el-table-column label="操作" width="280" fixed="right">
        <template #default="{ row }">
          <el-button v-permission="'system:role:edit'" link type="primary" @click="openEdit(row as SysRoleVo)">修改</el-button>
          <el-button v-permission="'system:role:edit'" link type="primary" @click="openDataScope(row as SysRoleVo)">数据权限</el-button>
          <el-button v-permission="'system:role:edit'" link type="primary" @click="openMenuAuth(row as SysRoleVo)">菜单权限</el-button>
          <el-button v-permission="'system:role:remove'" link type="danger" @click="handleDelete(row as SysRoleVo)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-pagination class="pager" background layout="total, sizes, prev, pager, next, jumper"
      :total="total" :current-page="query.pageNum" :page-size="query.pageSize"
      @size-change="(s: number) => onPageChange(1, s)" @current-change="(p: number) => onPageChange(p, query.pageSize)" />

    <!-- 角色 CRUD -->
    <el-dialog v-model="dialog.visible" :title="dialog.title" width="520px" @closed="formRef?.resetFields()">
      <el-form ref="formRef" :model="form" :rules="rules" label-width="100px">
        <el-form-item label="角色名称" prop="roleName"><el-input v-model="form.roleName" /></el-form-item>
        <el-form-item label="权限字符" prop="roleKey"><el-input v-model="form.roleKey" placeholder="如 system:admin" /></el-form-item>
        <el-form-item label="显示排序" prop="roleSort"><el-input-number v-model="form.roleSort" :min="0" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submit">确定</el-button>
      </template>
    </el-dialog>

    <!-- 菜单权限分配 -->
    <el-dialog v-model="menuDialog.visible" :title="`菜单权限 - ${menuDialog.roleName}`" width="420px">
      <el-tree ref="menuTreeRef" :data="menuTreeData" node-key="id" show-checkbox
        :props="{ label: 'label', children: 'children' }" default-expand-all />
      <template #footer>
        <el-button @click="menuDialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="menuSubmitting" @click="submitMenuAuth">确定</el-button>
      </template>
    </el-dialog>

    <!-- 数据权限配置 -->
    <el-dialog v-model="scopeDialog.visible" :title="`数据权限 - ${scopeDialog.roleName}`" width="520px">
      <el-form label-width="100px">
        <el-form-item label="数据范围">
          <el-select v-model="scopeForm.dataScope" style="width: 100%">
            <el-option v-for="o in DATA_SCOPE_OPTIONS" :key="o.value" :label="o.label" :value="o.value" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="scopeForm.dataScope === 2" label="自定义部门">
          <el-tree ref="scopeTreeRef" :data="deptTreeData" node-key="id" show-checkbox check-strictly
            :props="{ label: 'label', children: 'children' }" default-expand-all style="max-height: 320px; overflow: auto" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="scopeDialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="scopeSubmitting" @click="submitDataScope">确定</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.page { padding: 16px; }
.toolbar { margin-bottom: 12px; }
.pager { margin-top: 12px; justify-content: flex-end; }
</style>
