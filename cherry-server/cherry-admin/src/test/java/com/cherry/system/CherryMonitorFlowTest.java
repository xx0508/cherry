package com.cherry.system;

import com.cherry.framework.api.UserSessionPort;
import com.cherry.system.controller.AuthController;
import org.awaitility.Awaitility;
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

import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * P4 操作/登录审计日志 + 监控查询测试（§3 framework-log / §5.2 / §8 / §16）。
 *
 * <p>{@code OperLogAspect}(@Around @Log) 经 {@code DomainEventPublisher} 发 {@code OperLogEvent}，
 * {@code OperLogEventListener}(@Async) 异步落库 {@code sys_oper_log}；{@code AuthController} 发 {@code LogininforEvent}，
 * {@code LogininforEventListener}(@Async) 异步落库 {@code sys_logininfor}。listener 从事件重建上下文（§16 不依赖隐式传播）。
 *
 * <p>断言（admin 超管短路 @pms）：
 * <ul>
 *   <li>登录 -> {@code sys_logininfor} 落库（@Async，Awaitility 等待行出现）+ {@code /monitor/logininfor/list} 可查。</li>
 *   <li>{@code @Log} CRUD -> {@code sys_oper_log} 落库（@Async，Awaitility）+ {@code /monitor/operlog/list} 可查且 title 正确。</li>
 *   <li>{@code /monitor/operlog} delete 命中行 + clean 清空本租户；{@code /monitor/logininfor/unlock} 端点 200。</li>
 * </ul>
 *
 * <p>鲁棒性：每方法用唯一 {@code dict_type}（{@code oper_param} JSON 含之）作 oper_log 行标记，
 * {@code oper_param LIKE '%<type>%'} 隔离本方法 oper_log，免疫跨方法/@Async 落库竞争（delete/clean 自身 @Log 产
 * {@code title="操作日志"} 行、不含本标记，不干扰断言）。
 * dev profile + 真实 MySQL（V3__log.sql）+ caffeine 缓存。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("dev")
@EnabledIfSystemProperty(named = "cherry.test.realmysql", matches = "true")
class CherryMonitorFlowTest {

    private static final String ADMIN = "admin";
    private static final long ADMIN_ID = 2L;

    @LocalServerPort
    int port;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    UserSessionPort userSessionPort;

    private RestClient client;
    private String dictType;   // 每方法唯一：p4mon<nano>

    @BeforeEach
    void setUp() {
        client = RestClient.builder().baseUrl("http://localhost:" + port).build();
        dictType = "p4mon" + System.nanoTime();
        cleanup();
    }

    @AfterEach
    void tearDown() {
        userSessionPort.kickUser(ADMIN_ID);
        cleanup();
    }

    @Test
    void login_records_logininfor_and_queryable() {
        long before = logininforCount(ADMIN);
        String token = login();
        assertThat(token).as("admin 登录签发").isNotBlank();

        // @Async listener 异步落库：等 sys_logininfor 新增一行（§16 listener 从事件重建上下文）
        Awaitility.await().atMost(Duration.ofSeconds(5))
                .until(() -> logininforCount(ADMIN) > before);

        // 监控查询端点可查（§8）
        Map<String, Object> list = get(token, "/monitor/logininfor/list?pageSize=100");
        assertThat(code(list)).as("登录日志列表 200").isEqualTo(200);
        assertThat(((Number) list.get("total")).longValue()).as("登录日志列表非空").isGreaterThan(0);
    }

    @SuppressWarnings("unchecked")
    @Test
    void crud_records_oper_log_and_queryable() {
        String token = login();

        // @Log(INSERT) CRUD：新增字典类型触发 OperLogAspect -> OperLogEvent -> @Async 落库 sys_oper_log
        Map<String, Object> add = post(token, "/system/dict/type", Map.of(
                "dictName", "P4监控测试", "dictType", dictType, "status", 0));
        assertThat(code(add)).as("字典类型新增 200").isEqualTo(200);

        // 等本方法 oper_log 落库（按 oper_param 含唯一 dict_type 定位，免疫 @Async 时序）
        Awaitility.await().atMost(Duration.ofSeconds(5))
                .until(() -> operLogByMarker() >= 1);

        // 监控查询端点可查且 title 正确（§8；@Log.value="字典管理"）
        Map<String, Object> list = get(token, "/monitor/operlog/list?pageSize=100");
        assertThat(code(list)).as("操作日志列表 200").isEqualTo(200);
        List<Map<String, Object>> rows = (List<Map<String, Object>>) list.get("rows");
        assertThat(rows).as("操作日志列表非空").isNotEmpty();
        assertThat(rows).as("列表含本次字典新增操作日志（title=字典管理）")
                .anyMatch(r -> "字典管理".equals(r.get("title")));
    }

