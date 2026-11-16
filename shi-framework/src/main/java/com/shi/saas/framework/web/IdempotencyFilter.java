package com.shi.saas.framework.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shi.saas.common.api.CommonErrorCode;
import com.shi.saas.common.api.R;
import com.shi.saas.framework.security.CurrentUser;
import com.shi.saas.framework.security.ShiPrincipal;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Duration;
import java.util.Set;

/**
 * 幂等键(架构文档第 11 节):同一个 {@code Idempotency-Key} 在有效期内只允许成功进入一次写接口。
 *
 * <p>为什么需要:浏览器重试、用户双击、网关重放都会把"新增租户""上传文件"这类请求发两次;
 * 没有幂等键时,第二次要么产生重复数据,要么撞唯一索引报 409,前端无法区分"已经成功"和"真的冲突"。
 *
 * <p>行为:
 * <ul>
 *   <li>只对 POST / PUT / PATCH / DELETE 生效,且请求必须带 {@code Idempotency-Key};</li>
 *   <li>键按「租户 + 用户 + 方法 + 路径 + 键值」隔离,别人的键撞不上,也不能被跨租户复用;</li>
 *   <li>第一次请求占位成功,后续同键请求直接返回 409(不再执行业务);</li>
 *   <li>业务返回 5xx 时释放键,允许客户端带着同一个键重试(失败不该被当成"已完成");</li>
 *   <li>Redis 不可用时<b>放行</b>并记 warn:幂等是保护措施,不能因为缓存故障把整个写入口堵死。</li>
 * </ul>
 *
 * <p>前端用法:进入表单时生成一次 UUID,提交时放进请求头;成功后换新的 UUID。
 */
@Slf4j
public class IdempotencyFilter extends OncePerRequestFilter {

    public static final String HEADER = "Idempotency-Key";
    private static final Set<String> WRITE_METHODS = Set.of("POST", "PUT", "PATCH", "DELETE");
    private static final String KEY_PREFIX = "shi:idem:";

    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;
    private final IdempotencyProperties properties;

    public IdempotencyFilter(StringRedisTemplate redis, ObjectMapper objectMapper, IdempotencyProperties properties) {
        this.redis = redis;
        this.objectMapper = objectMapper;
        this.properties = properties;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String raw = request.getHeader(HEADER);
        if (!properties.isEnabled() || raw == null || raw.isBlank() || !WRITE_METHODS.contains(request.getMethod())) {
            chain.doFilter(request, response);
            return;
        }
        // 未登录的写请求(登录本身)没有租户与用户,不做幂等:登录有自己的限流
        ShiPrincipal principal = CurrentUser.principal().orElse(null);
        if (principal == null) {
            chain.doFilter(request, response);
            return;
        }
        String key = raw.trim();
        if (key.length() > properties.getMaxKeyLength()) {
            reject(response, "幂等键过长");
            return;
        }

        String redisKey = KEY_PREFIX + principal.tenantId() + ":" + principal.userId() + ":"
                + request.getMethod() + ":" + request.getRequestURI() + ":" + key;
        boolean acquired;
        try {
            acquired = Boolean.TRUE.equals(redis.opsForValue()
                    .setIfAbsent(redisKey, "1", Duration.ofSeconds(properties.getTtlSeconds())));
        } catch (RuntimeException e) {
            log.warn("幂等键占位失败,本次按非幂等处理 key={} uri={}", key, request.getRequestURI(), e);
            chain.doFilter(request, response);
            return;
        }
        if (!acquired) {
            log.info("重复提交被拒绝 tenant={} user={} uri={} key={}",
                    principal.tenantId(), principal.userId(), request.getRequestURI(), key);
            reject(response, "重复提交:同一个幂等键的请求已处理或正在处理");
            return;
        }

        try {
            chain.doFilter(request, response);
        } finally {
            // 5xx 说明服务端没做成,释放键让客户端能重试;4xx 属于业务拒绝,保留键避免被刷
            if (response.getStatus() >= 500) {
                release(redisKey);
            }
        }
    }

    private void release(String redisKey) {
        try {
            redis.delete(redisKey);
        } catch (RuntimeException e) {
            log.warn("幂等键释放失败 key={}", redisKey, e);
        }
    }

    private void reject(HttpServletResponse response, String message) throws IOException {
        response.setStatus(409);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        R<Void> body = R.fail(CommonErrorCode.CONFLICT, message);
        body.setTraceId(MDC.get(TraceIdFilter.MDC_KEY));
        response.getWriter().write(objectMapper.writeValueAsString(body));
    }
}
