package com.shi.saas.framework.audit;

import com.shi.saas.common.api.CommonErrorCode;
import com.shi.saas.common.api.ShiException;
import com.shi.saas.framework.security.ActorType;
import com.shi.saas.framework.security.ClientInfo;
import com.shi.saas.framework.security.CurrentUser;
import com.shi.saas.framework.security.ShiPrincipal;
import com.shi.saas.framework.tenant.TenantContext;
import com.shi.saas.framework.web.TraceIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.aopalliance.intercept.MethodInterceptor;
import org.aopalliance.intercept.MethodInvocation;
import org.slf4j.MDC;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.expression.MethodBasedEvaluationContext;
import org.springframework.core.DefaultParameterNameDiscoverer;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.expression.Expression;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * {@link AuditLog} 的拦截器。位于方法级鉴权之外:无权限、校验失败、业务异常的调用同样留痕。
 * 写入失败只记录错误日志,不影响业务结果。
 */
@Slf4j
public class AuditInterceptor implements MethodInterceptor {

    static final String MASKED = "******";
    private static final Pattern SENSITIVE_PARAM = Pattern.compile("(?i)(password|passwd|pwd|secret|token|credential|key)");

    /** 一次审计最多记录多少个查询参数,避免参数爆炸。 */
    private static final int MAX_PARAM_COUNT = 30;
    /** 单个参数名(JSON 键)的最大长度。 */
    private static final int MAX_PARAM_KEY = 64;
    /** 单个参数值的最大长度。 */
    private static final int MAX_PARAM_VALUE = 200;
    /** 多值参数最多记录几个值。 */
    private static final int MAX_PARAM_VALUES = 10;

    // 以下与 sys_audit_log 的列宽一致:超长先截断,避免因一条过长记录导致整次审计写入失败。
    private static final int MAX_BIZ_ID = 64;
    private static final int MAX_REQUEST_URI = 255;
    private static final int MAX_CLIENT_IP = 45;      // IPv6 文本表示最长 45 个字符
    private static final int MAX_USER_AGENT = 255;
    private static final int MAX_TRACE_ID = 64;
    private static final int MAX_ERROR_MESSAGE = 500;

    /** 追溯 ShiException 时向 cause 链最多下探多少层,防止异常链成环。 */
    private static final int MAX_CAUSE_DEPTH = 10;

    private final ObjectProvider<AuditSink> sinks;
    private final ObjectProvider<AuditEnricher> enrichers;
    private final SpelExpressionParser parser = new SpelExpressionParser();
    private final DefaultParameterNameDiscoverer names = new DefaultParameterNameDiscoverer();
    private final Map<String, Expression> expressions = new ConcurrentHashMap<>();

    public AuditInterceptor(ObjectProvider<AuditSink> sinks, ObjectProvider<AuditEnricher> enrichers) {
        this.sinks = sinks;
        this.enrichers = enrichers;
    }

    @Override
    public Object invoke(MethodInvocation invocation) throws Throwable {
        Method method = AopUtils.getMostSpecificMethod(invocation.getMethod(),
                invocation.getThis() == null ? invocation.getMethod().getDeclaringClass()
                        : AopUtils.getTargetClass(invocation.getThis()));
        AuditLog meta = AnnotatedElementUtils.findMergedAnnotation(method, AuditLog.class);
        if (meta == null) {
            return invocation.proceed();
        }

        // 在执行前取操作者:有些操作(例如修改自己的密码)会让会话失效
        ShiPrincipal actor = CurrentUser.principal().orElse(null);
        long start = System.nanoTime();
        Object result = null;
        Throwable failure = null;
        AuditContext.Scope scope = AuditContext.open();
        try {
            result = invocation.proceed();
            return result;
        } catch (Throwable t) {
            failure = t;
            throw t;
        } finally {
            scope.close();
            try {
                record(meta, method, invocation.getArguments(), actor, scope, result, failure, start);
            } catch (RuntimeException e) {
                log.error("审计记录失败 module={} action={}", meta.module(), meta.action(), e);
            }
        }
    }

