package com.cherry.framework.log;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 操作日志注解（§3 framework-log，P4）。标注于 controller 方法，经 {@link OperLogAspect} 拦截：
 * 捕获方法/请求/操作者/参数/结果/异常 -> 发 {@link OperLogEvent} 经 {@code DomainEventPublisher} ->
 * cherry-system listener 异步落库 {@code sys_oper_log}（§3 framework-log / §5.2）。
 *
 * <p>记「操作尝试」含失败/业务事务回滚、{@code status} 区分成败（§5.2）；操作者取 {@code CurrentUserProvider}
 * （请求线程发布时捕获、事件自携带 tenantId/userId），listener 落库前重建上下文（§16：oper_log listener 设
 * {@code TenantContextHolder}+{@code UserContextHolder} finally 清理，否则 create_by 落系统、tenant_id 落哨兵被拒）。
 *
 * <p>参数/结果 JSON 经 Jackson 序列化，{@code excludeParamNames} 命中的参数名与名字含 {@code password}/{@code pwd}
 * 的字段脱敏（不记明文密码，§6.3）。
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface Log {

    /** 操作模块标题（落 {@code sys_oper_log.title}，如「用户管理」） */
    String value() default "";

    /** 业务类型（落 {@code business_type}，默认 OTHER） */
    BusinessType businessType() default BusinessType.OTHER;

    /** 是否记录请求参数（落 {@code oper_param}，默认 true） */
    boolean isSaveRequestData() default true;

    /** 是否记录响应结果（落 {@code json_result}，默认 true） */
    boolean isSaveResponseData() default true;

    /** 排除不记的参数名（脱敏，默认空；名字含 password/pwd 的字段始终脱敏） */
    String[] excludeParamNames() default {};
}
