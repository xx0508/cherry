<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import {
  addApp, apiCatalog, assignAppAuth, getAppAuth, listApps, removeApps, resetAppSecret, updateApp
} from '@/api/system/app'
import type { AppBody, AppCreatedVo, AppQuery, SysApiVo, SysAppVo } from '@/api/types'
import { useTable } from '@/utils/useTable'
import { useDict } from '@/utils/dict'
import { hasPerm } from '@/utils/permission'

const { label } = useDict('sys_normal_disable')

const { loading, rows, total, query, load, search, reset, onPageChange } = useTable<AppQuery, SysAppVo>(
  (params: AppQuery) => listApps(params),
  { pageNum: 1, pageSize: 10, appName: '', status: undefined } as AppQuery
)

// ---------------- 应用 CRUD ----------------
const dialog = reactive({ visible: false, title: '' })
const formRef = ref<FormInstance>()
const submitting = ref(false)
const form = reactive<AppBody>({ appName: '', status: 0, rateQps: null, rateDay: null })
const rules: FormRules = {
  appName: [{ required: true, message: '请输入应用名称', trigger: 'blur' }]
}
function openAdd() {
  Object.assign(form, { id: undefined, appName: '', status: 0, rateQps: null, rateDay: null })
  dialog.title = '新增应用'; dialog.visible = true
}
function openEdit(row: SysAppVo) {
  Object.assign(form, { id: row.id, appName: row.appName, status: row.status, rateQps: row.rateQps, rateDay: row.rateDay })
  dialog.title = '修改应用'; dialog.visible = true
}
async function submit() {
  if (!await formRef.value?.validate?.()) return
  submitting.value = true
  try {
    if (form.id) {
      await updateApp(form); ElMessage.success('修改成功'); dialog.visible = false; load()
    } else {
      const created = await addApp(form)
      ElMessage.success('新增成功'); dialog.visible = false; load(); showSecret(created)
    }
  } finally { submitting.value = false }
}
async function handleDelete(row: SysAppVo) {
  await ElMessageBox.confirm(`确认删除应用「${row.appName}」？授权矩阵将一并清除。`, '提示', { type: 'warning' })
  await removeApps([row.id])
  ElMessage.success('删除成功'); load()
}
async function handleResetSecret(row: SysAppVo) {
  await ElMessageBox.confirm(`确认重置应用「${row.appName}」的密钥？旧密钥立即失效。`, '提示', { type: 'warning' })
  const created = await resetAppSecret(row.id)
  ElMessage.success('密钥已重置'); load(); showSecret(created)
}

// ---------------- 密钥一次性回显 ----------------
const secretDialog = reactive({ visible: false })
const secretData = ref<AppCreatedVo | null>(null)
function showSecret(c: AppCreatedVo) { secretData.value = c; secretDialog.visible = true }
async function copySecret(text: string) {
  try { await navigator.clipboard.writeText(text); ElMessage.success('已复制') }
  catch { ElMessage.warning('复制失败，请手动复制') }
}

// ---------------- 授权矩阵 ----------------
const authDialog = reactive({ visible: false, appId: 0, appName: '' })
const catalog = ref<SysApiVo[]>([])
const checkedApis = ref<number[]>([])
const authSubmitting = ref(false)
const groupedCatalog = computed(() => {
  const map = new Map<string, SysApiVo[]>()
  for (const api of catalog.value) {
    const k = api.category || '未分类'
    if (!map.has(k)) map.set(k, [])
    map.get(k)!.push(api)
  }
  return [...map.entries()]
})
async function openAuth(row: SysAppVo) {
  authDialog.appId = row.id; authDialog.appName = row.appName; authDialog.visible = true
  if (!catalog.value.length) catalog.value = await apiCatalog()
  checkedApis.value = await getAppAuth(row.id)
}
async function submitAuth() {
  authSubmitting.value = true
  try {
    await assignAppAuth({ appId: authDialog.appId, apiIds: checkedApis.value })
    ElMessage.success('授权矩阵已更新'); authDialog.visible = false
  } finally { authSubmitting.value = false }
}

onMounted(() => load())
</script>

