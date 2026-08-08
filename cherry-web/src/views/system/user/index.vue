<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import {
  addUser, authUserRole, changeUserStatus, getUserAuthRole, listUsers, refreshUserPerms, removeUsers, resetUserPwd, updateUser
} from '@/api/system/user'
import { deptTreeselect } from '@/api/system/dept'
import { resolveApiErrorDetail, toApiError } from '@/api/request'
import type { SysRoleVo, SysUserVo, TreeSelectVo, UserBody, UserQuery } from '@/api/types'
import { useTable } from '@/utils/useTable'
import { useDict } from '@/utils/dict'
import { hasPerm } from '@/utils/permission'
import { useFieldErrors } from '@/utils/fieldErrors'

const { label, dicts } = useDict('sys_user_sex', 'sys_normal_disable')

const { loading, rows, total, query, load, search, reset, onPageChange } = useTable<UserQuery, SysUserVo>(
  (params: UserQuery) => listUsers(params),
  { pageNum: 1, pageSize: 10, userName: '', phone: '', status: undefined } as UserQuery
)

// 部门树：表单 tree-select + 列表 dept 名称回显
const deptOptions = ref<TreeSelectVo[]>([])
const deptMap = new Map<number, string>()
function flattenDept(list: TreeSelectVo[]) {
  for (const n of list) {
    deptMap.set(n.id, n.label)
    if (n.children?.length) flattenDept(n.children)
  }
}

// ---------------- 用户 CRUD ----------------
const dialog = reactive({ visible: false, title: '' })
const formRef = ref<FormInstance>()
const submitting = ref(false)
// §8/§10.5 字段级校验错误回显：后端 400 VALIDATION_FAILED -> ProblemDetail.errors 按 field 回显到 el-form-item :error
const { fieldErrors, setFieldErrors, clearFieldErrors } = useFieldErrors()
const form = reactive<UserBody>({ deptId: undefined, userName: '', nickName: '', email: '', phone: '', sex: 0, password: '', status: 0, remark: '' })
const rules: FormRules = {
  userName: [{ required: true, message: '请输入用户名称', trigger: 'blur' }],
  nickName: [{ required: true, message: '请输入用户昵称', trigger: 'blur' }],
  password: [{ required: true, message: '请输入密码', trigger: 'blur' }],
  email: [{ type: 'email', message: '请输入正确邮箱', trigger: 'blur' }]
}

function openAdd() {
  Object.assign(form, { id: undefined, deptId: undefined, userName: '', nickName: '', email: '', phone: '', sex: 0, password: '', status: 0, remark: '' })
  clearFieldErrors()
  dialog.title = '新增用户'; dialog.visible = true
}
function openEdit(row: SysUserVo) {
  Object.assign(form, { id: row.id, deptId: row.deptId ?? undefined, userName: row.userName, nickName: row.nickName ?? '', email: row.email ?? '', phone: row.phone ?? '', sex: row.sex ?? 0, password: '', status: row.status, remark: row.remark ?? '' })
  clearFieldErrors()
  dialog.title = '修改用户'; dialog.visible = true
}
async function submit() {
  if (!await formRef.value?.validate?.()) return
  submitting.value = true
  try {
    if (form.id) {
      const { id, deptId, userName, nickName, email, phone, sex, remark } = form
      await updateUser({ id, deptId, userName, nickName, email, phone, sex, remark })
    } else {
      await addUser(form)
    }
    ElMessage.success(form.id ? '修改成功' : '新增成功')
    dialog.visible = false; load()
  } catch (e) {
    // §8/§10.5：后端校验失败（400 VALIDATION_FAILED）回显字段级 errors；其余错误弹 detail 文案
    const apiErr = toApiError(e)
    setFieldErrors(apiErr.errors)
    ElMessage.error(resolveApiErrorDetail(apiErr))
  } finally { submitting.value = false }
}
async function handleDelete(row: SysUserVo) {
  await ElMessageBox.confirm(`确认删除用户「${row.userName}」？`, '提示', { type: 'warning' })
  await removeUsers([row.id])
  ElMessage.success('删除成功'); load()
}
async function handleStatusChange(row: SysUserVo) {
  try { await changeUserStatus({ userId: row.id, status: row.status }) }
  catch { row.status = row.status === 0 ? 1 : 0; return }
  ElMessage.success('状态更新成功')
}
function handleDialogClosed() {
  formRef.value?.resetFields()
  clearFieldErrors()
}

