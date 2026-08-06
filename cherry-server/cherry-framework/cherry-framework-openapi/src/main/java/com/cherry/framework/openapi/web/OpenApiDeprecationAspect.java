package com.cherry.framework.openapi.web;

import com.cherry.framework.openapi.annotation.OpenApi;
import jakarta.servlet.http.HttpServletResponse;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * 开放接口废弃标注切面（P5 -> framework-openapi，§6.4/§8）。
 *
 * <p>{@code @OpenApi(deprecated=true, sunset=...)} 方法的响应自动附 {@code Deprecation}/{@code Sunset} 头，
 * 给客户端迁移窗口（§6.4「版本化 + Deprecation/Sunset」）。注解值经 {@link MethodSignature#getMethod}
 * 反射读取（不依赖 {@code @annotation} 形参绑定，规避参数名保留/绑定歧义），在 {@code proceed} 前
 * {@code setHeader}（响应提交前）。
 *
 * <p>无阻断语义：废弃接口仍可调通（授权矩阵为准），仅响应头标注。与 {@link IdempotentAspect} 同款
 * {@code @Around("@annotation")} 非绑定点切面；Order 取 {@code HIGHEST_PRECEDENCE + 1}（幂等切面之外）。
 */
@Aspect
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
public class OpenApiDeprecationAspect {

    /** RFC 8594 {@code Deprecation} 头（布尔形式 {@code true}，§6.4）。 */
    public static final String HEADER_DEPRECATION = "Deprecation";
    /** {@code Sunset} 头（HTTP-date，§6.4）。 */
    public static final String HEADER_SUNSET = "Sunset";

    @Around("@annotation(com.cherry.framework.openapi.annotation.OpenApi)")
    public Object around(ProceedingJoinPoint pjp) throws Throwable {
        OpenApi openApi = ((MethodSignature) pjp.getSignature()).getMethod().getAnnotation(OpenApi.class);
        HttpServletResponse response = currentResponse();
        if (response != null && openApi != null && openApi.deprecated()) {
            response.setHeader(HEADER_DEPRECATION, "true");
            if (!openApi.sunset().isBlank()) {
                response.setHeader(HEADER_SUNSET, openApi.sunset());
            }
        }
        return pjp.proceed();
    }

    /** 取当前 web 响应（无 web 上下文返 null，如异步/批处理）。 */
    private static HttpServletResponse currentResponse() {
        RequestAttributes attrs = RequestContextHolder.getRequestAttributes();
        if (attrs instanceof ServletRequestAttributes sra) {
            return sra.getResponse();
        }
        return null;
    }
}
