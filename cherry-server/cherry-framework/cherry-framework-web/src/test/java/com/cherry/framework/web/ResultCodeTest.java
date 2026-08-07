package com.cherry.framework.web;

import com.cherry.common.core.ResultCode;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link ResultCode} 映射表断言（P11 §10.5/§8）。CI-tier：纯 JDK、不启 Spring 上下文、不依赖 MySQL。
 *
 * <p>核心不变量（§16/§11 可测）：
 * <ul>
 *   <li>{@code code == httpStatus}（HTTP 码即业务码，§8）。</li>
 *   <li>{@code type} 恒为 {@code https://docs.cherry.io/errors#...} URI（RFC 9457）。</li>
 *   <li>{@code fromHttpStatus} 跳过细粒度码（VALIDATION/OPTIMISTIC_LOCK/DUPLICATE）、未匹配降级
 *       {@code BAD_REQUEST}、5xx -> {@code INTERNAL_ERROR}。</li>
 * </ul>
 */
class ResultCodeTest {

    @Test
    void codeAlignsHttpStatus_forAllValues() {
        for (ResultCode rc : ResultCode.values()) {
            assertThat(rc.code()).as("code==httpStatus: %s", rc).isEqualTo(rc.httpStatus());
        }
    }

    @Test
    void typeUri_wellFormed_forAllValues() {
        for (ResultCode rc : ResultCode.values()) {
            assertThat(rc.type()).as("type URI: %s", rc)
                    .startsWith("https://docs.cherry.io/errors#")
                    .doesNotContain(" ");
        }
    }

    @Test
    void messageAndTitleKeys_nonNull() {
        for (ResultCode rc : ResultCode.values()) {
            assertThat(rc.messageKey()).as("messageKey: %s", rc).isNotNull();
            assertThat(rc.titleKey()).as("titleKey: %s", rc).isNotNull();
        }
    }

    @Test
    void fromHttpStatus_mapsStandardCodes() {
        assertThat(ResultCode.fromHttpStatus(400)).isEqualTo(ResultCode.BAD_REQUEST);
        assertThat(ResultCode.fromHttpStatus(401)).isEqualTo(ResultCode.UNAUTHORIZED);
        assertThat(ResultCode.fromHttpStatus(403)).isEqualTo(ResultCode.FORBIDDEN);
        assertThat(ResultCode.fromHttpStatus(404)).isEqualTo(ResultCode.NOT_FOUND);
        assertThat(ResultCode.fromHttpStatus(409)).isEqualTo(ResultCode.CONFLICT);
        assertThat(ResultCode.fromHttpStatus(422)).isEqualTo(ResultCode.BUSINESS_VIOLATION);
        assertThat(ResultCode.fromHttpStatus(429)).isEqualTo(ResultCode.TOO_MANY_REQUESTS);
        assertThat(ResultCode.fromHttpStatus(500)).isEqualTo(ResultCode.INTERNAL_ERROR);
    }

    @Test
    void fromHttpStatus_skipsFineGrainedCodes() {
        // 409 -> CONFLICT（非 OPTIMISTIC_LOCK_CONFLICT / DUPLICATE_SUBMISSION）；400 -> BAD_REQUEST（非 VALIDATION_FAILED）
        assertThat(ResultCode.fromHttpStatus(409)).isIn(ResultCode.OPTIMISTIC_LOCK_CONFLICT,
                ResultCode.DUPLICATE_SUBMISSION, ResultCode.CONFLICT);
        assertThat(ResultCode.fromHttpStatus(409)).isEqualTo(ResultCode.CONFLICT);
        assertThat(ResultCode.fromHttpStatus(400)).isEqualTo(ResultCode.BAD_REQUEST);
        assertThat(ResultCode.fromHttpStatus(400)).isNotEqualTo(ResultCode.VALIDATION_FAILED);
    }

    @Test
    void fromHttpStatus_unknown5xx_toInternalError() {
        assertThat(ResultCode.fromHttpStatus(503)).isEqualTo(ResultCode.INTERNAL_ERROR);
        assertThat(ResultCode.fromHttpStatus(599)).isEqualTo(ResultCode.INTERNAL_ERROR);
    }

    @Test
    void fromHttpStatus_unknownNon5xx_toBadRequest() {
        assertThat(ResultCode.fromHttpStatus(418)).isEqualTo(ResultCode.BAD_REQUEST);
        assertThat(ResultCode.fromHttpStatus(302)).isEqualTo(ResultCode.BAD_REQUEST);
    }
}