// ---------------- 角色分配 ----------------
const roleDialog = reactive({ visible: false, userId: 0, userName: '' })
const roleOptions = ref<SysRoleVo[]>([])
const checkedRoles = ref<number[]>([])
const roleSubmitting = ref(false)
async function openAuthRole(row: SysUserVo) {
  roleDialog.userId = row.id; roleDialog.userName = row.userName; roleDialog.visible = true
  const detail = await getUserAuthRole(row.id)
  roleOptions.value = detail.roles
  checkedRoles.value = detail.roleIds
}
async function submitAuthRole() {
  roleSubmitting.value = true
  try {
    await authUserRole({ userId: roleDialog.userId, roleIds: checkedRoles.value })
    ElMessage.success('角色分配成功'); roleDialog.visible = false
  } finally { roleSubmitting.value = false }
}

// ---------------- 重置密码 ----------------
const pwdDialog = reactive({ visible: false, userId: 0, userName: '' })
const pwdForm = reactive({ password: '' })
const pwdSubmitting = ref(false)
function openResetPwd(row: SysUserVo) {
  pwdDialog.userId = row.id; pwdDialog.userName = row.userName; pwdForm.password = ''; pwdDialog.visible = true
}
async function submitResetPwd() {
  if (!pwdForm.password) { ElMessage.warning('请输入新密码'); return }
  pwdSubmitting.value = true
  try {
    await resetUserPwd({ userId: pwdDialog.userId, password: pwdForm.password })
    ElMessage.success('重置成功'); pwdDialog.visible = false
  } finally { pwdSubmitting.value = false }
}

// ---------------- 刷新权限 ----------------
async function handleRefreshPerms(row: SysUserVo) {
  await ElMessageBox.confirm(`确认强制用户「${row.userName}」所有设备重新登录？`, '刷新权限', { type: 'warning' })
  await refreshUserPerms(row.id)
  ElMessage.success('已强制下线')
}

const sexOptions = computed(() => dicts['sys_user_sex'] ?? [])
onMounted(async () => {
  deptOptions.value = await deptTreeselect()
  flattenDept(deptOptions.value)
  await load()
})
</script>

