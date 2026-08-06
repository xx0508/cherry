package com.cherry.framework.openapi.scan;

import com.cherry.framework.api.OpenApiDescriptor;
import com.cherry.framework.api.OpenApiRegistryPort;
import com.cherry.framework.openapi.annotation.OpenApi;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationContext;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.AnnotationUtils;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;

import java.lang.reflect.Method;
import java.util.Arrays;

/**
 * 开放接口启动扫描器（P5 -> framework-openapi，§5.2/§6.4）。
 *
 * <p>{@code ApplicationReadyEvent} 时扫描所有 bean 的 {@link OpenApi} 注解方法 -> 解析 URL 路径 + HTTP 方法
 * （从 {@code @*Mapping} 注解读取，避免与 {@code @OpenApi} 双声明漂移）-> 构造 {@link OpenApiDescriptor}
 * -> 经 {@link OpenApiRegistryPort#upsertApi} 入 {@code sys_api}（全局共享表，§5.2）。
 *
 * <p>{@code sys_api} 为共享表（无 tenant_id），启动期无 {@code TenantContextHolder}、{@code [NONE]} 上下文
 * 不被哨兵 insert 拦截（共享表不经 tenant 机制，§3.3）。
 *
 * <p>路径解析（spring-web {@code @*Mapping}，不依赖 spring-webmvc 类型）：类 {@code @RequestMapping} 前缀 +
 * 方法 {@code @GetMapping}/{@code @PostMapping}/... 路径。仅注解反射读取、不经 {@code RequestMappingHandlerMapping}
 * （后者在 spring-webmvc，非本模块编译期可见）。
 *
 * <p><b>扫描范围</b>：仅反射标注 {@code @Controller}/{@code @RestController} 的 bean（{@code @OpenApi} 仅置于
 * 控制器方法，§6.4），避免对 repository/基础设施 bean 调用 {@code getDeclaredMethods()}--后者可能引用
 * 类路径缺失的类型（如 Spring Data 内部类型），触发 {@link LinkageError} 而拖垮上下文启动。
 * 即便如此，方法反射仍以 {@code try/catch(LinkageError)} 兜底，确保扫描对无关 bean 的链接错误彻底容错。
 *
 * <p><b>容错语义</b>：单接口 upsert 失败（如 H2 smoke 关 Flyway 无 {@code sys_api} 表、或个别路径触发的
 * {@link RuntimeException}）只 warn 跳过、不影响启动--注册是 best-effort 便利（sys_api 亦可经 CRUD 手工维护，
 * §6.4），不得因 DB 不可用而拖垮应用上下文。生产 MySQL 下表恒在，正常注册。
 */
@Component
public class OpenApiScanRunner {

    private static final Logger log = LoggerFactory.getLogger(OpenApiScanRunner.class);

    private final ApplicationContext applicationContext;
    private final OpenApiRegistryPort registryPort;