    private void record(AuditLog meta, Method method, Object[] args, ShiPrincipal actor, AuditContext.Scope scope,
                        Object result, Throwable failure, long start) {
        Long tenantId = actor != null ? Long.valueOf(actor.tenantId()) : TenantContext.current().orElse(null);
        if (tenantId == null) {
            log.warn("审计记录丢弃:无法确定租户 module={} action={}", meta.module(), meta.action());
            return;
        }
        HttpServletRequest request = currentRequest();
        ClientInfo client = request == null ? new ClientInfo(null, null) : ClientInfo.from(request);

        int resultCode = 0;
        String error = null;
        if (failure != null) {
            ShiException shi = findShi(failure);
            if (shi != null) {
                resultCode = shi.getErrorCode().code();
                error = shi.getMessage();
            } else if (failure instanceof AccessDeniedException) {
                resultCode = CommonErrorCode.FORBIDDEN.code();
                error = CommonErrorCode.FORBIDDEN.message();
            } else if (failure instanceof AuthenticationException) {
                resultCode = CommonErrorCode.UNAUTHORIZED.code();
                error = CommonErrorCode.UNAUTHORIZED.message();
            } else {
                resultCode = CommonErrorCode.INTERNAL_ERROR.code();
                error = "内部错误:" + failure.getClass().getSimpleName();
            }
        }

        // 失败时事务已回滚,变更并未生效,不记录
        List<FieldChange> changes = failure == null ? List.copyOf(scope.changes()) : List.of();
        String bizId = scope.bizId() != null ? scope.bizId() : evaluateBizId(meta, method, args, result);

        // 用 builder 而不是 21 个位置参数:字段多,位置一旦调整就是静默错位
        AuditEntry entry = AuditEntry.builder()
                .tenantId(tenantId)
                .actorType(actor == null ? ActorType.SYSTEM.code() : actor.actorType().code())
                .userId(actor == null ? null : actor.userId())
                .username(actor == null ? null : actor.username())
                .onBehalfOf(actor == null ? null : actor.onBehalfOf())
                .module(meta.module())
                .action(meta.action())
                .opType(meta.type().code())
                .bizType(blankToNull(meta.bizType()))
                .bizId(truncate(bizId, MAX_BIZ_ID))
                .httpMethod(request == null ? null : request.getMethod())
                .requestUri(request == null ? null : truncate(request.getRequestURI(), MAX_REQUEST_URI))
                .requestParams(request == null ? null : sanitizedParams(request))
                .changes(changes)
                .clientIp(truncate(client.ip(), MAX_CLIENT_IP))
                .userAgent(truncate(client.userAgent(), MAX_USER_AGENT))
                .traceId(truncate(MDC.get(TraceIdFilter.MDC_KEY), MAX_TRACE_ID))
                .resultCode(resultCode)
                .errorMessage(truncate(error, MAX_ERROR_MESSAGE))
                .durationMs((int) ((System.nanoTime() - start) / 1_000_000))
                .context(enrich(meta, truncate(bizId, MAX_BIZ_ID)))
                .build();

        boolean any = false;
        for (AuditSink sink : sinks.orderedStream().toList()) {
            any = true;
            try {
                sink.write(entry);
            } catch (RuntimeException e) {
                log.error("审计写入失败 sink={} module={} action={}", sink.getClass().getSimpleName(),
                        meta.module(), meta.action(), e);
            }
        }
        if (!any) {
            log.info("审计 tenant={} user={} {}/{} biz={}:{} result={}", entry.tenantId(), entry.username(),
                    entry.module(), entry.action(), entry.bizType(), entry.bizId(), entry.resultCode());
        }
    }

    /**
     * 逐个调用扩展点补充上下文。任何一个抛异常都只记日志:补充失败不能影响业务结果,
     * 也不能让这条审计丢掉。
     */
    private Map<String, Object> enrich(AuditLog meta, String bizId) {
        List<AuditEnricher> ordered = enrichers.orderedStream().toList();
        if (ordered.isEmpty()) {
            return Map.of();
        }
        AuditEnrichment target = new AuditEnrichment(meta.module(), meta.action(),
                blankToNull(meta.bizType()), bizId);
        for (AuditEnricher enricher : ordered) {
            try {
                enricher.enrich(target);
            } catch (RuntimeException e) {
                log.warn("审计上下文补充失败 enricher={} module={} action={}",
                        enricher.getClass().getSimpleName(), meta.module(), meta.action(), e);
            }
        }
        return target.attributes();
    }

    private String evaluateBizId(AuditLog meta, Method method, Object[] args, Object result) {
        if (meta.bizId().isBlank()) {
            return null;
        }
        try {
            Expression expression = expressions.computeIfAbsent(meta.bizId(), parser::parseExpression);
            MethodBasedEvaluationContext context = new MethodBasedEvaluationContext(null, method, args, names);
            context.setVariable("result", result);
            Object value = expression.getValue(context);
            return value == null ? null : String.valueOf(value);
        } catch (RuntimeException e) {
            log.debug("审计 bizId 表达式求值失败: {}", meta.bizId(), e);
            return null;
        }
    }

    /** 只取查询串参数;敏感名称的参数值屏蔽。不读取请求体。 */
    private static Map<String, Object> sanitizedParams(HttpServletRequest request) {
        Map<String, String[]> raw = request.getParameterMap();
        if (raw.isEmpty()) {
            return null;
        }
        Map<String, Object> result = new LinkedHashMap<>();
        for (Map.Entry<String, String[]> e : raw.entrySet()) {
            if (result.size() >= MAX_PARAM_COUNT) {
                break;
            }
            String key = truncate(e.getKey(), MAX_PARAM_KEY);
            if (SENSITIVE_PARAM.matcher(key).find()) {
                result.put(key, MASKED);
                continue;
            }
            String[] values = e.getValue();
            result.put(key, values.length == 1 ? truncate(values[0], MAX_PARAM_VALUE)
                    : Arrays.stream(values).limit(MAX_PARAM_VALUES).map(v -> truncate(v, MAX_PARAM_VALUE)).toList());
        }
        return result;
    }

    private static HttpServletRequest currentRequest() {
        return RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes
                ? attributes.getRequest() : null;
    }

    private static ShiException findShi(Throwable throwable) {
        Throwable current = throwable;
        for (int depth = 0; current != null && depth < MAX_CAUSE_DEPTH; depth++) {
            if (current instanceof ShiException shi) {
                return shi;
            }
            current = current.getCause() == current ? null : current.getCause();
        }
        return null;
    }

    private static String truncate(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
