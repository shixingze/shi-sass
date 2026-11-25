package com.shi.plugin.workflow.engine;

import com.shi.saas.common.api.CommonErrorCode;
import com.shi.saas.common.api.ShiException;
import org.springframework.expression.AccessException;
import org.springframework.expression.EvaluationContext;
import org.springframework.expression.ExpressionParser;
import org.springframework.expression.PropertyAccessor;
import org.springframework.expression.TypedValue;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.expression.spel.support.DataBindingPropertyAccessor;
import org.springframework.expression.spel.support.SimpleEvaluationContext;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

/**
 * 条件表达式求值(SpEL)。
 *
 * <p>刻意使用 {@link SimpleEvaluationContext} 而不是 {@code StandardEvaluationContext}:
 * 后者允许 {@code T(java.lang.Runtime).getRuntime()} 这类类型引用,一条流程配置就能变成远程代码执行。
 * SimpleEvaluationContext 只做只读属性访问与比较运算,足以覆盖"金额 > 1000""days >= 3"这类条件。
 *
 * <p>可用变量:{@code vars}(流程变量 Map)、{@code starter}(发起人 id)、{@code bizType}、{@code bizId}。
 * 写法两种都支持:{@code vars.amount > 1000} 或 {@code amount > 1000}(根对象就是变量表)。
 */
@Component
public class ExpressionEvaluator {

    private final ExpressionParser parser = new SpelExpressionParser();

    public boolean evaluate(String expression, Map<String, Object> variables, Long starterId,
                            String bizType, String bizId) {
        // 根对象把"系统上下文 + 业务变量"摊平:业务变量本身在根上,同时再挂一个 vars 子表。
        // 于是 `days > 3` 与 `vars.days > 3` 两种写法等价,#vars 形式也保留给习惯写变量的同学。
        Map<String, Object> root = new HashMap<>(variables);
        root.put("vars", variables);
        root.put("starter", starterId);
        root.put("bizType", bizType);
        root.put("bizId", bizId);
        EvaluationContext context = SimpleEvaluationContext
                // SimpleEvaluationContext 不带 Map 访问器(Map 的 key 不会当成属性读),
                // 自己补一个只读的:既能写 `vars.days`,也不会打开方法调用/类型引用这两条口子。
                .forPropertyAccessors(new ReadOnlyMapPropertyAccessor(), DataBindingPropertyAccessor.forReadOnlyAccess())
                .withRootObject(root)
                .build();
        context.setVariable("vars", variables);
        context.setVariable("starter", starterId);
        context.setVariable("bizType", bizType);
        context.setVariable("bizId", bizId);
        try {
            Boolean result = parser.parseExpression(expression).getValue(context, Boolean.class);
            return result != null && result;
        } catch (ShiException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new ShiException(CommonErrorCode.BAD_REQUEST,
                    "条件表达式求值失败[" + expression + "]:" + e.getMessage());
        }
    }

    /** 只读 Map 属性访问器:让 `map.key` 这种写法在 SimpleEvaluationContext 下可用,且不提供写与方法调用。 */
    private static final class ReadOnlyMapPropertyAccessor implements PropertyAccessor {

        @Override
        public Class<?>[] getSpecificTargetClasses() {
            return new Class<?>[]{Map.class};
        }

        @Override
        public boolean canRead(EvaluationContext context, Object target, String name) {
            return target instanceof Map<?, ?> map && map.containsKey(name);
        }

        @Override
        public TypedValue read(EvaluationContext context, Object target, String name) {
            return new TypedValue(((Map<?, ?>) target).get(name));
        }

        @Override
        public boolean canWrite(EvaluationContext context, Object target, String name) {
            return false;
        }

        @Override
        public void write(EvaluationContext context, Object target, String name, Object newValue)
                throws AccessException {
            throw new AccessException("流程变量在条件表达式中只读");
        }
    }
}