<template>
  <div class="page">
    <el-form :inline="true" @submit.prevent="search">
      <el-form-item label="应用名称"><el-input v-model="query.appName" clearable /></el-form-item>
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
      <el-button v-permission="'system:app:add'" type="primary" @click="openAdd">新增</el-button>
    </el-row>

    <el-table v-loading="loading" :data="rows">
      <el-table-column prop="appName" label="应用名称" min-width="140" />
      <el-table-column prop="appKey" label="AppKey" min-width="200" show-overflow-tooltip />
      <el-table-column label="状态" width="90">
        <template #default="{ row }"><el-tag :type="row.status === 0 ? 'success' : 'danger'">{{ label('sys_normal_disable', row.status) }}</el-tag></template>
      </el-table-column>
      <el-table-column prop="rateQps" label="QPS 限速" width="100" />
      <el-table-column prop="rateDay" label="日限速" width="100" />
      <el-table-column prop="appSecretKeyVersion" label="密钥版本" width="90" />
      <el-table-column prop="createTime" label="创建时间" min-width="180" />
      <el-table-column label="操作" width="300" fixed="right">
        <template #default="{ row }">
          <el-button v-permission="'system:app:edit'" link type="primary" @click="openEdit(row as SysAppVo)">修改</el-button>
          <el-button v-permission="'system:app:resetSecret'" link type="primary" @click="handleResetSecret(row as SysAppVo)">重置密钥</el-button>
          <el-button v-permission="'system:app:auth'" link type="primary" @click="openAuth(row as SysAppVo)">授权矩阵</el-button>
          <el-button v-permission="'system:app:remove'" link type="danger" @click="handleDelete(row as SysAppVo)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-pagination class="pager" background layout="total, sizes, prev, pager, next, jumper"
      :total="total" :current-page="query.pageNum" :page-size="query.pageSize"
      @size-change="(s: number) => onPageChange(1, s)" @current-change="(p: number) => onPageChange(p, query.pageSize)" />

    <!-- 应用 CRUD -->
    <el-dialog v-model="dialog.visible" :title="dialog.title" width="520px" @closed="formRef?.resetFields()">
      <el-form ref="formRef" :model="form" :rules="rules" label-width="100px">
        <el-form-item label="应用名称" prop="appName"><el-input v-model="form.appName" /></el-form-item>
        <el-form-item label="状态" prop="status">
          <el-radio-group v-model="form.status"><el-radio :value="0">正常</el-radio><el-radio :value="1">停用</el-radio></el-radio-group>
        </el-form-item>
        <el-form-item label="QPS 限速" prop="rateQps"><el-input-number v-model="form.rateQps" :min="0" placeholder="0=不限" /></el-form-item>
        <el-form-item label="日调用上限" prop="rateDay"><el-input-number v-model="form.rateDay" :min="0" placeholder="0=不限" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submit">确定</el-button>
      </template>
    </el-dialog>

    <!-- 密钥一次性回显 -->
    <el-dialog v-model="secretDialog.visible" title="应用密钥（仅此一次显示）" width="520px" :close-on-click-modal="false">
      <el-alert type="warning" :closable="false" show-icon title="请立即复制并妥善保管，关闭后明文不再显示。" />
      <el-descriptions :column="1" border class="secret-desc">
        <el-descriptions-item label="AppKey">
          <span>{{ secretData?.appKey }}</span>
          <el-button link type="primary" @click="copySecret(secretData?.appKey ?? '')">复制</el-button>
        </el-descriptions-item>
        <el-descriptions-item label="AppSecret">
          <span class="secret">{{ secretData?.appSecret }}</span>
          <el-button link type="primary" @click="copySecret(secretData?.appSecret ?? '')">复制</el-button>
        </el-descriptions-item>
      </el-descriptions>
      <template #footer>
        <el-button type="primary" @click="secretDialog.visible = false">我已保存</el-button>
      </template>
    </el-dialog>

    <!-- 授权矩阵 -->
    <el-dialog v-model="authDialog.visible" :title="`授权矩阵 - ${authDialog.appName}`" width="640px">
      <el-checkbox-group v-model="checkedApis">
        <div v-for="[category, apis] in groupedCatalog" :key="category" class="api-group">
          <div class="api-group-title">{{ category }}</div>
          <el-checkbox v-for="a in apis" :key="a.id" :value="a.id" :disabled="a.status === 1">
            {{ a.apiName }} <span class="api-method">[{{ a.method }}]</span> {{ a.path }}
          </el-checkbox>
        </div>
      </el-checkbox-group>
      <template #footer>
        <el-button @click="authDialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="authSubmitting" @click="submitAuth">确定</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.page { padding: 16px; }
.toolbar { margin-bottom: 12px; }
.pager { margin-top: 12px; justify-content: flex-end; }
.secret-desc { margin-top: 12px; }
.secret { font-family: monospace; word-break: break-all; }
.api-group { margin-bottom: 12px; }
.api-group-title { font-weight: 600; margin-bottom: 6px; color: var(--el-text-color-primary); }
.api-method { color: var(--el-color-info); font-size: 12px; }
</style>
