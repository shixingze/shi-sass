package com.shi.saas.module.system.spi;

import java.util.Set;

/**
 * 运行时补充权限点(架构文档 4.3)。用于角色/菜单模型表达不了的情况,例如:
 * 外部系统按项目授权、按组织架构同步的临时权限、跨租户协作带来的只读权限。
 *
 * <p>执行时机:登录时、以及权限版本号变化后重载权限时(角色/套餐/菜单变更触发)。
 * 因此本方法会被反复调用,必须便宜且无副作用。
 *
 * <p><b>安全约定(必须遵守)</b>:
 * <ul>
 *   <li>只返回<b>权限标识</b>(如 {@code contract:order:list}),不要返回 {@code TENANT:} / {@code PLATFORM:}
 *       这类越权捷径;核心只把返回值当普通权限点用,但错误授权就是提权;</li>
 *   <li>返回值必须来自可信来源(库里的授权表、已验签的令牌),不能直接来自请求参数;</li>
 *   <li>返回 null 或空集合表示不补充;</li>
 *   <li>抛异常会导致本次权限加载失败(用户无法登录或无法刷新权限),不要用异常做控制流。</li>
 * </ul>
 *
 * <p>核心会把补充项记一条 info 日志(带了几个、来自哪个实现),便于排查"为什么他有这个权限"。
 */
@FunctionalInterface
public interface PermissionContributor {

    /** @return 追加的权限标识;null/空表示不补充 */
    Set<String> contribute(PermissionContext context);
}
