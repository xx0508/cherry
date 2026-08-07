<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { addDept, deptTreeselect, listDepts, removeDept, updateDept } from '@/api/system/dept'
import { buildTree } from '@/utils/tree'
import { useDict } from '@/utils/dict'
import type { DeptBody, DeptQuery, SysDeptVo, TreeSelectVo } from '@/api/types'

const { label } = useDict('sys_normal_disable')

const loading = ref(false)
const rows = ref<SysDeptVo[]>([])
const treeData = computed(() => buildTree(rows.value))
const query = reactive<DeptQuery>({ deptName: '', status: undefined })

async function load() {
  loading.value = true
  try { rows.value = await listDepts({ deptName: query.deptName || undefined, status: query.status }) }
  finally { loading.value = false }
}
function search() { load() }
function reset() { query.deptName = ''; query.status = undefined; load() }

const dialog = reactive({ visible: false, title: '' })
const formRef = ref<FormInstance>()
const submitting = ref(false)
const form = reactive<DeptBody>({ parentId: 0, deptName: '', orderNum: 0, status: 0 })
const rules: FormRules = {
  deptName: [{ required: true, message: '请输入部门名称', trigger: 'blur' }],
  orderNum: [{ required: true, message: '请输入显示排序', trigger: 'blur' }]
}
const deptOptions = ref<TreeSelectVo[]>([])

function openAdd(row?: SysDeptVo) {
  Object.assign(form, { id: undefined, parentId: row?.id ?? 0, deptName: '', orderNum: 0, status: 0 })
  dialog.title = '新增部门'; dialog.visible = true
}
function openEdit(row: SysDeptVo) {
  Object.assign(form, { id: row.id, parentId: row.parentId, deptName: row.deptName, orderNum: row.orderNum, status: row.status })
  dialog.title = '修改部门'; dialog.visible = true
}
async function submit() {
  if (!await formRef.value?.validate?.()) return
  submitting.value = true
  try {
    if (form.id) await updateDept(form)
    else await addDept(form)
    ElMessage.success(form.id ? '修改成功' : '新增成功')
    dialog.visible = false; await load(); deptOptions.value = await deptTreeselect()
  } finally { submitting.value = false }
}
async function handleDelete(row: SysDeptVo) {
  await ElMessageBox.confirm(`确认删除部门「${row.deptName}」？存在子部门将一并删除。`, '提示', { type: 'warning' })
  await removeDept(row.id)
  ElMessage.success('删除成功'); await load(); deptOptions.value = await deptTreeselect()
}
onMounted(async () => {
  await load()
  deptOptions.value = await deptTreeselect()
})
</script>

<template>
  <div class="page">
    <el-form :inline="true" @submit.prevent="search">
      <el-form-item label="部门名称"><el-input v-model="query.deptName" clearable /></el-form-item>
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
      <el-button v-permission="'system:dept:add'" type="primary" @click="openAdd()">新增</el-button>
    </el-row>

    <el-table v-loading="loading" :data="treeData" row-key="id" :tree-props="{ children: 'children' }" default-expand-all>
      <el-table-column prop="deptName" label="部门名称" min-width="200" />
      <el-table-column prop="orderNum" label="排序" width="80" />
      <el-table-column label="状态" width="100">
        <template #default="{ row }"><el-tag :type="row.status === 0 ? 'success' : 'danger'">{{ label('sys_normal_disable', row.status) }}</el-tag></template>
      </el-table-column>
      <el-table-column prop="createTime" label="创建时间" min-width="180" />
      <el-table-column label="操作" width="220" fixed="right">
        <template #default="{ row }">
          <el-button v-permission="'system:dept:add'" link type="primary" @click="openAdd(row as SysDeptVo)">新增</el-button>
          <el-button v-permission="'system:dept:edit'" link type="primary" @click="openEdit(row as SysDeptVo)">修改</el-button>
          <el-button v-permission="'system:dept:remove'" link type="danger" @click="handleDelete(row as SysDeptVo)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-dialog v-model="dialog.visible" :title="dialog.title" width="600px" @closed="formRef?.resetFields()">
      <el-form ref="formRef" :model="form" :rules="rules" label-width="100px">
        <el-form-item label="上级部门" prop="parentId">
          <el-tree-select v-model="form.parentId" :data="deptOptions" node-key="id" :props="{ label: 'label', children: 'children' }" check-strictly :render-after-expand="false" style="width: 100%">
            <template #default="{ data }">{{ data.label || '主类目' }}</template>
          </el-tree-select>
        </el-form-item>
        <el-form-item label="部门名称" prop="deptName"><el-input v-model="form.deptName" /></el-form-item>
        <el-form-item label="显示排序" prop="orderNum"><el-input-number v-model="form.orderNum" :min="0" /></el-form-item>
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
