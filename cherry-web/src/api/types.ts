// 后端 VO 对齐（AuthController / RouterVo / UserInfoVo / CaptchaVo / Result / ProblemDetail，§6.3/§8）
// 注意：/auth/* 端点返回直出对象（不经 Result 包裹）；/system/* 返回 Result<T>（P7 起消费）。
// Instant 字段后端序列化为 ISO-8601 字符串 -> 前端统一 string。

/** 统一成功响应体 Result<T>（恒 code=200；错误走 ProblemDetail） */
export interface Result<T> {
  code: number
  msg: string
  data: T
}

/** 分页响应解包体（后端 PageResult<T>={code,msg,rows,total} -> 拦截器解包为 {rows,total}，§8） */
export interface PageData<T> {
  rows: T[]
  total: number
}

/** 分页查询参数（后端 PageQuery：query-param 绑定，§8） */
export interface PageQuery {
  pageNum: number
  pageSize: number
  orderByColumn?: string
  isAsc?: string
}

// ---- 列表查询参数（§8；与各 API 模块共享，集中定义避免循环引用） ----
export interface ConfigQuery extends PageQuery {
  configName?: string
  configKey?: string
  configType?: number
}
export interface DictTypeQuery extends PageQuery {
  dictName?: string
  dictType?: string
  status?: number
}
export interface DictDataQuery extends PageQuery {
  dictType?: string
  dictLabel?: string
  status?: number
}
export interface TenantQuery extends PageQuery {
  tenantCode?: string
  tenantName?: string
  status?: number
}
export interface RoleQuery extends PageQuery {
  roleName?: string
  roleKey?: string
  status?: number
}
export interface UserQuery extends PageQuery {
  userName?: string
  phone?: string
  status?: number
}
export interface AppQuery extends PageQuery {
  appName?: string
  status?: number
}
export interface OperLogQuery extends PageQuery {
  title?: string
  operName?: string
  businessType?: number
  status?: number
}
export interface LogininforQuery extends PageQuery {
  userName?: string
  ipaddr?: string
  status?: number
}
/** 菜单查询（树形列表、不分页） */
export interface MenuQuery {
  menuName?: string
  status?: number
}
/** 部门查询（树形列表、不分页） */
export interface DeptQuery {
  deptName?: string
  status?: number
}

/** 字段级校验错误（后端 GlobalExceptionHandler.FieldErrorInfo，§8/§10.5；携 code 不携文案、前端按 code 查 i18n 字典） */
export interface FieldErrorInfo {
  field: string
  code?: string
  rejectedValue?: unknown
}

/** RFC 9457 ProblemDetail（后端 GlobalExceptionHandler；含业务 code 属性 + 字段级 errors，§8） */
export interface ProblemDetail {
  type?: string
  title?: string
  status: number
  detail?: string
  instance?: string
  /** 后端 setProperty("code", ...)：业务/ResultCode 码 */
  code?: number
  /** @Valid 校验失败字段错误清单（400 VALIDATION_FAILED，§8/§10.5） */
  errors?: FieldErrorInfo[]
}

/** GET /auth/captcha -> CaptchaVo { captchaId, image(base64 PNG) } */
export interface CaptchaVo {
  captchaId: string
  image: string
}

/** POST /auth/login 请求体（tenantCode 缺省 'default'，后端兜底，§6.3） */
export interface LoginRequest {
  tenantCode: string
  username: string
  password: string
  captchaId?: string
  captcha?: string
}

/** POST /auth/login | /auth/refresh 响应体 LoginResponse */
export interface LoginResponse {
  accessToken: string
  /** ISO-8601 Instant（不透明 token 前端不可解码过期，仅展示用） */
  expiresAt: string
}

/** GET /auth/userInfo -> UserInfoVo */
export interface UserInfoVo {
  userId: number
  username: string
  tenantId: number
  roles: string[]
  perms: string[]
}

/** 路由元信息 MetaVo */
export interface MetaVo {
  title: string
  icon?: string
  noCache: boolean
}

/** GET /auth/getRouters -> RouterVo 树（M 目录 / C 菜单；F 按钮不入树） */
export interface RouterVo {
  name: string
  path: string
  component?: string | null
  children?: RouterVo[]
  meta?: MetaVo
}

// ==================== system VOs（§8） ====================

export interface SysUserVo {
  id: number
  deptId: number | null
  userName: string
  nickName: string | null
  email: string | null
  phone: string | null
  sex: number | null
  status: number
  remark: string | null
  tenantId: number | null
  createTime: string
}
export interface UserBody {
  id?: number
  tenantId?: number
  deptId?: number | null
  userName: string
  nickName?: string
  email?: string
  phone?: string
  sex?: number
  password?: string
  status?: number
  remark?: string
  roleIds?: number[]
}
export interface ResetPwdBody {
  userId: number
  password: string
}
export interface StatusBody {
  userId: number
  status: number
}
export interface AuthRoleBody {
  userId: number
  roleIds: number[]
}
/** 用户-角色分配对话框初始化 VO（GET /system/user/authRole/{userId}，§8） */
export interface UserAuthRoleVo {
  roleIds: number[]
  roles: SysRoleVo[]
}

