<script setup lang="ts">
import { reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { addTenant, listTenants, removeTenants, updateTenant } from '@/api/system/tenant'
import { useTable } from '@/utils/useTable'
import { useDict } from '@/utils/dict'
import type { SysTenantVo, TenantBody, TenantQuery } from '@/api/types'

const { dicts, label } = useDict('sys_normal_disable')

const { loading, rows, total, query, load, search, reset, onPageChange } = useTable(
  (params: TenantQuery) => listTenants(params),
  { pageNum: 1, pageSize: 10, tenantCode: '', tenantName: '', status: undefined } as TenantQuery
)
const dialog = reactive({ visible: false, title: '' })
const formRef = ref<FormInstance>()
const submitting = ref(false)
const form = reactive<TenantBody>({ tenantCode: '', tenantName: '', status: 0, contact: '', domain: '', expireTime: '', adminPassword: '' })
const rules: FormRules = {
  tenantCode: [{ required: true, message: '请输入租户编码', trigger: 'blur' }],
  tenantName: [{ required: true, message: '请输入租户名称', trigger: 'blur' }],
  adminPassword: [{ required: true, message: '请输入初始管理员密码', trigger: 'blur' }]
}
const selected = ref<number[]>([])

function openAdd() {
  Object.assign(form, { id: undefined, tenantCode: '', tenantName: '', status: 0, contact: '', domain: '', expireTime: '', adminPassword: '' })
  dialog.title = '新增租户'; dialog.visible = true
}
function openEdit(row: SysTenantVo) {
  Object.assign(form, { id: row.id, tenantCode: row.tenantCode, tenantName: row.tenantName, status: row.status, contact: row.contact ?? '', domain: row.domain ?? '', expireTime: row.expireTime ?? '', adminPassword: '' })
  dialog.title = '修改租户'; dialog.visible = true
}
async function submit() {
  if (!await formRef.value?.validate?.()) return
  submitting.value = true
  try {
    if (form.id) {
      const { adminPassword: _omit, ...body } = form
      await updateTenant(body)
    } else {
      await addTenant(form)
    }
    ElMessage.success(form.id ? '修改成功' : '新增成功')
    dialog.visible = false; load()
  } finally { submitting.value = false }
}
async function handleDelete(row?: SysTenantVo) {
  const ids = row ? [row.id] : selected.value
  if (!ids.length) return
  await ElMessageBox.confirm(`确认删除选中的 ${ids.length} 个租户？租户下用户/数据将一并清理。`, '危险操作', { type: 'warning' })
  await removeTenants(ids)
  ElMessage.success('删除成功'); load()
}
load()
</script>

<template>
  <div class="page">
    <el-form :inline="true" @submit.prevent="search">
      <el-form-item label="租户编码"><el-input v-model="query.tenantCode" clearable /></el-form-item>
      <el-form-item label="租户名称"><el-input v-model="query.tenantName" clearable /></el-form-item>
      <el-form-item>
        <el-button type="primary" @click="search">搜索</el-button>
        <el-button @click="reset">重置</el-button>
      </el-form-item>
    </el-form>

    <el-row :gutter="10" class="toolbar">
      <el-button v-permission="'system:tenant:add'" type="primary" @click="openAdd">新增</el-button>
      <el-button v-permission="'system:tenant:remove'" type="danger" :disabled="!selected.length" @click="handleDelete()">删除</el-button>
    </el-row>

    <el-table v-loading="loading" :data="rows" row-key="id" @selection-change="(s: SysTenantVo[]) => selected = s.map(r => r.id)">
      <el-table-column type="selection" width="48" />
      <el-table-column prop="tenantCode" label="租户编码" min-width="120" />
      <el-table-column prop="tenantName" label="租户名称" min-width="140" />
      <el-table-column prop="domain" label="域名" min-width="160" show-overflow-tooltip />
      <el-table-column prop="expireTime" label="过期时间" width="180" />
      <el-table-column label="状态" width="90">
        <template #default="{ row }"><el-tag :type="row.status === 0 ? 'success' : 'danger'">{{ label('sys_normal_disable', row.status) }}</el-tag></template>
      </el-table-column>
      <el-table-column prop="createTime" label="创建时间" width="180" />
      <el-table-column label="操作" width="160" fixed="right">
        <template #default="{ row }">
          <el-button v-permission="'system:tenant:edit'" link type="primary" @click="openEdit(row as SysTenantVo)">修改</el-button>
          <el-button v-permission="'system:tenant:remove'" link type="danger" @click="handleDelete(row as SysTenantVo)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-pagination class="pager" background :current-page="query.pageNum" :page-size="query.pageSize" :total="total"
      :page-sizes="[10, 20, 50]" layout="total, sizes, prev, pager, next, jumper"
      @size-change="(s: number) => onPageChange(1, s)" @current-change="(p: number) => onPageChange(p, query.pageSize)" />

    <el-dialog v-model="dialog.visible" :title="dialog.title" width="600px" @closed="formRef?.resetFields()">
      <el-form ref="formRef" :model="form" :rules="rules" label-width="110px">
        <el-form-item label="租户编码" prop="tenantCode"><el-input v-model="form.tenantCode" :disabled="!!form.id" /></el-form-item>
        <el-form-item label="租户名称" prop="tenantName"><el-input v-model="form.tenantName" /></el-form-item>
        <el-form-item label="联系人" prop="contact"><el-input v-model="form.contact" /></el-form-item>
        <el-form-item label="绑定域名" prop="domain"><el-input v-model="form.domain" placeholder="example.com" /></el-form-item>
        <el-form-item label="过期时间" prop="expireTime">
          <el-date-picker v-model="form.expireTime" type="datetime" value-format="YYYY-MM-DDTHH:mm:ss[Z]" placeholder="不过期则留空" />
        </el-form-item>
        <el-form-item label="状态" prop="status">
          <el-radio-group v-model="form.status"><el-radio :value="0">正常</el-radio><el-radio :value="1">停用</el-radio></el-radio-group>
        </el-form-item>
        <el-form-item v-if="!form.id" label="初始管理员密码" prop="adminPassword">
          <el-input v-model="form.adminPassword" type="password" show-password placeholder="onboarding 初始 admin 密码" />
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
.pager { margin-top: 12px; justify-content: flex-end; }
</style>
