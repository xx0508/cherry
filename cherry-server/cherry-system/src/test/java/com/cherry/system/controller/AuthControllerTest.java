package com.cherry.system.controller;

import com.cherry.framework.api.CurrentUserProvider;
import com.cherry.framework.api.DomainEventPublisher;
import com.cherry.framework.api.UserSessionPort;
import com.cherry.framework.log.LogininforEvent;
import com.cherry.framework.security.CherrySecurityProperties;
import com.cherry.framework.security.captcha.CaptchaService;
import com.cherry.framework.security.login.LoginAttemptService;
import com.cherry.system.domain.SysTenant;
import com.cherry.system.domain.SysUser;
import com.cherry.system.service.PasswordPolicyService;
import com.cherry.system.service.SysMenuService;
import com.cherry.system.service.SysTenantService;
import com.cherry.system.service.SysUserService;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * §11 #2 等时化 dummy BCrypt 结构单测（§6.3）。纯 Mockito（无 Spring/DB），属 unit tier（CI 直跑）。
 *
 * <p>登录候选用户不存在时仍跑等 cost BCrypt 比对（dummyHash），消除「用户存在性」时序侧信道。
 * 本测验证 {@link AuthController} 构造期生成 dummyHash、user==null 时 {@code matches(password, dummyHash)}
 * 触发、user!=null 时不触发（等时化仅补 null 候选，非无脑跑）。
 */
class AuthControllerTest {

    /** user==null -> dummy BCrypt 触发 + 401（核心结构断言）。 */
    @Test
    void login_userNotFound_runs_dummy_bcrypt_and_401() {
        PasswordEncoder encoder = mock(PasswordEncoder.class);
        // 构造期 encode("dummy-never-match") 生成 dummyHash；预置桩使构造拿到可断言的固定值
        when(encoder.encode("dummy-never-match")).thenReturn("$dummy$hash");

        SysTenantService tenantService = mock(SysTenantService.class);
        SysTenant tenant = new SysTenant();
        tenant.setId(1L);
        when(tenantService.findByCode("default")).thenReturn(tenant);
        when(tenantService.isUsable(tenant)).thenReturn(true);

        SysUserService userService = mock(SysUserService.class);
        when(userService.loadForLogin(1L, "ghost")).thenReturn(null);   // 用户不存在

        LoginAttemptService loginAttemptService = mock(LoginAttemptService.class);
        DomainEventPublisher eventPublisher = mock(DomainEventPublisher.class);

        AuthController controller = new AuthController(
                tenantService, userService, mock(SysMenuService.class), mock(UserSessionPort.class),
                mock(CurrentUserProvider.class), eventPublisher, mock(CherrySecurityProperties.class),
                mock(CaptchaService.class), loginAttemptService, encoder, mock(PasswordPolicyService.class));

        ResponseEntity<AuthController.LoginResponse> resp = controller.login(
                new AuthController.LoginRequest(null, "ghost", "whatever", null, null));

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        verify(encoder).encode("dummy-never-match");          // 构造期生成 dummyHash
        verify(encoder).matches("whatever", "$dummy$hash");   // user==null 走 dummy 等时化比对
        verify(userService).loadForLogin(1L, "ghost");
        verify(loginAttemptService).recordFailure(1L, "ghost");
        verify(eventPublisher).publish(any(LogininforEvent.class));
    }

    /** user!=null 且密码错 -> 跑真实 BCrypt 比对、dummy 路径不触发（等时化仅补 null 候选，非无脑跑）。 */
    @Test
    void login_userExists_wrongPassword_runs_real_bcrypt_not_dummy_and_401() {
        PasswordEncoder encoder = mock(PasswordEncoder.class);
        when(encoder.encode("dummy-never-match")).thenReturn("$dummy$hash");

        SysTenantService tenantService = mock(SysTenantService.class);
        SysTenant tenant = new SysTenant();
        tenant.setId(1L);
        when(tenantService.findByCode("default")).thenReturn(tenant);
        when(tenantService.isUsable(tenant)).thenReturn(true);

        SysUser user = new SysUser();
        user.setId(2L);
        user.setPassword("$real$hash");

        SysUserService userService = mock(SysUserService.class);
        when(userService.loadForLogin(1L, "alice")).thenReturn(user);
        when(encoder.matches("wrong", "$real$hash")).thenReturn(false);

        AuthController controller = new AuthController(
                tenantService, userService, mock(SysMenuService.class), mock(UserSessionPort.class),
                mock(CurrentUserProvider.class), mock(DomainEventPublisher.class), mock(CherrySecurityProperties.class),
                mock(CaptchaService.class), mock(LoginAttemptService.class), encoder, mock(PasswordPolicyService.class));

        ResponseEntity<AuthController.LoginResponse> resp = controller.login(
                new AuthController.LoginRequest(null, "alice", "wrong", null, null));

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        verify(encoder).matches("wrong", "$real$hash");                 // 真实比对
        verify(encoder, never()).matches(anyString(), eq("$dummy$hash"));   // dummy 不触发
    }
}
