package com.cherry.system;

import com.cherry.framework.api.UserSessionPort;
import com.cherry.system.controller.AuthController;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * P3b 租户 onboarding 流程测试（§5.3/§13 P3 检查点）。
 *
 * <p>断言：
 * <ul>
 *   <li>超管 POST /system/tenant onboarding（建租户 + tenant_admin 角色 + admin 用户 + 菜单分配）-> 200。</li>
 *   <li>新租户 admin 可登录（tenantCode 解析 + BCrypt + 签发）。</li>
 *   <li>租户管理员 <b>不</b>具 {@code system:tenant:*} 权限（onboarding 剔除租户管理菜单保隔离，§5.3）：
 *       GET /system/tenant/list -> 403；userInfo.perms 无 system:tenant:* 前缀。</li>
 * </ul>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("dev")
@EnabledIfSystemProperty(named = "cherry.test.realmysql", matches = "true")
class CherryTenantOnboardingFlowTest {

    private static final String TENANT_CODE = "p3b_tenant_test";
    private static final String TENANT_ADMIN_PASSWORD = "tenant123";
    private static final long PLATFORM_ADMIN_ID = 2L;

    @LocalServerPort
    int port;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    UserSessionPort userSessionPort;

    private RestClient client;

    @BeforeEach
    void setUp() {
        client = RestClient.builder().baseUrl("http://localhost:" + port).build();
        cleanup();
    }

    @AfterEach
    void tearDown() {
        cleanup();
    }

    @SuppressWarnings("unchecked")
    @Test
    void onboard_then_login_as_tenant_admin_lacks_tenant_mgmt_perm() {
        // (1) 超管 onboarding
        String platformToken = login("default", "admin", "admin123");
        Map<String, Object> onboard = post(platformToken, "/system/tenant", Map.of(
                "tenantCode", TENANT_CODE, "tenantName", "P3b测试租户",
                "status", 0, "adminPassword", TENANT_ADMIN_PASSWORD));
        assertThat(code(onboard)).as("onboarding 200").isEqualTo(200);
        Long tenantId = ((Number) onboard.get("data")).longValue();
        assertThat(tenantId).as("onboarding 返新租户 id").isNotNull();

        // (2) 新租户 admin 登录
        String tenantToken = login(TENANT_CODE, "admin", TENANT_ADMIN_PASSWORD);
        assertThat(tenantToken).as("租户管理员登录签发").isNotBlank();

        // (3) 租户管理员无 system:tenant:list -> GET /system/tenant/list 403（§5.3 隔离）
        Map<String, Object> forbidden = get(tenantToken, "/system/tenant/list");
        assertThat(code(forbidden)).as("租户管理员访问租户列表 403").isEqualTo(HttpStatus.FORBIDDEN.value());

        // (4) 正向控制：userInfo 200 + perms 无 system:tenant:* 前缀（onboarding 剔除租户管理菜单，§5.3）。
        //     /auth/userInfo 返 UserInfoVo 直出（非 Result 包裹）：{userId,username,tenantId,roles,perms}，无 code 字段。
        Map<String, Object> userInfo = get(tenantToken, "/auth/userInfo");
        Object permsField = userInfo.get("perms");
        assertThat(permsField).as("userInfo 成功返 perms（200，非 ProblemDetail）").isNotNull();
        @SuppressWarnings("unchecked")
        List<String> perms = (List<String>) permsField;
        assertThat(perms).as("perms 非空（租户管理员有授权菜单）").isNotEmpty();
        assertThat(perms).as("perms 无 system:tenant:*").noneMatch(p -> p != null && p.startsWith("system:tenant:"));
    }

    // ---------------- helpers ----------------

    private String login(String tenantCode, String username, String password) {
        ResponseEntity<Map> resp = postRaw("/auth/login",
                new AuthController.LoginRequest(tenantCode, username, password, null, null));
        assertThat(resp.getStatusCode())
                .as("login 期望 200 实得 " + resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        return (String) resp.getBody().get("accessToken");
    }

    private Map<String, Object> get(String token, String path) {
        return reqRaw("GET", path, null, token);
    }

    private Map<String, Object> post(String token, String path, Object body) {
        return reqRaw("POST", path, body, token);
    }

    @SuppressWarnings("rawtypes")
    private ResponseEntity<Map> postRaw(String path, Object body) {
        try {
            return client.post().uri(path).body(body).retrieve().toEntity(Map.class);
        } catch (RestClientResponseException e) {
            return ResponseEntity.status(e.getStatusCode()).build();
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private Map<String, Object> reqRaw(String method, String path, Object body, String token) {
        try {
            RestClient.RequestHeadersSpec<?> spec = switch (method) {
                case "GET" -> client.get().uri(path);
                case "POST" -> client.post().uri(path).body(body == null ? "" : body);
                default -> throw new IllegalArgumentException(method);
            };
            if (token != null) {
                spec = spec.headers(h -> h.setBearerAuth(token));
            }
            ResponseEntity<Map> resp = spec.retrieve().toEntity(Map.class);
            return resp.getBody() != null ? resp.getBody() : Map.of("code", resp.getStatusCode().value());
        } catch (RestClientResponseException e) {
            return Map.of("code", e.getStatusCode().value(), "msg", e.getStatusText());
        }
    }

    private int code(Map<String, Object> body) {
        return ((Number) body.get("code")).intValue();
    }

    /**
     * 彻底清理 onboarding 残留（幂等、硬删绕 Flex 软删；跨崩溃运行可复跑）。
     * 按 tenant_code 定位租户 -> kick 该租户用户会话 -> 硬删 role_menu/user_role/user/role/tenant。
     */
    private void cleanup() {
        userSessionPort.kickUser(PLATFORM_ADMIN_ID);
        List<Long> tenantIds = jdbc.queryForList(
                "SELECT id FROM sys_tenant WHERE tenant_code = ?", Long.class, TENANT_CODE);
        for (Long tid : tenantIds) {
            List<Long> userIds = jdbc.queryForList(
                    "SELECT id FROM sys_user WHERE tenant_id = ?", Long.class, tid);
            for (Long uid : userIds) {
                userSessionPort.kickUser(uid);   // 撤 sys_token/refresh + Redis auth:token
            }
            jdbc.update("DELETE FROM sys_role_menu WHERE tenant_id = ?", tid);
            jdbc.update("DELETE FROM sys_user_role WHERE tenant_id = ?", tid);
            jdbc.update("DELETE FROM sys_user WHERE tenant_id = ?", tid);
            jdbc.update("DELETE FROM sys_role WHERE tenant_id = ?", tid);
            jdbc.update("DELETE FROM sys_tenant WHERE id = ?", tid);
        }
    }
}
