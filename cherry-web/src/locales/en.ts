export default {
  app: {
    title: 'Cherry Scaffold'
  },
  login: {
    title: 'Sign in',
    tenantCode: 'Tenant',
    username: 'Username',
    password: 'Password',
    captcha: 'Captcha',
    captchaPlaceholder: 'Captcha',
    submit: 'Sign in',
    loading: 'Signing in...',
    failed: 'Invalid username or password'
  },
  navbar: {
    logout: 'Log out',
    profile: 'Profile'
  },
  route: {
    dashboard: 'Home'
  },
  error: {
    unauthorized: 'Unauthorized, please sign in again',
    notFound: 'Page not found',
    backHome: 'Back home',
    networkError: 'Network error, check your connection'
  },
  // §10.5 error-code fallback dictionary: when backend ProblemDetail.detail is absent
  // (filter-level {code,msg} response / network error), look up by business code (=HTTP status, aligns ResultCode).
  apiError: {
    400: 'Bad request parameters',
    401: 'Unauthorized: authentication required or session expired',
    403: 'Access denied',
    404: 'Resource not found',
    409: 'Request conflict',
    422: 'Business rule violation',
    429: 'Too many requests, please retry later',
    500: 'Internal server error'
  },
  // §10.5 field-level validation i18n: backend FieldErrorInfo.code is Spring FieldError.getCode()
  // (e.g. NotBlank.userDto.userName, with field-name prefix). Frontend looks up full code, then prefix fallback (e.g. NotBlank).
  validation: {
    NotBlank: 'must not be blank',
    NotNull: 'must not be null',
    NotEmpty: 'must not be empty',
    Size: 'size must be valid',
    Length: 'length must be valid',
    Email: 'must be a valid email address',
    Pattern: 'format is invalid',
    Min: 'must not be less than the minimum',
    Max: 'must not be greater than the maximum',
    Range: 'must be within the valid range'
  }
}
