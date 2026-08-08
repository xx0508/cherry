export default {
  app: {
    title: 'Cherry 企业脚手架'
  },
  login: {
    title: '登录',
    tenantCode: '租户编码',
    username: '用户名',
    password: '密码',
    captcha: '验证码',
    captchaPlaceholder: '验证码',
    submit: '登录',
    loading: '登录中...',
    failed: '用户名或密码错误'
  },
  navbar: {
    logout: '退出登录',
    profile: '个人中心'
  },
  route: {
    dashboard: '首页'
  },
  error: {
    unauthorized: '未授权，请重新登录',
    notFound: '页面不存在',
    backHome: '返回首页',
    networkError: '网络错误，请检查连接'
  },
  // §10.5 错误码兜底字典：后端 ProblemDetail.detail 缺失时（filter 级 {code,msg} 响应/网络错误），
  // 按业务码（=HTTP 码，对齐 ResultCode）查此字典。键即 ResultCode.code。
  apiError: {
    400: '请求参数错误',
    401: '未认证或登录已过期',
    403: '无权限访问',
    404: '资源不存在',
    409: '请求冲突',
    422: '业务规则违反',
    429: '请求过于频繁，请稍后重试',
    500: '服务器内部错误'
  },
  // §10.5 字段级校验 i18n：后端 FieldErrorInfo.code 为 Spring FieldError.getCode()
  // （如 NotBlank.userDto.userName，含字段名前缀）。前端先查全码、再查前缀（如 NotBlank）回退。
  validation: {
    NotBlank: '不能为空',
    NotNull: '不能为空',
    NotEmpty: '不能为空',
    Size: '长度不合法',
    Length: '长度不合法',
    Email: '邮箱格式不正确',
    Pattern: '格式不正确',
    Min: '不能小于最小值',
    Max: '不能大于最大值',
    Range: '取值范围不合法'
  }
}
