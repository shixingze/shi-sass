package com.shi.saas.module.system.spi;

import java.util.Optional;

/**
 * 扩展登录方式(架构文档 4.3):验证码登录、企业微信/钉钉扫码、自有 SSO、硬件令牌等。
 *
 * <p>执行时机:账号密码校验<b>失败之后</b>、判定登录失败之前,按 Bean 顺序逐个询问。
 * 这样可以做到"密码登录照旧,扩展方式作为补充";也意味着本扩展点<b>不能让错误密码通过</b>——
 * 密码正确时根本不会走到这里。
 *
 * <p>实现约定:
 * <ul>
 *   <li>认同这次凭证就返回<b>本地已存在</b>的登录名;不认同返回 {@code Optional.empty()};
 *       不要返回 null;</li>
 *   <li>核心拿到登录名后会重新校验:用户存在、未停用、未锁定。扩展方只需要证明"这个请求代表这个人";</li>
 *   <li>耗时请自行控制:核心的登录限流(IP + 账号双维度)在这之前已经生效;</li>
 *   <li>抛异常会被记为 warn 并继续尝试下一个扩展点,不会变成登录失败以外的副作用;
 *       但真正的拒绝请返回 empty,不要用异常表达"凭证不对"。</li>
 * </ul>
 *
 * <p>示例(把一次性票据换成登录名):
 * <pre>{@code
 * @Component
 * public class SsoAuthenticator implements LoginAuthenticator {
 *     @Override
 *     public Optional<String> authenticate(LoginAttempt attempt) {
 *         String ticket = attempt.request().getHeader("X-Sso-Ticket");
 *         if (ticket == null) {
 *             return Optional.empty();
 *         }
 *         return ssoClient.verify(ticket).map(SsoUser::localUsername);
 *     }
 * }
 * }</pre>
 */
@FunctionalInterface
public interface LoginAuthenticator {

    /** @return 认证通过后的本地登录名;不适用或不通过时返回 {@link Optional#empty()} */
    Optional<String> authenticate(LoginAttempt attempt);
}
