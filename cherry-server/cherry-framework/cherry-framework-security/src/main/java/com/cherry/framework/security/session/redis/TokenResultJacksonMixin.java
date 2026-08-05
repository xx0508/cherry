package com.cherry.framework.security.session.redis;

import com.cherry.framework.api.Invalid;
import com.cherry.framework.api.LoginUser;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;

/**
 * {@code TokenResult} sealed 超类型的 Jackson 序列化 mixin（§4.2）。
 *
 * <p>用 {@code @JsonTypeInfo(use=NAME, property="@type")} + {@code @JsonSubTypes} 显式标注子类型，替代
 * Jackson {@code @class} default typing（历史 RCE 向量，纵 Redis 内部链路亦禁，§4.2）。反序列化按 {@code @type}
 * 还原为 {@link LoginUser} 或 {@link Invalid}，**禁无类型信息纯 JSON**（否则 {@code Invalid} 反序列化为残缺
 * {@code LoginUser}、{@code validateToken} 的 {@code instanceof Invalid} 失配致撤销绕过，§4.2）。
 *
 * <p><b>注解包</b>：Jackson 3（Boot 4.1，{@code tools.jackson.*}）的 annotations 仍保留 Jackson 2 包
 * {@code com.fasterxml.jackson.annotation}（Jackson 3 databind pom 注「Annotations remain at Jackson 2.x
 * group id」），故本 mixin 与 Jackson 2/3 ObjectMapper 均兼容；此处配 Jackson 3（{@code tools.jackson.databind}）。
 *
 * <p><b>归属</b>：序列化配置归 framework-security（framework-api 保持纯 Java、无 Jackson 注解，§3.1/§4.2）。
 * 仅作用于 Redis L2 序列化（经 {@code ObjectMapper.addMixIn(TokenResult.class, ...)} 注入）。
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, include = JsonTypeInfo.As.PROPERTY, property = "@type")
@JsonSubTypes({
        @JsonSubTypes.Type(value = LoginUser.class, name = "LoginUser"),
        @JsonSubTypes.Type(value = Invalid.class, name = "Invalid")
})
interface TokenResultJacksonMixin {
    // marker interface；仅承载注解，经 addMixIn 合并到 TokenResult
}
