package com.cherry.common.core;

import java.util.List;

/**
 * 分页成功响应体（§8）。平铺 {@code code/msg/rows/total}（类 RuoYi {@code TableDataInfo}，前端友好）；
 * 错误走 ProblemDetail。**仅成功 200**。
 *
 * <p>与 {@link Result} 并列（非子类）：列表端点返本类型、单值/void 端点返 {@link Result}，二者同为成功包装、
 * 前端按形状分流（rows/total vs data）。
 *
 * @param code  状态码（恒 200）
 * @param msg   可读消息
 * @param rows  当前页数据
 * @param total 总记录数
 */
public record PageResult<T>(int code, String msg, List<T> rows, long total) {

    private static final int SUCCESS_CODE = 200;
    private static final String SUCCESS_MSG = "操作成功";

    public static <T> PageResult<T> of(List<T> rows, long total) {
        return new PageResult<>(SUCCESS_CODE, SUCCESS_MSG, rows, total);
    }

    public static <T> PageResult<T> empty() {
        return new PageResult<>(SUCCESS_CODE, SUCCESS_MSG, List.of(), 0L);
    }
}
