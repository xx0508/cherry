<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { cleanLogininfors, listLogininfors, removeLogininfors, unlockLogininfor } from '@/api/monitor/logininfor'
import type { LogininforQuery, SysLogininforVo } from '@/api/types'
import { useTable } from '@/utils/useTable'

const { loading, rows, total, query, load, search, reset, onPageChange } = useTable<LogininforQuery, SysLogininforVo>(
  (params: LogininforQuery) => listLogininfors(params),
  { pageNum: 1, pageSize: 10, userName: '', ipaddr: '', status: undefined } as LogininforQuery
)

const selected = ref<number[]>([])
function handleSelectionChange(rows: SysLogininforVo[]) { selected.value = rows.map(r => r.infoId) }

async function handleDelete() {
  if (!selected.value.length) { ElMessage.warning('请选择记录'); return }
  await ElMessageBox.confirm(`确认删除选中的 ${selected.value.length} 条日志？`, '提示', { type: 'warning' })
  await removeLogininfors(selected.value)
  ElMessage.success('删除成功'); load()
}
async function handleClean() {
  await ElMessageBox.confirm('确认清空全部登录日志？此操作不可逆。', '提示', { type: 'warning' })
  await cleanLogininfors()
  ElMessage.success('清空成功'); load()
}
const unlockRef = reactive({ visible: false, userName: '' })
async function submitUnlock() {
  if (!unlockRef.userName) { ElMessage.warning('请输入用户名'); return }
  await unlockLogininfor(unlockRef.userName)
  ElMessage.success('解锁成功'); unlockRef.visible = false
}

onMounted(() => load())
</script>

<template>
  <div class="page">
    <el-form :inline="true" @submit.prevent="search">
      <el-form-item label="用户名"><el-input v-model="query.userName" clearable /></el-form-item>
      <el-form-item label="IP"><el-input v-model="query.ipaddr" clearable /></el-form-item>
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
      <el-button v-permission="'monitor:logininfor:remove'" type="danger" :disabled="!selected.length" @click="handleDelete">删除选中</el-button>
      <el-button v-permission="'monitor:logininfor:remove'" type="warning" @click="handleClean">清空</el-button>
      <el-button v-permission="'monitor:logininfor:unlock'" type="primary" @click="unlockRef.visible = true">解锁用户</el-button>
    </el-row>

    <el-table v-loading="loading" :data="rows" @selection-change="handleSelectionChange">
      <el-table-column type="selection" width="50" />
      <el-table-column prop="userName" label="用户名" min-width="120" />
      <el-table-column prop="ipaddr" label="IP" width="140" />
      <el-table-column prop="loginLocation" label="登录地点" min-width="140" />
      <el-table-column prop="browser" label="浏览器" min-width="120" />
      <el-table-column prop="os" label="操作系统" min-width="140" />
      <el-table-column label="状态" width="80">
        <template #default="{ row }">
          <el-tag :type="row.status === 0 ? 'success' : 'danger'">{{ row.status === 0 ? '成功' : '失败' }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="msg" label="消息" min-width="120" show-overflow-tooltip />
      <el-table-column prop="loginTime" label="登录时间" min-width="180" />
    </el-table>

    <el-pagination class="pager" background layout="total, sizes, prev, pager, next, jumper"
      :total="total" :current-page="query.pageNum" :page-size="query.pageSize"
      @size-change="(s: number) => onPageChange(1, s)" @current-change="(p: number) => onPageChange(p, query.pageSize)" />

    <el-dialog v-model="unlockRef.visible" title="解锁用户" width="420px">
      <el-form label-width="80px">
        <el-form-item label="用户名"><el-input v-model="unlockRef.userName" placeholder="输入需解锁的用户名" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="unlockRef.visible = false">取消</el-button>
        <el-button type="primary" @click="submitUnlock">确定</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.page { padding: 16px; }
.toolbar { margin-bottom: 12px; }
.pager { margin-top: 12px; justify-content: flex-end; }
</style>
