<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { cleanOperLogs, listOperLogs, removeOperLogs } from '@/api/monitor/operlog'
import type { OperLogQuery, SysOperLogVo } from '@/api/types'
import { useTable } from '@/utils/useTable'

const BUSINESS_TYPES = [
  { value: 0, label: '其他' }, { value: 1, label: '新增' }, { value: 2, label: '删除' },
  { value: 3, label: '修改' }, { value: 4, label: '导入' }, { value: 5, label: '导出' },
  { value: 6, label: '授权' }, { value: 7, label: '强退' }, { value: 9, label: '清空' }
]
function bizLabel(v: number | null) { return BUSINESS_TYPES.find(b => b.value === v)?.label ?? '-' }

const { loading, rows, total, query, load, search, reset, onPageChange } = useTable<OperLogQuery, SysOperLogVo>(
  (params: OperLogQuery) => listOperLogs(params),
  { pageNum: 1, pageSize: 10, title: '', operName: '', businessType: undefined, status: undefined } as OperLogQuery
)

const selected = ref<number[]>([])
function handleSelectionChange(rows: SysOperLogVo[]) { selected.value = rows.map(r => r.operId) }

const detail = reactive({ visible: false, row: null as SysOperLogVo | null })
function openDetail(row: SysOperLogVo) { detail.row = row; detail.visible = true }

async function handleDelete() {
  if (!selected.value.length) { ElMessage.warning('请选择记录'); return }
  await ElMessageBox.confirm(`确认删除选中的 ${selected.value.length} 条日志？`, '提示', { type: 'warning' })
  await removeOperLogs(selected.value)
  ElMessage.success('删除成功'); load()
}
async function handleClean() {
  await ElMessageBox.confirm('确认清空全部操作日志？此操作不可逆。', '提示', { type: 'warning' })
  await cleanOperLogs()
  ElMessage.success('清空成功'); load()
}

onMounted(() => load())
</script>

<template>
  <div class="page">
    <el-form :inline="true" @submit.prevent="search">
      <el-form-item label="模块"><el-input v-model="query.title" clearable /></el-form-item>
      <el-form-item label="操作人"><el-input v-model="query.operName" clearable /></el-form-item>
      <el-form-item label="类型">
        <el-select v-model="query.businessType" placeholder="全部" clearable style="width: 120px">
          <el-option v-for="b in BUSINESS_TYPES" :key="b.value" :label="b.label" :value="b.value" />
        </el-select>
      </el-form-item>
      <el-form-item label="状态">
        <el-select v-model="query.status" placeholder="全部" clearable style="width: 120px">
          <el-option label="成功" :value="0" /><el-option label="失败" :value="1" />
        </el-select>
      </el-form-item>
      <el-form-item>
        <el-button type="primary" @click="search">搜索</el-button>
        <el-button @click="reset">重置</el-button>
      </el-form-item>
    </el-form>

    <el-row :gutter="10" class="toolbar">
      <el-button v-permission="'monitor:operlog:remove'" type="danger" :disabled="!selected.length" @click="handleDelete">删除选中</el-button>
      <el-button v-permission="'monitor:operlog:remove'" type="warning" @click="handleClean">清空</el-button>
    </el-row>

    <el-table v-loading="loading" :data="rows" @selection-change="handleSelectionChange">
      <el-table-column type="selection" width="50" />
      <el-table-column label="模块" min-width="120">
        <template #default="{ row }">{{ row.title }}{{ row.businessType != null ? ' / ' + bizLabel(row.businessType) : '' }}</template>
      </el-table-column>
      <el-table-column prop="operName" label="操作人" width="110" />
      <el-table-column label="请求方式" width="90">
        <template #default="{ row }">{{ row.requestMethod ?? '-' }}</template>
      </el-table-column>
      <el-table-column prop="operIp" label="IP" width="130" />
      <el-table-column label="状态" width="80">
        <template #default="{ row }">
          <el-tag :type="row.status === 0 ? 'success' : 'danger'">{{ row.status === 0 ? '成功' : '失败' }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="costTime" label="耗时(ms)" width="100" />
      <el-table-column prop="operTime" label="操作时间" min-width="180" />
      <el-table-column label="操作" width="80" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" @click="openDetail(row as SysOperLogVo)">详情</el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-pagination class="pager" background layout="total, sizes, prev, pager, next, jumper"
      :total="total" :current-page="query.pageNum" :page-size="query.pageSize"
      @size-change="(s: number) => onPageChange(1, s)" @current-change="(p: number) => onPageChange(p, query.pageSize)" />

    <el-drawer v-model="detail.visible" title="操作日志详情" size="560px">
      <el-descriptions v-if="detail.row" :column="1" border>
        <el-descriptions-item label="模块">{{ detail.row.title }}</el-descriptions-item>
        <el-descriptions-item label="业务类型">{{ bizLabel(detail.row.businessType) }}</el-descriptions-item>
        <el-descriptions-item label="操作人">{{ detail.row.operName }}</el-descriptions-item>
        <el-descriptions-item label="请求方式">{{ detail.row.requestMethod }}</el-descriptions-item>
        <el-descriptions-item label="方法">{{ detail.row.method }}</el-descriptions-item>
        <el-descriptions-item label="请求URL">{{ detail.row.operUrl }}</el-descriptions-item>
        <el-descriptions-item label="IP">{{ detail.row.operIp }}</el-descriptions-item>
        <el-descriptions-item label="位置">{{ detail.row.operLocation }}</el-descriptions-item>
        <el-descriptions-item label="状态">
          <el-tag :type="detail.row.status === 0 ? 'success' : 'danger'">{{ detail.row.status === 0 ? '成功' : '失败' }}</el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="耗时">{{ detail.row.costTime }} ms</el-descriptions-item>
        <el-descriptions-item label="操作时间">{{ detail.row.operTime }}</el-descriptions-item>
        <el-descriptions-item label="请求参数"><pre class="json">{{ detail.row.operParam }}</pre></el-descriptions-item>
        <el-descriptions-item label="返回结果"><pre class="json">{{ detail.row.jsonResult }}</pre></el-descriptions-item>
        <el-descriptions-item v-if="detail.row.errorMsg" label="错误信息"><pre class="json">{{ detail.row.errorMsg }}</pre></el-descriptions-item>
      </el-descriptions>
    </el-drawer>
  </div>
</template>

<style scoped>
.page { padding: 16px; }
.toolbar { margin-bottom: 12px; }
.pager { margin-top: 12px; justify-content: flex-end; }
.json { white-space: pre-wrap; word-break: break-all; margin: 0; font-size: 12px; }
</style>
