package com.shi.saas.framework.dataclass;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 在字段(或 record 组件)上声明数据级别:一次声明,各出口统一处理。
 *
 * <table>
 *   <tr><th>出口</th><th>处理</th></tr>
 *   <tr><td>接口响应</td><td>CONFIDENTIAL / RESTRICTED 的 String 属性默认脱敏(Jackson,{@link DataClassSerializerModifier});
 *       只有调用 {@link UnmaskContext#allow()} 的专门接口(需 {@code data:unmask} 并写审计)才返回明文</td></tr>
 *   <tr><td>审计</td><td>{@code AuditDiff}:RESTRICTED 只记"已变更",CONFIDENTIAL 记脱敏值</td></tr>
 *   <tr><td>加密存储</td><td>需要加密的列用 {@code @TableField(typeHandler = EncryptedTypeHandler.class)}</td></tr>
 * </table>
 *
 * 应用在<b>响应 DTO</b>和<b>实体</b>两处:实体用于审计,响应 DTO 用于脱敏。名称含 password、mobile、email 等的 String
 * 字段漏标会让架构测试失败(见 shi-test 的 {@code SensitiveFieldArchRule})。
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.FIELD, ElementType.RECORD_COMPONENT})
public @interface DataClass {

    Level value() default Level.INTERNAL;

    /** 审计「变更历史」里显示的字段名,为空时用字段名。 */
    String label() default "";

    /** 脱敏方式,只对 CONFIDENTIAL / RESTRICTED 生效。 */
    MaskType mask() default MaskType.DEFAULT;
}
