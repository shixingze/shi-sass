package com.shi.saas.framework.web;

import com.shi.saas.common.api.ErrorCode;

/**
 * 给"没有任何处理器接住"的请求一个更有意义的答复。
 *
 * <p>背景:请求打到一个<b>曾经存在、现在不存在</b>的功能上时,Spring 只会抛
 * {@code NoResourceFoundException},默认表现要么是 500 + 全栈错误日志,要么是没头没脑的 404。
 * 使用者看到的应该是一句能理解的话,运维看到的也不该是"未处理的异常"。
 *
 * <p>实现方声明为 Spring Bean 即生效,按 {@code @Order} 顺序询问;返回 null 表示"这条路径不归我解释"。
 * 框架自带的实现见 {@code com.shi.saas.framework.plugin.PluginNotFoundExplainer}(插件被卸载的场景)。
 *
 * <p>约定:
 * <ul>
 *   <li>只能返回<b>不泄漏内部结构</b>的提示:不要把"某个类不存在""某个 Bean 没注册"这类信息吐给客户端;</li>
 *   <li>返回的错误统一以 <b>HTTP 404</b> 下发(业务码可以是自己的),这样路径探测不会被误判成服务故障,
 *       监控也不会因为"功能下线"而报警;</li>
 *   <li>必须便宜:每次未命中请求都会调用一次。</li>
 * </ul>
 */
@FunctionalInterface
public interface NotFoundExplainer {

    /** @return 需要解释时返回给客户端的错误;不归本实现解释时返回 {@code null} */
    Explained explain(String path);

    /**
     * 解释结果。
     *
     * @param code    业务错误码
     * @param message 面向用户的提示(会原样返回给前端)
     */
    record Explained(ErrorCode code, String message) {

        public Explained {
            if (code == null || message == null || message.isBlank()) {
                throw new IllegalArgumentException("解释结果必须同时给出错误码与提示");
            }
        }
    }
}
