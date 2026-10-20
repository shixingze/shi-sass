package com.shi.saas.framework.datascope;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 标注在 <b>Mapper 方法</b>上,声明该查询按当前用户的数据范围过滤(架构文档第 7.2 节)。
 * <p>必须指明被过滤的表(table)——一条 SQL 里可能有多张表,只有指定的表会被追加条件,避免对关联表误加。
 * <p>规则:
 * <ul>
 *   <li>全部数据(1):不加条件;</li>
 *   <li>本部门及子部门(2)、仅本部门(3)、自定义部门(5):按 deptColumn 过滤;</li>
 *   <li>仅本人(4):按 userColumn 过滤;该表没有用户列(userColumn 为空)时,本人范围看不到任何数据;</li>
 *   <li>多个角色取并集;没有任何范围时看不到任何数据;</li>
 *   <li>没有登录主体且未显式绕过时,<b>看不到任何数据</b>(fail closed)。</li>
 * </ul>
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface DataScope {

    /** 被过滤的表名(与 SQL 中的表名一致,不带别名)。 */
    String table();

    /** 部门列。 */
    String deptColumn() default "dept_id";

    /** 创建人列;为空表示该表没有用户维度。 */
    String userColumn() default "created_by";
}
