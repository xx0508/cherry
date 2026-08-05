package com.cherry.framework.security.session;

import java.security.SecureRandom;
import java.util.Base64;

/**
 * token id 生成器（§5.2）。32 字节（256bit）SecureRandom -> base64url（无填充，43 字符）。
 * 高熵随机不透明串、防枚举猜中命中缓存/越权（§5.2）；非顺序 bigint。线程安全（{@link SecureRandom}）。
 *
 * <p>≥128bit 要求（§5.2）由 256bit 超额满足。access/refresh 共用此生成器。
 */
public final class TokenIdGenerator {

    /** 32 字节 = 256bit（≥128bit 要求，§5.2；防枚举余量） */
    private static final int BYTES = 32;

    private static final SecureRandom RANDOM = new SecureRandom();

    private TokenIdGenerator() {
    }

    /** 生成高熵随机 token 串（base64url 无填充） */
    public static String next() {
        byte[] buf = new byte[BYTES];
        RANDOM.nextBytes(buf);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(buf);
    }
}