<template>
  <div class="page">
    <el-form :inline="true" @submit.prevent="search">
      <el-form-item label="用户名称"><el-input v-model="query.userName" clearable /></el-form-item>
      <el-form-item label="手机号"><el-input v-model="query.phone" clearable /></el-form-item>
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
      <el-button v-permission="'system:user:add'" type="primary" @click="openAdd">新增</el-button>
    </el-row>

    <el-table v-loading="loading" :data="rows">
      <el-table-column prop="userName" label="用户名称" min-width="120" />
      <el-table-column prop="nickName" label="昵称" min-width="120" />
      <el-table-column label="部门" min-width="120">
        <template #default="{ row }">{{ deptMap.get(row.deptId) ?? '-' }}</template>
      </el-table-column>
      <el-table-column prop="phone" label="手机号" min-width="130" />
      <el-table-column label="性别" width="80">
        <template #default="{ row }">{{ label('sys_user_sex', row.sex) }}</template>
      </el-table-column>
      <el-table-column label="状态" width="100">
        <template #default="{ row }">
          <el-switch :model-value="row.status === 0" :disabled="!hasPerm('system:user:changeStatus')"
            @change="() => { row.status = row.status === 0 ? 1 : 0; handleStatusChange(row as SysUserVo) }" />
        </template>
      </el-table-column>
      <el-table-column prop="createTime" label="创建时间" min-width="180" />
      <el-table-column label="操作" width="340" fixed="right">
        <template #default="{ row }">
          <el-button v-permission="'system:user:edit'" link type="primary" @click="openEdit(row as SysUserVo)">修改</el-button>
          <el-button v-permission="'system:user:edit'" link type="primary" @click="openAuthRole(row as SysUserVo)">分配角色</el-button>
          <el-button v-permission="'system:user:resetPwd'" link type="primary" @click="openResetPwd(row as SysUserVo)">重置密码</el-button>
          <el-button v-permission="'system:user:edit'" link type="primary" @click="handleRefreshPerms(row as SysUserVo)">刷新权限</el-button>
          <el-button v-permission="'system:user:remove'" link type="danger" @click="handleDelete(row as SysUserVo)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-pagination class="pager" background layout="total, sizes, prev, pager, next, jumper"
      :total="total" :current-page="query.pageNum" :page-size="query.pageSize"
      @size-change="(s: number) => onPageChange(1, s)" @current-change="(p: number) => onPageChange(p, query.pageSize)" />

    <!-- 用户 CRUD -->
    <el-dialog v-model="dialog.visible" :title="dialog.title" width="620px" @closed="handleDialogClosed">
      <el-form ref="formRef" :model="form" :rules="rules" label-width="100px">
        <el-form-item v-if="form.id" label="用户名称" prop="userName" :error="fieldErrors.userName">
          <el-input v-model="form.userName" disabled />
        </el-form-item>
        <el-form-item v-else label="用户名称" prop="userName" :error="fieldErrors.userName">
          <el-input v-model="form.userName" />
        </el-form-item>
        <el-form-item label="用户昵称" prop="nickName" :error="fieldErrors.nickName"><el-input v-model="form.nickName" /></el-form-item>
        <el-form-item label="归属部门" prop="deptId" :error="fieldErrors.deptId">
          <el-tree-select v-model="form.deptId" :data="deptOptions" node-key="id" check-strictly :render-after-expand="false"
            :props="{ label: 'label', children: 'children' }" placeholder="选择部门" style="width: 100%" />
        </el-form-item>
        <el-form-item label="手机号" prop="phone" :error="fieldErrors.phone"><el-input v-model="form.phone" /></el-form-item>
        <el-form-item label="邮箱" prop="email" :error="fieldErrors.email"><el-input v-model="form.email" /></el-form-item>
        <el-form-item label="性别" prop="sex" :error="fieldErrors.sex">
          <el-select v-model="form.sex">
            <el-option v-for="d in sexOptions" :key="d.dictValue" :label="d.dictLabel" :value="Number(d.dictValue)" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="!form.id" label="密码" prop="password" :error="fieldErrors.password"><el-input v-model="form.password" type="password" show-password /></el-form-item>
        <el-form-item label="状态" prop="status" :error="fieldErrors.status">
          <el-radio-group v-model="form.status"><el-radio :value="0">正常</el-radio><el-radio :value="1">停用</el-radio></el-radio-group>
        </el-form-item>
        <el-form-item label="备注" prop="remark" :error="fieldErrors.remark"><el-input v-model="form.remark" type="textarea" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submit">确定</el-button>
      </template>
    </el-dialog>

    <!-- 角色分配 -->
    <el-dialog v-model="roleDialog.visible" :title="`分配角色 - ${roleDialog.userName}`" width="480px">
      <el-checkbox-group v-model="checkedRoles">
        <div v-for="r in roleOptions" :key="r.id" class="role-item">
          <el-checkbox :value="r.id" :disabled="r.status === 1">{{ r.roleName }}（{{ r.roleKey }}）</el-checkbox>
        </div>
      </el-checkbox-group>
      <template #footer>
        <el-button @click="roleDialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="roleSubmitting" @click="submitAuthRole">确定</el-button>
      </template>
    </el-dialog>

    <!-- 重置密码 -->
    <el-dialog v-model="pwdDialog.visible" :title="`重置密码 - ${pwdDialog.userName}`" width="420px">
      <el-form label-width="80px">
        <el-form-item label="新密码"><el-input v-model="pwdForm.password" type="password" show-password /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="pwdDialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="pwdSubmitting" @click="submitResetPwd">确定</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.page { padding: 16px; }
.toolbar { margin-bottom: 12px; }
.pager { margin-top: 12px; justify-content: flex-end; }
.role-item { padding: 4px 0; }
</style>
