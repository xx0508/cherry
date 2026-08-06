package com.cherry.framework.datascope;

import java.util.Set;

/**
 * 数据范围排除表常量（§5.4）。{@code framework-datascope} 内代码常量声明（非 admin 运行时配置）：
 * 数据范围是安全控制，哪些表有 dept 维度绑定 schema（实体是否含 dept 列），故代码常量声明避免误配泄露。
 *
 * <p>{@code EXCLUDED} ＝ §5 系统表中 dept 无关的全部表：剔除后对其余表（受约束业务表，如 {@code sys_user}）
 * 注入 {@code dept_id IN(...)}；排除表原样放行。fail-closed 优于包含式白名单：新业务表默认受约束
 * （漏配则查询期报"无 dept_id 列"、开发期早暴露，§5.4）。
 *
 * <p>{@code sys_user} <b>不在</b>排除集（有 {@code dept_id}、受约束，§5.4）。
 * {@code sys_dept} <b>在</b>排除集：{@code sys_dept.dept_id} 为 PK（非 FK），统一 {@code SCOPE_COLUMN}
 * 自动注入对其不适用（注入 dept 自身 id 而非「所属 dept」），其子树范围由 {@code SysDeptService} 手调
 * {@code DataScopeResolver.resolveDeptIds()} 显式控制（§5.4）。
 */
public final class DataScopeTables {

    private DataScopeTables() {}

    /** dept 维度统一列名（受约束业务表均含 dept_id，§5.4） */
    public static final String SCOPE_COLUMN = "dept_id";

    /** 排除数据范围注入的系统表（dept 无关；sys_user 有 dept_id 不排除、受约束） */
    public static final Set<String> EXCLUDED = Set.of(
            "sys_tenant",
            "sys_dept",
            "sys_role",
            "sys_menu",
            "sys_user_password",
            "sys_user_role",
            "sys_role_menu",
            "sys_role_dept",
            "sys_dict_type",
            "sys_dict_data",
            "sys_config",
            "sys_logininfor",
            "sys_oper_log",
            "sys_token",
            "sys_refresh_token",
            "sys_app",
            "sys_api",
            "sys_app_api"
    );
}
