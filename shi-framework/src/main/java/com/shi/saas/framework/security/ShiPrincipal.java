package com.shi.saas.framework.security;

import org.springframework.security.core.AuthenticatedPrincipal;

import java.io.Serializable;
import java.security.Principal;
import java.util.Set;

/**
 * 登录主体(架构文档第 6.1 节)。所有操作都带有"谁、代表谁"的信息:
 * 视角预览、跨租户切换、AI 代理等场景由 {@code onBehalfOf} / {@code delegationId} 承载,1.0 只使用 USER 与 SYSTEM。
 * <p>name = "租户ID:用户ID",全局唯一,同时作为 Spring Session 的 principal 索引(用于踢人、限制并发会话)。
 * 本对象会被序列化进 Redis 会话,请保持字段可序列化且不要放入大对象。
 * <p>{@code permVersion} 是加载权限时的"权限版本号"(见 {@link PermissionVersionService}):
 * 与 Redis 中的当前版本不一致时,请求会触发权限重载,实现角色/套餐变更后在线用户无需重新登录。null 表示不参与版本比对(测试主体)。
 */
public record ShiPrincipal(
        long tenantId,
        ActorType actorType,
        long actorId,
        Long onBehalfOf,
        Long delegationId,
        String username,
        String nickname,
        Long deptId,
        boolean mustChangePassword,
        Set<String> permissions,
        DataScopeGrant dataScope,
        String permVersion) implements AuthenticatedPrincipal, Principal, Serializable {

    public ShiPrincipal {
        permissions = Set.copyOf(permissions);
    }

    /** 普通用户登录主体。 */
    public static ShiPrincipal ofUser(long tenantId, long userId, String username, String nickname, Long deptId,
                                      boolean mustChangePassword, Set<String> permissions, DataScopeGrant dataScope) {
        return new ShiPrincipal(tenantId, ActorType.USER, userId, null, null,
                username, nickname, deptId, mustChangePassword, permissions, dataScope, null);
    }

    public ShiPrincipal withMustChangePassword(boolean value) {
        return new ShiPrincipal(tenantId, actorType, actorId, onBehalfOf, delegationId,
                username, nickname, deptId, value, permissions, dataScope, permVersion);
    }

    public ShiPrincipal withAuthorization(Set<String> newPermissions, DataScopeGrant newDataScope) {
        return new ShiPrincipal(tenantId, actorType, actorId, onBehalfOf, delegationId,
                username, nickname, deptId, mustChangePassword, newPermissions, newDataScope, permVersion);
    }

    public ShiPrincipal withPermVersion(String version) {
        return new ShiPrincipal(tenantId, actorType, actorId, onBehalfOf, delegationId,
                username, nickname, deptId, mustChangePassword, permissions, dataScope, version);
    }

    /** 权限重载:用户资料(昵称、所属部门)与授权一起刷新,部门变化会改变数据范围的计算结果。 */
    public ShiPrincipal refreshed(String newNickname, Long newDeptId,
                                  Set<String> newPermissions, DataScopeGrant newDataScope) {
        return new ShiPrincipal(tenantId, actorType, actorId, onBehalfOf, delegationId,
                username, newNickname, newDeptId, mustChangePassword, newPermissions, newDataScope, permVersion);
    }

    /** 个人资料变更:只更新展示信息,授权与权限版本保持不变。 */
    public ShiPrincipal withProfile(String newNickname, Long newDeptId) {
        return new ShiPrincipal(tenantId, actorType, actorId, onBehalfOf, delegationId,
                username, newNickname, newDeptId, mustChangePassword, permissions, dataScope, permVersion);
    }

    public long userId() {
        return actorId;
    }

    public static String nameOf(long tenantId, long userId) {
        return tenantId + ":" + userId;
    }

    @Override
    public String getName() {
        return nameOf(tenantId, actorId);
    }

    /** 不输出权限集合等内容,避免日志泄漏。 */
    @Override
    public String toString() {
        return "ShiPrincipal[" + getName() + "," + actorType + "]";
    }
}
