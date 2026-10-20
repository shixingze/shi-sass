package com.shi.saas.framework.security;

import java.util.Optional;

/**
 * 权限版本变化时,基于最新数据重新生成登录主体。由系统模块实现(顺带检查账号是否仍然可用);
 * 没有提供实现时退回到只用 {@link AuthorizationLoader} 刷新权限。
 * <p>返回空表示账号已被停用或删除,调用方会立即结束该会话。
 */
@FunctionalInterface
public interface PrincipalRefresher {

    Optional<ShiPrincipal> refresh(ShiPrincipal current);
}
