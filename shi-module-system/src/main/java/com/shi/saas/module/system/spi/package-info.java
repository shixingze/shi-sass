/**
 * 稳定契约:扩展点(SPI)。
 *
 * <p>实现方式统一为「声明为 Spring Bean 即生效」,不需要注册、不需要配置文件:
 * <pre>{@code
 * @Component
 * public class MyTenantInitializer implements TenantInitializer {
 *     @Override public void initialize(TenantCreatedEvent tenant) { ... }
 * }
 * }</pre>
 *
 * <p>约定:
 * <ul>
 *   <li>核心永远不依赖扩展的实现;没有实现时功能照常,只是缺少那一段扩展行为;</li>
 *   <li>扩展点抛异常时的语义各不相同,逐个接口的 javadoc 里写明(有的回滚整个事务,有的只记日志);</li>
 *   <li>实现里访问租户表必须使用核心提供的租户上下文,不要自己拼 {@code tenant_id} 条件;</li>
 *   <li>同一扩展点有多个实现时按 Bean 顺序(可用 {@code @Order})全部执行。</li>
 * </ul>
 */
package com.shi.saas.module.system.spi;
