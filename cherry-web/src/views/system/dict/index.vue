<script setup lang="ts">
import { reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import {
  addDictData, addDictType, dictDataByType, listDictData, listDictTypes, refreshDictCache,
  removeDictData, removeDictTypes, updateDictData, updateDictType
} from '@/api/system/dict'
import { useTable } from '@/utils/useTable'
import type { DictDataBody, DictDataQuery, DictTypeBody, DictTypeQuery, SysDictDataVo, SysDictTypeVo } from '@/api/types'

// ---- 字典类型 ----
const { loading, rows, total, query, load, search, reset, onPageChange } = useTable(
  (params: DictTypeQuery) => listDictTypes(params),
  { pageNum: 1, pageSize: 10, dictName: '', dictType: '', status: undefined } as DictTypeQuery
)
const typeDialog = reactive({ visible: false, title: '' })
const typeFormRef = ref<FormInstance>()
const typeForm = reactive<DictTypeBody>({ dictName: '', dictType: '', status: 0 })
const typeRules: FormRules = {
  dictName: [{ required: true, message: '请输入字典名称', trigger: 'blur' }],
  dictType: [{ required: true, message: '请输入字典类型', trigger: 'blur' }]
}
const submitting = ref(false)
const selected = ref<number[]>([])

function openTypeAdd() {
  Object.assign(typeForm, { id: undefined, dictName: '', dictType: '', status: 0 })
  typeDialog.title = '新增字典类型'; typeDialog.visible = true
}
function openTypeEdit(row: SysDictTypeVo) {
  Object.assign(typeForm, { id: row.id, dictName: row.dictName, dictType: row.dictType, status: row.status })
  typeDialog.title = '修改字典类型'; typeDialog.visible = true
}
async function submitType() {
  if (!await typeFormRef.value?.validate?.()) return
  submitting.value = true
  try {
    if (typeForm.id) await updateDictType(typeForm)
    else await addDictType(typeForm)
    ElMessage.success(typeForm.id ? '修改成功' : '新增成功')
    typeDialog.visible = false; load()
  } finally { submitting.value = false }
}
async function handleTypeDelete(row?: SysDictTypeVo) {
  const ids = row ? [row.id] : selected.value
  if (!ids.length) return
  await ElMessageBox.confirm(`确认删除选中的 ${ids.length} 项字典类型？`, '提示', { type: 'warning' })
  await removeDictTypes(ids)
  ElMessage.success('删除成功'); load()
}
async function handleRefreshCache() {
  await refreshDictCache()
  ElMessage.success('缓存已刷新')
}

// ---- 字典数据（抽屉） ----
const drawer = reactive({ visible: false })
const currentType = ref('')
const dataState = reactive(useTable(
  (params: DictDataQuery) => listDictData(params),
  { pageNum: 1, pageSize: 10, dictType: '', dictLabel: '', status: undefined } as DictDataQuery
))
const dataDialog = reactive({ visible: false, title: '' })
const dataFormRef = ref<FormInstance>()
const dataForm = reactive<DictDataBody>({ dictSort: 0, dictLabel: '', dictValue: '', dictType: '', listClass: 'default', isDefault: 0, status: 0 })
const dataRules: FormRules = {
  dictLabel: [{ required: true, message: '请输入数据标签', trigger: 'blur' }],
  dictValue: [{ required: true, message: '请输入数据键值', trigger: 'blur' }]
}
const dataSelected = ref<number[]>([])

function openData(row: SysDictTypeVo) {
  currentType.value = row.dictType
  dataState.query.dictType = row.dictType
  dataState.query.dictLabel = ''
  dataState.query.pageNum = 1
  drawer.visible = true
  dataState.load()
}
function openDataAdd() {
  Object.assign(dataForm, { id: undefined, dictSort: 0, dictLabel: '', dictValue: '', dictType: currentType.value, listClass: 'default', isDefault: 0, status: 0 })
  dataDialog.title = '新增字典数据'; dataDialog.visible = true
}
function openDataEdit(row: SysDictDataVo) {
  Object.assign(dataForm, { id: row.id, dictSort: row.dictSort, dictLabel: row.dictLabel, dictValue: row.dictValue, dictType: row.dictType, listClass: row.listClass || 'default', isDefault: row.isDefault, status: row.status })
  dataDialog.title = '修改字典数据'; dataDialog.visible = true
}
async function submitData() {
  if (!await dataFormRef.value?.validate?.()) return
  submitting.value = true
  try {
    if (dataForm.id) await updateDictData(dataForm)
    else await addDictData(dataForm)
    ElMessage.success(dataForm.id ? '修改成功' : '新增成功')
    dataDialog.visible = false; dataState.load()
  } finally { submitting.value = false }
}
async function handleDataDelete(row?: SysDictDataVo) {
  const ids = row ? [row.id] : dataSelected.value
  if (!ids.length) return
  await ElMessageBox.confirm(`确认删除选中的 ${ids.length} 项字典数据？`, '提示', { type: 'warning' })
  await removeDictData(ids)
  ElMessage.success('删除成功'); dataState.load()
}
load()
</script>

<template>
  <div class="page">
    <el-form :inline="true" @submit.prevent="search">
      <el-form-item label="字典名称"><el-input v-model="query.dictName" placeholder="字典名称" clearable /></el-form-item>
      <el-form-item label="字典类型"><el-input v-model="query.dictType" placeholder="字典类型" clearable /></el-form-item>
      <el-form-item>
        <el-button type="primary" @click="search">搜索</el-button>
        <el-button @click="reset">重置</el-button>
      </el-form-item>
    </el-form>

    <el-row :gutter="10" class="toolbar">
      <el-button v-permission="'system:dict:add'" type="primary" @click="openTypeAdd">新增</el-button>
      <el-button v-permission="'system:dict:remove'" type="danger" :disabled="!selected.length" @click="handleTypeDelete()">删除</el-button>
      <el-button v-permission="'system:dict:refreshCache'" @click="handleRefreshCache">刷新缓存</el-button>
    </el-row>

    <el-table v-loading="loading" :data="rows" row-key="id" @selection-change="(s: SysDictTypeVo[]) => selected = s.map(r => r.id)">
      <el-table-column type="selection" width="48" />
      <el-table-column prop="dictName" label="字典名称" min-width="140" />
      <el-table-column label="字典类型" min-width="180">
        <template #default="{ row }"><el-link type="primary" @click="openData(row as SysDictTypeVo)">{{ row.dictType }}</el-link></template>
      </el-table-column>
      <el-table-column label="状态" width="90">
        <template #default="{ row }"><el-tag :type="row.status === 0 ? 'success' : 'danger'">{{ row.status === 0 ? '正常' : '停用' }}</el-tag></template>
      </el-table-column>
      <el-table-column prop="createTime" label="创建时间" width="180" />
      <el-table-column label="操作" width="220" fixed="right">
        <template #default="{ row }">
          <el-button v-permission="'system:dict:edit'" link type="primary" @click="openData(row as SysDictTypeVo)">数据</el-button>
          <el-button v-permission="'system:dict:edit'" link type="primary" @click="openTypeEdit(row as SysDictTypeVo)">修改</el-button>
          <el-button v-permission="'system:dict:remove'" link type="danger" @click="handleTypeDelete(row as SysDictTypeVo)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-pagination class="pager" background :current-page="query.pageNum" :page-size="query.pageSize" :total="total"
      :page-sizes="[10, 20, 50]" layout="total, sizes, prev, pager, next, jumper"
      @size-change="(s: number) => onPageChange(1, s)" @current-change="(p: number) => onPageChange(p, query.pageSize)" />

    <el-dialog v-model="typeDialog.visible" :title="typeDialog.title" width="520px" @closed="typeFormRef?.resetFields()">
      <el-form ref="typeFormRef" :model="typeForm" :rules="typeRules" label-width="90px">
        <el-form-item label="字典名称" prop="dictName"><el-input v-model="typeForm.dictName" /></el-form-item>
        <el-form-item label="字典类型" prop="dictType"><el-input v-model="typeForm.dictType" :disabled="!!typeForm.id" /></el-form-item>
        <el-form-item label="状态" prop="status">
          <el-radio-group v-model="typeForm.status"><el-radio :value="0">正常</el-radio><el-radio :value="1">停用</el-radio></el-radio-group>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="typeDialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submitType">确定</el-button>
      </template>
    </el-dialog>

    <el-drawer v-model="drawer.visible" :title="`字典数据 - ${currentType}`" size="70%">
      <el-form :inline="true" @submit.prevent="dataState.search">
        <el-form-item label="数据标签"><el-input v-model="dataState.query.dictLabel" clearable /></el-form-item>
        <el-form-item>
          <el-button type="primary" @click="dataState.search">搜索</el-button>
          <el-button @click="dataState.reset">重置</el-button>
        </el-form-item>
      </el-form>
      <el-row :gutter="10" class="toolbar">
        <el-button v-permission="'system:dict:add'" type="primary" @click="openDataAdd">新增</el-button>
        <el-button v-permission="'system:dict:remove'" type="danger" :disabled="!dataSelected.length" @click="handleDataDelete()">删除</el-button>
      </el-row>
      <el-table v-loading="dataState.loading" :data="dataState.rows" row-key="id" @selection-change="(s: SysDictDataVo[]) => dataSelected = s.map(r => r.id)">
        <el-table-column type="selection" width="48" />
        <el-table-column prop="dictSort" label="排序" width="70" />
        <el-table-column prop="dictLabel" label="数据标签" min-width="120">
          <template #default="{ row }"><el-tag :type="row.listClass || 'default'">{{ row.dictLabel }}</el-tag></template>
        </el-table-column>
        <el-table-column prop="dictValue" label="数据键值" min-width="120" />
        <el-table-column label="状态" width="90">
          <template #default="{ row }"><el-tag :type="row.status === 0 ? 'success' : 'danger'">{{ row.status === 0 ? '正常' : '停用' }}</el-tag></template>
        </el-table-column>
        <el-table-column label="操作" width="150" fixed="right">
          <template #default="{ row }">
            <el-button v-permission="'system:dict:edit'" link type="primary" @click="openDataEdit(row as SysDictDataVo)">修改</el-button>
            <el-button v-permission="'system:dict:remove'" link type="danger" @click="handleDataDelete(row as SysDictDataVo)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
      <el-pagination class="pager" background :current-page="dataState.query.pageNum" :page-size="dataState.query.pageSize" :total="dataState.total"
        :page-sizes="[10, 20, 50]" layout="total, sizes, prev, pager, next, jumper"
        @size-change="(s: number) => dataState.onPageChange(1, s)" @current-change="(p: number) => dataState.onPageChange(p, dataState.query.pageSize)" />

      <el-dialog v-model="dataDialog.visible" :title="dataDialog.title" width="520px" append-to-body @closed="dataFormRef?.resetFields()">
        <el-form ref="dataFormRef" :model="dataForm" :rules="dataRules" label-width="90px">
          <el-form-item label="数据标签" prop="dictLabel"><el-input v-model="dataForm.dictLabel" /></el-form-item>
          <el-form-item label="数据键值" prop="dictValue"><el-input v-model="dataForm.dictValue" /></el-form-item>
          <el-form-item label="显示排序" prop="dictSort"><el-input-number v-model="dataForm.dictSort" :min="0" /></el-form-item>
          <el-form-item label="样式" prop="listClass">
            <el-select v-model="dataForm.listClass" placeholder="样式">
              <el-option label="默认" value="default" /><el-option label="primary" value="primary" /><el-option label="success" value="success" />
              <el-option label="info" value="info" /><el-option label="warning" value="warning" /><el-option label="danger" value="danger" />
            </el-select>
          </el-form-item>
          <el-form-item label="默认" prop="isDefault">
            <el-radio-group v-model="dataForm.isDefault"><el-radio :value="0">否</el-radio><el-radio :value="1">是</el-radio></el-radio-group>
          </el-form-item>
          <el-form-item label="状态" prop="status">
            <el-radio-group v-model="dataForm.status"><el-radio :value="0">正常</el-radio><el-radio :value="1">停用</el-radio></el-radio-group>
          </el-form-item>
        </el-form>
        <template #footer>
          <el-button @click="dataDialog.visible = false">取消</el-button>
          <el-button type="primary" :loading="submitting" @click="submitData">确定</el-button>
        </template>
      </el-dialog>
    </el-drawer>
  </div>
</template>

<style scoped>
.page { padding: 16px; }
.toolbar { margin-bottom: 12px; }
.pager { margin-top: 12px; justify-content: flex-end; }
</style>