    /** §11 #5 oper_log 审计字段不变量（§16）：@Log 落库行 create_by=真实操作者（admin）、
     *  tenant_id=操作者租户（非 SYSTEM 哨兵/NONE）。验证 OperLogEventListener 从事件重建上下文生效。 */
    @Test
    void oper_log_carries_operator_audit_fields() {
        String token = login();
        post(token, "/system/dict/type", Map.of(
                "dictName", "P4审计字段", "dictType", dictType, "status", 0));

        // 等本方法 oper_log 落库（@Async listener）
        Awaitility.await().atMost(Duration.ofSeconds(5))
                .until(() -> operLogByMarker() >= 1);

        // 直查 DB 审计字段（不经 API，绕过任何响应装配掩盖）
        Map<String, Object> row = jdbc.queryForMap(
                "SELECT create_by, tenant_id FROM sys_oper_log WHERE tenant_id = 1 AND oper_param LIKE ? LIMIT 1",
                "%" + dictType + "%");
        assertThat(((Number) row.get("create_by")).longValue())
                .as("oper_log.create_by=真实操作者 admin（非 SYSTEM 哨兵，§16）")
                .isEqualTo(ADMIN_ID);
        assertThat(((Number) row.get("tenant_id")).longValue())
                .as("oper_log.tenant_id=操作者租户（非 NONE 哨兵，§16）")
                .isEqualTo(1L);
    }

    @SuppressWarnings("unchecked")
    @Test
    void operlog_delete_and_clean() {
        String token = login();
        // 先造一条本方法 oper_log（@Log CRUD）
        post(token, "/system/dict/type", Map.of(
                "dictName", "P4监控清理", "dictType", dictType, "status", 0));
        Awaitility.await().atMost(Duration.ofSeconds(5))
                .until(() -> operLogByMarker() >= 1);

        // 取一行 operId 删除（命中的是本租户行，admin 短路 perms）
        Map<String, Object> list = get(token, "/monitor/operlog/list?pageSize=100");
        List<Map<String, Object>> rows = (List<Map<String, Object>>) list.get("rows");
        assertThat(rows).isNotEmpty();
        Long operId = ((Number) rows.get(0).get("operId")).longValue();

        Map<String, Object> del = delete(token, "/monitor/operlog/" + operId);
        assertThat(code(del)).as("操作日志删除 200").isEqualTo(200);

        // 删除后该 operId 不再出现在列表
        Map<String, Object> list2 = get(token, "/monitor/operlog/list?pageSize=100");
        List<Map<String, Object>> rows2 = (List<Map<String, Object>>) list2.get("rows");
        assertThat(rows2).as("删除后该行已消失")
                .noneMatch(r -> operId.equals(((Number) r.get("operId")).longValue()));

        // clean 清空本租户全部 oper_log（sync 物理删除）
        Map<String, Object> clean = delete(token, "/monitor/operlog/clean");
        assertThat(code(clean)).as("操作日志清空 200").isEqualTo(200);

        // 本方法 oper_log 已被 clean 抹除（delete/clean 自身 @Log 产 title="操作日志"、不含本标记，不干扰）
        Awaitility.await().atMost(Duration.ofSeconds(5))
                .until(() -> operLogByMarker() == 0);
    }

    @Test
    void logininfor_unlock_endpoint_ok() {
        String token = login();
        // reset-fail 解锁端点（§8，清登录失败计数；admin 无失败计数亦 200）
        Map<String, Object> resp = delete(token, "/monitor/logininfor/unlock?userName=" + ADMIN);
        assertThat(code(resp)).as("解锁端点 200").isEqualTo(200);
    }

    // ---------------- helpers ----------------

    private String login() {
        ResponseEntity<Map> resp = postRaw("/auth/login",
                new AuthController.LoginRequest(null, ADMIN, "admin123", null, null));
        assertThat(resp.getStatusCode())
                .as("login 期望 200 实得 " + resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        return (String) resp.getBody().get("accessToken");
    }

    /** 本方法 oper_log 行数（按 oper_param 含唯一 dict_type 定位，隔离跨方法/@Async 竞争）。 */
    private long operLogByMarker() {
        Long c = jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_oper_log WHERE tenant_id = 1 AND oper_param LIKE ?",
                Long.class, "%" + dictType + "%");
        return c != null ? c : 0;
    }

    private long logininforCount(String userName) {
        Long c = jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_logininfor WHERE user_name = ? AND tenant_id = 1", Long.class, userName);
        return c != null ? c : 0;
    }

    @SuppressWarnings("rawtypes")
    private ResponseEntity<Map> postRaw(String path, Object body) {
        try {
            return client.post().uri(path).body(body == null ? "" : body).retrieve().toEntity(Map.class);
        } catch (RestClientResponseException e) {
            return ResponseEntity.status(e.getStatusCode()).build();
        }
    }

    private Map<String, Object> get(String token, String path) {
        return reqRaw("GET", path, null, token);
    }

    private Map<String, Object> post(String token, String path, Object body) {
        return reqRaw("POST", path, body, token);
    }

    private Map<String, Object> delete(String token, String path) {
        return reqRaw("DELETE", path, null, token);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private Map<String, Object> reqRaw(String method, String path, Object body, String token) {
        try {
            RestClient.RequestHeadersSpec<?> spec = switch (method) {
                case "GET" -> client.get().uri(path);
                case "POST" -> client.post().uri(path).body(body == null ? "" : body);
                case "DELETE" -> client.delete().uri(path);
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

    private void cleanup() {
        // 清前次遗留的 p4mon* 字典（防唯一约束 (tenant_id,dict_type,deleted) 冲突）
        jdbc.update("DELETE FROM sys_dict_data WHERE dict_type LIKE 'p4mon%'");
        jdbc.update("DELETE FROM sys_dict_type WHERE dict_type LIKE 'p4mon%'");
    }
}
