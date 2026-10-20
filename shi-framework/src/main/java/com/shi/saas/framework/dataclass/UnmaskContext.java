package com.shi.saas.framework.dataclass;

import com.shi.saas.framework.security.CurrentUser;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;

/**
 * 明文查看的开关:<b>默认所有接口都脱敏</b>,即使调用者持有 {@code data:unmask}。
 * 只有专门的"查看明文"接口在返回前调用 {@link #allow()},并且该接口必须带 {@code @AuditLog}
 * (谁在何时查看了谁的什么)。开关只对当前请求有效,序列化时再次校验权限(双重保险)。
 */
public final class UnmaskContext {

    public static final String PERMISSION = "data:unmask";
    private static final String ATTRIBUTE = UnmaskContext.class.getName() + ".allowed";

    private UnmaskContext() {
    }

    /** 允许本次响应输出明文。调用者没有 {@code data:unmask} 时抛 {@link AccessDeniedException}(403)。 */
    public static void allow() {
        if (!hasPermission()) {
            throw new AccessDeniedException("缺少权限 " + PERMISSION);
        }
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (attributes == null) {
            throw new IllegalStateException("UnmaskContext.allow() 只能在 Web 请求内调用");
        }
        attributes.setAttribute(ATTRIBUTE, Boolean.TRUE, RequestAttributes.SCOPE_REQUEST);
    }

    static boolean allowed() {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        return attributes != null
                && Boolean.TRUE.equals(attributes.getAttribute(ATTRIBUTE, RequestAttributes.SCOPE_REQUEST))
                && hasPermission();
    }

    private static boolean hasPermission() {
        return CurrentUser.principal().map(p -> p.permissions().contains(PERMISSION)).orElse(false);
    }
}
