package com.shi.saas.test;

import org.springframework.context.ApplicationContext;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * 静态检查:每个 {@code /api/**} 接口都必须声明权限(方法或类上有 {@code @PreAuthorize}),
 * 除非显式列入白名单(登录、CSRF、仅需登录的个人账号接口)。
 * 新增接口忘记鉴权时,CI 直接失败——这是"默认拒绝"在代码层面的落实(架构文档第 14.2 节"垂直越权")。
 */
public final class EndpointSecurityVerifier {

    private EndpointSecurityVerifier() {
    }

    /**
     * @param allowWithoutPermission 允许没有权限注解的接口路径(精确匹配,如 "/api/v1/auth/login")
     * @return 违规描述;为空表示通过
     */
    public static List<String> verify(ApplicationContext context, Set<String> allowWithoutPermission) {
        RequestMappingHandlerMapping mapping = context.getBean("requestMappingHandlerMapping", RequestMappingHandlerMapping.class);
        List<String> violations = new ArrayList<>();
        Set<String> checked = new TreeSet<>();
        for (Map.Entry<RequestMappingInfo, HandlerMethod> entry : mapping.getHandlerMethods().entrySet()) {
            Set<String> patterns = entry.getKey().getPathPatternsCondition() == null
                    ? Set.of() : entry.getKey().getPathPatternsCondition().getPatternValues();
            HandlerMethod method = entry.getValue();
            for (String pattern : patterns) {
                if (!pattern.startsWith("/api/")) {
                    continue;
                }
                checked.add(pattern);
                boolean annotated = AnnotatedElementUtils.findMergedAnnotation(method.getMethod(), PreAuthorize.class) != null
                        || AnnotatedElementUtils.findMergedAnnotation(method.getBeanType(), PreAuthorize.class) != null;
                if (!annotated && !allowWithoutPermission.contains(pattern)) {
                    violations.add(entry.getKey().getMethodsCondition().getMethods() + " " + pattern
                            + " (" + method.getBeanType().getSimpleName() + "#" + method.getMethod().getName()
                            + ") 没有 @PreAuthorize,也不在白名单中");
                }
            }
        }
        for (String allowed : allowWithoutPermission) {
            if (!checked.contains(allowed)) {
                violations.add("白名单中的路径 " + allowed + " 不存在对应接口(已删除或拼写错误?)");
            }
        }
        return violations;
    }
}
