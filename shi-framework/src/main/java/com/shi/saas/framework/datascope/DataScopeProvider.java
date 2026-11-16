package com.shi.saas.framework.datascope;

/**
 * 自定义数据范围扩展点(架构文档 4.3、7)。内置规则只覆盖"全部 / 本部门 / 本部门及下级 / 仅本人 / 自定义部门集合"
 * 这五种,遇到"按项目组""按分管领导""按客户归属"这类规则时实现本接口补充。
 *
 * <p>实现方式:声明为 Spring Bean 即生效。
 * <pre>{@code
 * @Component
 * public class ProjectMemberScopeProvider implements DataScopeProvider {
 *     @Override
 *     public String additionalCondition(DataScopeRequest request) {
 *         if (!"sys_user".equals(request.table())) {
 *             return null;
 *         }
 *         return request.column("dept_id") + " IN (SELECT dept_id FROM ext_project_member"
 *                 + " WHERE tenant_id = " + request.tenantId() + " AND user_id = " + request.userId() + ")";
 *     }
 * }
 * }</pre>
 *
 * <p><b>安全约定(必须遵守)</b>:
 * <ul>
 *   <li>返回值会直接拼进 SQL,因此<b>只能拼接来自登录主体、注解或数据库的数字与固定列名</b>;
 *       任何请求参数、Header、请求体内容都不得进入返回值——否则就是注入面;</li>
 *   <li>返回的条件与内置规则是 <b>OR</b> 关系,语义是"扩大可见范围";要收窄请在业务查询里写条件,
 *       不要指望扩展点做减法(否则一条错误的 OR 会把越权藏起来);</li>
 *   <li>返回 null 或空白表示不参与;抛异常会导致本次查询失败(fail closed),不要用异常做分支判断;</li>
 *   <li>同一张表可以有多个 Provider,条件之间也是 OR。</li>
 * </ul>
 */
@FunctionalInterface
public interface DataScopeProvider {

    /**
     * @return 追加的 SQL 条件片段,例如 {@code "u.dept_id IN (1, 2)"};{@code null}/空白表示不追加
     */
    String additionalCondition(DataScopeRequest request);
}
