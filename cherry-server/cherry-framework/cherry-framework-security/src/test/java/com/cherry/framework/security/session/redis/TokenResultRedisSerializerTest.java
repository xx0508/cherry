package com.cherry.framework.security.session.redis;

import com.cherry.framework.api.Invalid;
import com.cherry.framework.api.LoginUser;
import com.cherry.framework.api.TokenResult;
import com.cherry.framework.api.UserContext;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.serializer.JacksonJsonRedisSerializer;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code TokenResult} Redis L2 序列化 round-trip（§4.2 风险项实测）。
 *
 * <p>验证 Jackson 3（{@code tools.jackson}）+ {@link TokenResultJacksonMixin}（{@code @JsonTypeInfo}+{@code @JsonSubTypes}）
 * 经 spring-data-redis 4.1.0 的 {@link JacksonJsonRedisSerializer} 序列化 {@code LoginUser}/{@code Invalid}：
 * <ul>
 *   <li>{@code Invalid} 不被反序列化为残缺 {@code LoginUser}（否则 {@code validateToken} 的 {@code instanceof Invalid}
 *       失配致撤销绕过，§4.2）。</li>
 *   <li>类型标记为 {@code @type}（非 {@code @class} default typing，RCE 向量，§4.2）。</li>
 *   <li>{@code Instant}/{@code Set} 等 record 字段 round-trip 保真。</li>
 * </ul>
 * 纯 Jackson（无 Spring 上下文）：mixin + ObjectMapper 在 {@code CherryRedisConfiguration} 同口径构造。
 */
class TokenResultRedisSerializerTest {

    /** 与 CherryRedisConfiguration#tokenResultRedisTemplate 同口径构造 serializer */
    private JacksonJsonRedisSerializer<TokenResult> serializer() {
        ObjectMapper mapper = JsonMapper.builder()
                .findAndAddModules()
                .addMixIn(TokenResult.class, TokenResultJacksonMixin.class)
                .build();
        return new JacksonJsonRedisSerializer<>(mapper, TokenResult.class);
    }

    private static UserContext adminContext() {
        return new UserContext(2L, 1L, "admin", 100L, Set.of(100L, 101L),
                UserContext.DATA_SCOPE_ALL, Set.of("admin"), Set.of("system:user", "system:role"), false);
    }

    @Test
    void loginUser_roundTrips_as_LoginUser_with_fields_preserved() {
        var ser = serializer();
        Instant exp = Instant.parse("2026-08-04T12:00:00Z");
        LoginUser lu = new LoginUser(adminContext(), "tok-abc", "rfr-xyz", exp);

        byte[] bytes = ser.serialize(lu);
        TokenResult back = ser.deserialize(bytes);

        assertThat(back).isInstanceOf(LoginUser.class);
        LoginUser r = (LoginUser) back;
        assertThat(r.userContext().userId()).isEqualTo(2L);
        assertThat(r.userContext().tenantId()).isEqualTo(1L);
        assertThat(r.userContext().perms()).containsExactlyInAnyOrder("system:user", "system:role");
        assertThat(r.userContext().roles()).containsExactly("admin");
        assertThat(r.userContext().deptIdSet()).containsExactlyInAnyOrder(100L, 101L);
        assertThat(r.userContext().dataScope()).isEqualTo(UserContext.DATA_SCOPE_ALL);
        assertThat(r.userContext().system()).isFalse();
        assertThat(r.tokenId()).isEqualTo("tok-abc");
        assertThat(r.refreshId()).isEqualTo("rfr-xyz");
        assertThat(r.expiresAt()).isEqualTo(exp);
    }

    @Test
    void invalid_roundTrips_as_Invalid_not_truncated_LoginUser() {
        var ser = serializer();
        Invalid inv = new Invalid(Invalid.InvalidReason.REVOKED);

        byte[] bytes = ser.serialize(inv);
        TokenResult back = ser.deserialize(bytes);

        // §4.2 关键：Invalid 必须还原为 Invalid，不能残缺为 LoginUser（撤销绕过）
        assertThat(back).isInstanceOf(Invalid.class);
        assertThat(back).isNotInstanceOf(LoginUser.class);
        assertThat(((Invalid) back).reason()).isEqualTo(Invalid.InvalidReason.REVOKED);
    }

    @Test
    void all_invalidReasons_roundTrip() {
        var ser = serializer();
        for (Invalid.InvalidReason reason : Invalid.InvalidReason.values()) {
            TokenResult back = ser.deserialize(ser.serialize(new Invalid(reason)));
            assertThat(back).isInstanceOf(Invalid.class);
            assertThat(((Invalid) back).reason()).isEqualTo(reason);
        }
    }

    @Test
    void serialized_loginUser_uses_type_marker_not_class_default_typing() {
        var ser = serializer();
        LoginUser lu = new LoginUser(adminContext(), "t1", "r1", Instant.parse("2026-08-04T12:00:00Z"));
        String json = new String(ser.serialize(lu), StandardCharsets.UTF_8);

        assertThat(json).contains("@type").contains("LoginUser");
        // §4.2：禁 @class default typing（Jackson 历史 RCE 向量，纵 Redis 内部链路亦不留口子）
        assertThat(json).doesNotContain("@class");
    }
}
