package com.cherry.system.domain.vo;

/**
 * app 创建/重置密钥响应 VO（§8/§6.4）。<b>appSecret 为明文、仅此一次回显</b>（at-rest 为 AES-GCM 密文、
 * 不可逆取出，§3.3）；前端须立即提示用户复制保存，关闭后不可再查。
 *
 * @param id        sys_app.id
 * @param appKey    应用标识（caller 侧凭证、全局唯一；非密钥，列表/详情可查）
 * @param appSecret 明文密钥（HMAC 签名密钥；仅创建/重置时回显一次）
 */
public record AppCreatedVo(Long id, String appKey, String appSecret) {
}
