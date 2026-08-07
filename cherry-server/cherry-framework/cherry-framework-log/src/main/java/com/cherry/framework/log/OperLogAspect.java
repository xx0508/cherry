package com.cherry.framework.log;

import com.cherry.framework.api.CurrentUserProvider;
import com.cherry.framework.api.DomainEventPublisher;
import com.cherry.framework.api.UserContext;
import tools.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.multipart.MultipartFile;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 操作日志切面（§3 framework-log，P4）。{@code @Around("@annotation(log)")} 拦截 {@link Log} 标注的 controller 方法，
 * 捕获方法/请求/操作者/参数/结果/异常 -> 发 {@link OperLogEvent} 经 {@link DomainEventPublisher}。
 *
 * <p>记「操作尝试」含失败/业务事务回滚：异常继续抛（不吞异常）、{@code status}=1、{@code errorMsg}=异常消息（§5.2）；
 * 成功 {@code status}=0、{@code jsonResult}=返回值 JSON。发布在 finally 块（成功/失败均记）、best-effort
 * （发布异常不影响业务，§3 framework-log）。
 *
 * <p>操作者取 {@link CurrentUserProvider}（请求线程捕获、事件自携带 tenantId/userId），listener 落库前重建上下文（§16）。
 * 参数/结果经 Jackson 序列化，名字含 {@code password}/{@code pwd}/{@code secret}/{@code token} 的字段脱敏
 * （不记明文密码，§6.3）；{@link HttpServletRequest}/{@link HttpServletResponse}/{@link MultipartFile} 类型参数跳过。
 */
@Aspect
@Component
public class OperLogAspect {

    /** 敏感字段值脱敏正则（JSON 串上、key 名含 password/pwd/secret/token -> 值替 ***，§6.3） */
    private static final Pattern SENSITIVE_PATTERN = Pattern.compile(
            "(\"[^\"]*(?:password|pwd|secret|token)[^\"]*\"\\s*:\\s*)\"[^\"]*\"",
            Pattern.CASE_INSENSITIVE);

    private final DomainEventPublisher publisher;
    private final CurrentUserProvider currentUserProvider;
    private final ObjectMapper objectMapper;

    public OperLogAspect(DomainEventPublisher publisher, CurrentUserProvider currentUserProvider,
                         ObjectMapper objectMapper) {
        this.publisher = publisher;
        this.currentUserProvider = currentUserProvider;
        this.objectMapper = objectMapper;
    }

    @Around("@annotation(log)")
    public Object around(ProceedingJoinPoint pjp, Log log) throws Throwable {
        Instant start = Instant.now();
        int status = 0;
        String errorMsg = null;
        Object result = null;
        try {
            result = pjp.proceed();
            return result;
        } catch (Throwable e) {
            status = 1;
            errorMsg = e.getMessage();
            throw e;   // 异常继续抛（记「尝试」含失败，§5.2；不吞异常）
        } finally {
            long costTime = Duration.between(start, Instant.now()).toMillis();
            try {
                publish(pjp, log, result, status, errorMsg, costTime);
            } catch (Exception ignore) {
                // 审计日志 best-effort、不影响业务（§3 framework-log）
            }
        }
    }

    private void publish(ProceedingJoinPoint pjp, Log log, Object result, int status, String errorMsg, long costTime) {
        UserContext uc = currentUserProvider.current();
        MethodSignature sig = (MethodSignature) pjp.getSignature();
        HttpServletRequest request = currentRequest();

        String operParam = log.isSaveRequestData() ? serializeArgs(pjp, sig, log) : null;
        String jsonResult = (log.isSaveResponseData() && status == 0 && result != null) ? mask(toJson(result)) : null;

        OperLogEvent event = new OperLogEvent(
                uc != null ? uc.tenantId() : null,
                uc != null ? uc.userId() : null,
                uc != null ? uc.username() : null,
                uc != null ? uc.deptId() : null,
                uc != null ? uc.username() : null,   // oper_name 冗余 = username（便于直查，§5.2）
                log.value(),
                log.businessType().code(),
                null,   // business_id（oper_param 已含参数 id，P4 不单独解析）
                sig.getDeclaringTypeName() + "." + sig.getName(),
                request != null ? request.getMethod() : null,
                request != null ? request.getRequestURI() : null,
                request != null ? resolveIp(request) : null,
                null,   // oper_location（无 IP2Region，留空，P4）
                operParam,
                jsonResult,
                status,
                errorMsg,
                costTime,
                Instant.now()
        );
        publisher.publish(event);
    }

    /** 序列化方法参数为 JSON（参数名->值，敏感脱敏；跳过 request/response/file 类型，§6.3） */
    private String serializeArgs(ProceedingJoinPoint pjp, MethodSignature sig, Log log) {
        Object[] args = pjp.getArgs();
        if (args == null || args.length == 0) {
            return null;
        }
        String[] names = sig.getParameterNames();
        Set<String> exclude = Set.of(log.excludeParamNames());
        Map<String, Object> params = new HashMap<>();
        for (int i = 0; i < args.length; i++) {
            Object arg = args[i];
            if (arg == null || isSkippable(arg)) {
                continue;
            }
            String name = (names != null && i < names.length && names[i] != null) ? names[i] : "arg" + i;
            params.put(name, exclude.contains(name) ? "***" : arg);
        }
        return params.isEmpty() ? null : mask(toJson(params));
    }

    private boolean isSkippable(Object arg) {
        return arg instanceof HttpServletRequest
                || arg instanceof HttpServletResponse
                || arg instanceof MultipartFile
                || (arg.getClass().isArray() && arg.getClass().getComponentType() == byte.class);
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            return String.valueOf(value);
        }
    }

    /** 敏感字段值脱敏（password/pwd/secret/token -> ***，§6.3） */
    private String mask(String json) {
        if (json == null) {
            return null;
        }
        return SENSITIVE_PATTERN.matcher(json).replaceAll("$1\"***\"");
    }

    private HttpServletRequest currentRequest() {
        var attrs = RequestContextHolder.getRequestAttributes();
        if (attrs instanceof ServletRequestAttributes sra) {
            return sra.getRequest();
        }
        return null;
    }

    /** 解析客户端真实 IP（X-Forwarded-For 链首 / X-Real-IP / remoteAddr） */
    private String resolveIp(HttpServletRequest request) {
        String ip = request.getHeader("X-Forwarded-For");
        if (ip != null && !ip.isBlank()) {
            int comma = ip.indexOf(',');
            return comma > 0 ? ip.substring(0, comma).trim() : ip.trim();
        }
        ip = request.getHeader("X-Real-IP");
        if (ip != null && !ip.isBlank()) {
            return ip.trim();
        }
        return request.getRemoteAddr();
    }
}