export interface SysRoleVo {
  id: number
  roleName: string
  roleKey: string
  roleSort: number
  dataScope: number
  menuCheckStrictly: number
  deptCheckStrictly: number
  status: number
  tenantId: number | null
  createTime: string
}
export interface SysRoleDetailVo {
  role: SysRoleVo
  menuIds: number[]
  deptIds: number[]
}
export interface RoleBody {
  id?: number
  roleName: string
  roleKey: string
  roleSort: number
  menuCheckStrictly?: number
  deptCheckStrictly?: number
}
export interface DataScopeBody {
  roleId: number
  dataScope: number
  deptIds: number[]
}
/** 角色-菜单分配请求体（PUT /system/role/authRole，§8） */
export interface RoleMenuAuthBody {
  roleId: number
  menuIds: number[]
}
/** 角色启停请求体（PUT /system/role/changeStatus，§8） */
export interface RoleStatusBody {
  roleId: number
  status: number
}

export interface SysMenuVo {
  id: number
  parentId: number
  menuName: string
  orderNum: number
  path: string | null
  component: string | null
  menuType: string
  visible: number
  status: number
  perms: string | null
  icon: string | null
  isCache: number
  createTime: string
}
export interface MenuBody {
  id?: number
  parentId: number
  menuName: string
  orderNum: number
  path?: string
  component?: string
  menuType: string
  visible?: number
  status?: number
  perms?: string
  icon?: string
  isCache?: number
}

export interface SysDeptVo {
  id: number
  parentId: number
  deptName: string
  orderNum: number
  status: number
  tenantId: number | null
  createTime: string
}
export interface DeptBody {
  id?: number
  parentId: number
  deptName: string
  orderNum: number
  status?: number
}

export interface SysDictTypeVo {
  id: number
  dictName: string
  dictType: string
  status: number
  createTime: string
}
export interface DictTypeBody {
  id?: number
  dictName: string
  dictType: string
  status?: number
}
export interface SysDictDataVo {
  id: number
  dictSort: number
  dictLabel: string
  dictValue: string
  dictType: string
  cssClass: string | null
  listClass: string | null
  isDefault: number
  status: number
  createTime: string
}
export interface DictDataBody {
  id?: number
  dictSort: number
  dictLabel: string
  dictValue: string
  dictType: string
  cssClass?: string
  listClass?: string
  isDefault?: number
  status?: number
}

export interface SysConfigVo {
  id: number
  configName: string
  configKey: string
  configValue: string
  configType: number
  createTime: string
}
export interface ConfigBody {
  id?: number
  configName: string
  configKey: string
  configValue: string
  configType?: number
}

export interface SysTenantVo {
  id: number
  tenantCode: string
  tenantName: string
  status: number
  contact: string | null
  domain: string | null
  expireTime: string | null
  createTime: string
}
export interface TenantBody {
  id?: number
  tenantCode: string
  tenantName: string
  status?: number
  contact?: string
  domain?: string
  /** ISO-8601 Instant UTC（后端 onboarding expireTime，§5.3） */
  expireTime?: string
  /** 仅 onboarding 新增时必填（admin 初始密码，§5.3）；编辑不传 */
  adminPassword?: string
}

export interface SysAppVo {
  id: number
  tenantId: number | null
  appName: string
  appKey: string
  status: number
  rateQps: number | null
  rateDay: number | null
  appSecretKeyVersion: number | null
  createTime: string
}
export interface AppBody {
  id?: number
  tenantId?: number
  appName: string
  status?: number
  rateQps?: number | null
  rateDay?: number | null
}
/** app 创建/重置密钥一次性回显（明文仅此一次，§6.4） */
export interface AppCreatedVo {
  id: number
  appKey: string
  appSecret: string
}
export interface SysApiVo {
  id: number
  apiName: string
  path: string
  method: string
  apiVersion: string
  scope: string
  category: string | null
  status: number
  deprecated: number
  sunset: string | null
  createTime: string
}
export interface AppAuthBody {
  appId: number
  apiIds: number[]
}

/** 通用树选择 {id,label,children}（menu/dept treeselect，§8） */
export interface TreeSelectVo {
  id: number
  label: string
  children?: TreeSelectVo[]
}

// ==================== monitor VOs（§8） ====================

export interface SysOperLogVo {
  operId: number
  title: string | null
  businessType: number | null
  businessId: number | null
  method: string | null
  requestMethod: string | null
  operUrl: string | null
  operIp: string | null
  operLocation: string | null
  operParam: string | null
  jsonResult: string | null
  status: number | null
  errorMsg: string | null
  costTime: number | null
  operTime: string | null
  operName: string | null
  createBy: number | null
  createTime: string | null
  tenantId: number | null
}

export interface SysLogininforVo {
  infoId: number
  userName: string | null
  ipaddr: string | null
  loginLocation: string | null
  browser: string | null
  os: string | null
  status: number | null
  msg: string | null
  loginTime: string | null
  createBy: number | null
  createTime: string | null
  tenantId: number | null
}
