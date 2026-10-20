package com.shi.saas.framework.security;

import com.shi.saas.common.api.CommonErrorCode;
import com.shi.saas.common.api.ShiException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Optional;

/** 读取当前登录主体的静态入口。 */
public final class CurrentUser {

    private CurrentUser() {
    }

    public static Optional<ShiPrincipal> principal() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.isAuthenticated()
                && authentication.getPrincipal() instanceof ShiPrincipal principal) {
            return Optional.of(principal);
        }
        return Optional.empty();
    }

    /** 当前登录主体;取不到按未登录处理(401)。需要登录才能执行的业务代码用这个。 */
    public static ShiPrincipal require() {
        return principal().orElseThrow(() -> new ShiException(CommonErrorCode.UNAUTHORIZED));
    }

    public static Optional<Long> userId() {
        return principal().map(ShiPrincipal::userId);
    }
}
