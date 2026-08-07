<script setup lang="ts">
import { reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { addConfig, listConfigs, refreshConfigCache, removeConfigs, updateConfig } from '@/api/system/config'
import { useTable } from '@/utils/useTable'
import type { ConfigBody, ConfigQuery, SysConfigVo } from '@/api/types'

const { loading, rows, total, query, load, search, reset, onPageChange } = useTable(
  (params: ConfigQuery) => listConfigs(params),
  { pageNum: 1, pageSize: 10, configName: '', configKey: '', configType: undefined } as ConfigQuery
)

const dialog = reactive({ visible: false, title: '' })
const formRef = ref<FormInstance>()
const submitting = ref(false)
const form = reactive<ConfigBody>({ configName: '', configKey: '', configValue: '', configType: 0 })
const rules: FormRules = {
  configName: [{ required: true, message: '请输入参数名称', trigger: 'blur' }],
  configKey: [{ required: true, message: '请输入参数键名', trigger: 'blur' }],
  configValue: [{ required: true, message: '请输入参数键值', trigger: 'blur' }]
}
const selected = ref<number[]>([])

function openAdd() {
  Object.assign(form, { id: undefined, configName: '', configKey: '', configValue: '', configType: 0 })
  dialog.title = '新增参数'
  dialog.visible = true
}
function openEdit(row: SysConfigVo) {
  Object.assign(form, {
    id: row.id, configName: row.configName, configKey: row.configKey,
    configValue: row.configValue, configType: row.configType
  })
  dialog.title = '修改参数'
  dialog.visible = true
}
async function submit() {
  if (!await formRef.value?.validate?.()) return
  submitting.value = true
  try {
    if (form.id) await updateConfig(form)
    else await addConfig(form)
    ElMessage.success(form.id ? '修改成功' : '新增成功')
    dialog.visible = false
    load()
  } finally {
    submitting.value = false
  }
}
async function handleDelete(row?: SysConfigVo) {
  const ids = row ? [row.id] : selected.value
  if (!ids.length) return
  await ElMessageBox.confirm(`确认删除选中的 ${ids.length} 项参数？`, '提示', { type: 'warning' })
  await removeConfigs(ids)
  ElMessage.success('删除成功')
  load()
}
async function handleRefreshCache() {
  await refreshConfigCache()
  ElMessage.success('缓存已刷新')
}
// EP el-table 不从 :data 推断行泛型（slot row = DefaultRow），插槽回调用 any[] 接收、内部断言 VO
function handleSelectionChange(sel: any[]) {
  selected.value = (sel as SysConfigVo[]).map((r) => r.id)
}
load()
</script>

<template>
  <div class="page">
    <el-form :inline="true" @submit.prevent="search">
      <el-form-item label="参数名称"><el-input v-model="query.configName" placeholder="参数名称" clearable /></el-form-item>
      <el-form-item label="参数键名"><el-input v-model="query.configKey" placeholder="参数键名" clearable /></el-form-item>
      <el-form-item>
        <el-button type="primary" @click="search">搜索</el-button>
        <el-button @click="reset">重置</el-button>
      </el-form-item>
    </el-form>

    <el-row :gutter="10" class="toolbar">
      <el-button v-permission="'system:config:add'" type="primary" @click="openAdd">新增</el-button>
      <el-button v-permission="'system:config:remove'" type="danger" :disabled="!selected.length" @click="handleDelete()">删除</el-button>
      <el-button v-permission="'system:config:refreshCache'" @click="handleRefreshCache">刷新缓存</el-button>
    </el-row>

    <el-table v-loading="loading" :data="rows" row-key="id" @selection-change="handleSelectionChange">
      <el-table-column type="selection" width="48" />
      <el-table-column prop="configName" label="参数名称" min-width="140" />
      <el-table-column prop="configKey" label="参数键名" min-width="160" />
      <el-table-column prop="configValue" label="参数键值" min-width="180" show-overflow-tooltip />
      <el-table-column label="系统内置" width="100">
        <template #default="{ row }">
          <el-tag :type="row.configType === 0 ? 'warning' : 'info'">{{ row.configType === 0 ? '是' : '否' }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="createTime" label="创建时间" width="180" />
      <el-table-column label="操作" width="160" fixed="right">
        <template #default="{ row }">
          <el-button v-permission="'system:config:edit'" link type="primary" @click="openEdit(row as SysConfigVo)">修改</el-button>
          <el-button v-permission="'system:config:remove'" link type="danger" @click="handleDelete(row as SysConfigVo)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-pagination
      class="pager"
      background
      :current-page="query.pageNum"
      :page-size="query.pageSize"
      :total="total"
      :page-sizes="[10, 20, 50]"
      layout="total, sizes, prev, pager, next, jumper"
      @size-change="(s: number) => onPageChange(1, s)"
      @current-change="(p: number) => onPageChange(p, query.pageSize)"
    />

    <el-dialog v-model="dialog.visible" :title="dialog.title" width="560px" @closed="formRef?.resetFields()">
      <el-form ref="formRef" :model="form" :rules="rules" label-width="90px">
        <el-form-item label="参数名称" prop="configName"><el-input v-model="form.configName" /></el-form-item>
        <el-form-item label="参数键名" prop="configKey"><el-input v-model="form.configKey" /></el-form-item>
        <el-form-item label="参数键值" prop="configValue"><el-input v-model="form.configValue" type="textarea" :rows="3" /></el-form-item>
        <el-form-item label="系统内置" prop="configType">
          <el-radio-group v-model="form.configType">
            <el-radio :value="0">是</el-radio>
            <el-radio :value="1">否</el-radio>
          </el-radio-group>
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