    public OpenApiScanRunner(ApplicationContext applicationContext, OpenApiRegistryPort registryPort) {
        this.applicationContext = applicationContext;
        this.registryPort = registryPort;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void scan() {
        int count = 0;
        for (String beanName : applicationContext.getBeanDefinitionNames()) {
            Class<?> beanType;
            try {
                beanType = applicationContext.getType(beanName);
            } catch (Exception ignored) {
                continue;
            }
            if (beanType == null || beanType.getName().startsWith("org.springframework.")) {
                continue;
            }
            // 仅扫描控制器（@RestController 经 @Controller 元注解命中）：@OpenApi 仅置于控制器方法（§6.4），
            // 跳过 repository/基础设施 bean 以免 getDeclaredMethods 触发缺失类型的链接错误。
            if (AnnotationUtils.findAnnotation(beanType, Controller.class) == null) {
                continue;
            }
            count += scanBean(beanType);
        }
        log.info("开放接口注册扫描完成：共 upsert {} 个 @OpenApi 接口入 sys_api", count);
    }

    private int scanBean(Class<?> beanType) {
        String classPath = resolveClassPath(beanType);
        Method[] methods;
        try {
            methods = beanType.getDeclaredMethods();
        } catch (LinkageError e) {
            // 方法签名引用了类路径缺失的类型（如 Spring Data 内部类型）-> 跳过该 bean（非 @OpenApi 焦点）。
            log.debug("跳过 {} 的方法反射（链接错误：{}）", beanType.getName(), e.toString());
            return 0;
        }
        int n = 0;
        for (Method method : methods) {
            OpenApi openApi = AnnotationUtils.findAnnotation(method, OpenApi.class);
            if (openApi == null) {
                continue;
            }
            HttpMapping mapping = resolveHttpMapping(method);
            if (mapping == null) {
                log.warn("@OpenApi 方法 {} 无 @*Mapping 注解，跳过注册", method);
                continue;
            }
            String path = joinPath(classPath, mapping.path);
            String name = openApi.name().isBlank() ? method.getName() : openApi.name();
            try {
                registryPort.upsertApi(new OpenApiDescriptor(
                        name, path, mapping.method, openApi.version(), openApi.scope(), openApi.category(),
                        openApi.deprecated(), openApi.sunset()));
                n++;
            } catch (RuntimeException e) {
                // best-effort：DB 不可用/表缺失（如 H2 smoke 关 Flyway 无 sys_api 表）-> warn 跳过，不拖垮启动。
                log.warn("跳过 @OpenApi 接口注册 [{}]（DB 不可用：{}）", path, e.toString());
            }
        }
        return n;
    }

    /** 类级 {@code @RequestMapping} 前缀路径（无则空串）。 */
    private String resolveClassPath(Class<?> beanType) {
        RequestMapping rm = AnnotationUtils.findAnnotation(beanType, RequestMapping.class);
        if (rm == null) {
            return "";
        }
        return firstPath(rm.value(), rm.path());
    }

    /** 方法级 {@code @*Mapping} -> (path, method)。 */
    private HttpMapping resolveHttpMapping(Method method) {
        GetMapping get = AnnotationUtils.findAnnotation(method, GetMapping.class);
        if (get != null) return new HttpMapping(firstPath(get.value(), get.path()), "GET");
        PostMapping post = AnnotationUtils.findAnnotation(method, PostMapping.class);
        if (post != null) return new HttpMapping(firstPath(post.value(), post.path()), "POST");
        PutMapping put = AnnotationUtils.findAnnotation(method, PutMapping.class);
        if (put != null) return new HttpMapping(firstPath(put.value(), put.path()), "PUT");
        DeleteMapping del = AnnotationUtils.findAnnotation(method, DeleteMapping.class);
        if (del != null) return new HttpMapping(firstPath(del.value(), del.path()), "DELETE");
        PatchMapping patch = AnnotationUtils.findAnnotation(method, PatchMapping.class);
        if (patch != null) return new HttpMapping(firstPath(patch.value(), patch.path()), "PATCH");
        RequestMapping rm = AnnotationUtils.findAnnotation(method, RequestMapping.class);
        if (rm != null) {
            String m = Arrays.stream(rm.method()).findFirst().map(Enum::name).orElse("GET");
            return new HttpMapping(firstPath(rm.value(), rm.path()), m);
        }
        return null;
    }

    /** 取路径首值（{@code value()} 优先、其次 {@code path()}，均空取空串）。 */
    private static String firstPath(String[] value, String[] path) {
        if (value != null && value.length > 0 && !value[0].isBlank()) {
            return value[0];
        }
        if (path != null && path.length > 0 && !path[0].isBlank()) {
            return path[0];
        }
        return "";
    }

    /** 拼接类前缀 + 方法路径（规范化斜杠，§8）。 */
    private static String joinPath(String classPath, String methodPath) {
        if (methodPath == null) methodPath = "";
        if (classPath == null || classPath.isBlank()) {
            return methodPath.isBlank() ? "/" : methodPath;
        }
        if (methodPath.isBlank()) {
            return classPath;
        }
        return classPath.endsWith("/") ? classPath + methodPath.substring(1) : classPath + methodPath;
    }

    private record HttpMapping(String path, String method) {}
}
