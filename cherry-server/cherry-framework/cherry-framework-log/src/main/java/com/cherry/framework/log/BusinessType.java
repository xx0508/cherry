package com.cherry.framework.log;

/**
 * 操作业务类型（§5.2 {@code sys_oper_log.business_type}）。
 *
 * <p>取值口径（PLAN §5.2 {@code business_type(1增2删3改4导入5导出…)}）：
 * <ul>
 *   <li>{@link #OTHER}(0) 其他</li>
 *   <li>{@link #INSERT}(1) 新增</li>
 *   <li>{@link #DELETE}(2) 删除</li>
 *   <li>{@link #UPDATE}(3) 修改</li>
 *   <li>{@link #IMPORT}(4) 导入</li>
 *   <li>{@link #EXPORT}(5) 导出</li>
 *   <li>{@link #GRANT}(6) 授权</li>
 *   <li>{@link #FORCE}(7) 强退</li>
 *   <li>{@link #GENCODE}(8) 生成代码</li>
 *   <li>{@link #CLEAN}(9) 清空</li>
 * </ul>
 */
public enum BusinessType {

    OTHER(0, "其他"),
    INSERT(1, "新增"),
    DELETE(2, "删除"),
    UPDATE(3, "修改"),
    IMPORT(4, "导入"),
    EXPORT(5, "导出"),
    GRANT(6, "授权"),
    FORCE(7, "强退"),
    GENCODE(8, "生成代码"),
    CLEAN(9, "清空");

    private final int code;
    private final String label;

    BusinessType(int code, String label) {
        this.code = code;
        this.label = label;
    }

    public int code() {
        return code;
    }

    public String label() {
        return label;
    }
}
