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
 * P3b 字典/参数配置 CRUD + refreshCache 流程测试（§13 P3 检查点）。
 *
 * <p>断言（admin 超管短路 @pms）：
 * <ul>
 *   <li>字典类型新增 + 字典数据新增 + 按 dict_type 参考数据查询（{@code @Cacheable("dict")}）。</li>
 *   <li>{@code refreshCache} 驱逐字典缓存后参考数据查询仍正确（缓存重建）。</li>
 *   <li>参数配置新增 + 按 {@code config_key} 查询（{@code @Cacheable("config")}）+ {@code refreshCache}。</li>
 * </ul>
 * dev profile + 真实 MySQL（V1+V2 Flyway + R__seed_*）+ caffeine 缓存。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("dev")
@EnabledIfSystemProperty(named = "cherry.test.realmysql", matches = "true")
class CherryDictConfigFlowTest {

    private static final String DICT_TYPE = "p3b_dict_test";
    private static final String CONFIG_KEY = "p3b.config.test";
    private static final long ADMIN_ID = 2L;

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
        userSessionPort.kickUser(ADMIN_ID);
        cleanup();
    }

    @SuppressWarnings("unchecked")
    @Test
    void dict_crud_and_refresh_cache() {
        String token = login("admin", "admin123");
        assertThat(token).as("admin 登录签发").isNotBlank();

        // (1) 字典类型新增
        Map<String, Object> typeResp = post(token, "/system/dict/type", Map.of(
                "dictName", "P3b测试字典", "dictType", DICT_TYPE, "status", 0));
        assertThat(code(typeResp)).as("字典类型新增 200").isEqualTo(200);
        Long typeId = ((Number) typeResp.get("data")).longValue();
        assertThat(typeId).as("字典类型新增返 id").isNotNull();

        // (2) 字典数据新增
        Map<String, Object> dataResp = post(token, "/system/dict/data", Map.of(
                "dictSort", 1, "dictLabel", "是", "dictValue", "Y",
                "dictType", DICT_TYPE, "isDefault", 1, "status", 0));
        assertThat(code(dataResp)).as("字典数据新增 200").isEqualTo(200);
        Long dataId = ((Number) dataResp.get("data")).longValue();
        assertThat(dataId).as("字典数据新增返 id").isNotNull();

        // (3) 按 dict_type 参考数据查询（@Cacheable("dict") 首次加载）
        Map<String, Object> first = get(token, "/system/dict/data/type/" + DICT_TYPE);
        assertThat(code(first)).as("参考数据查询 200").isEqualTo(200);
        List<Map<String, Object>> firstData = (List<Map<String, Object>>) first.get("data");
        assertThat(firstData).as("参考数据查询返 1 条").hasSize(1);
        assertThat(firstData.get(0).get("dictValue")).isEqualTo("Y");

        // (4) refreshCache 驱逐缓存 -> 再查缓存重建、仍正确
        Map<String, Object> evict = put(token, "/system/dict/type/refreshCache", null);
        assertThat(code(evict)).as("refreshCache 200").isEqualTo(200);
        Map<String, Object> after = get(token, "/system/dict/data/type/" + DICT_TYPE);
        List<Map<String, Object>> afterData = (List<Map<String, Object>>) after.get("data");
        assertThat(afterData).as("refreshCache 后参考数据查询仍 1 条").hasSize(1);
    }

    @SuppressWarnings("unchecked")
    @Test
    void config_crud_and_get_by_key() {
        String token = login("admin", "admin123");

        // (1) 参数配置新增
        Map<String, Object> add = post(token, "/system/config", Map.of(
                "configName", "P3b测试配置", "configKey", CONFIG_KEY,
                "configValue", "hello", "configType", 1));
        assertThat(code(add)).as("配置新增 200").isEqualTo(200);
        Long id = ((Number) add.get("data")).longValue();
        assertThat(id).as("配置新增返 id").isNotNull();

        // (2) 按 config_key 查询（@Cacheable("config")）
        Map<String, Object> byKey = get(token, "/system/config/configKey/" + CONFIG_KEY);
        assertThat(code(byKey)).as("config_key 查询 200").isEqualTo(200);
        assertThat(byKey.get("data")).isEqualTo("hello");

        // (3) refreshCache 驱逐 -> 再查仍正确
        Map<String, Object> evict = put(token, "/system/config/refreshCache", null);
        assertThat(code(evict)).as("refreshCache 200").isEqualTo(200);
        Map<String, Object> after = get(token, "/system/config/configKey/" + CONFIG_KEY);
        assertThat(after.get("data")).isEqualTo("hello");
    }

    // ---------------- helpers ----------------

    private String login(String username, String password) {
        ResponseEntity<Map> resp = postRaw("/auth/login",
                new AuthController.LoginRequest(null, username, password, null, null));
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

    private Map<String, Object> put(String token, String path, Object body) {
        return reqRaw("PUT", path, body, token);
    }

    @SuppressWarnings("rawtypes")
    private ResponseEntity<Map> postRaw(String path, Object body) {
        try {
            return client.post().uri(path).body(body == null ? "" : body)
                    .retrieve().toEntity(Map.class);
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
                case "PUT" -> client.put().uri(path).body(body == null ? "" : body);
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
        jdbc.update("DELETE FROM sys_dict_data WHERE dict_type = ?", DICT_TYPE);
        jdbc.update("DELETE FROM sys_dict_type WHERE dict_type = ?", DICT_TYPE);
        jdbc.update("DELETE FROM sys_config WHERE config_key = ?", CONFIG_KEY);
    }
}
