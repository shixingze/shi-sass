package com.shi.plugin.workflow.engine;

import com.shi.saas.common.api.CommonErrorCode;
import com.shi.saas.common.api.ShiException;
import com.shi.plugin.workflow.spi.BizActionHandler;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Component;

import java.lang.reflect.Method;
import java.util.Arrays;

/**
 * 业务动作分发器:把流程节点上的 {@code "bean#method"} 调成业务代码。
 *
 * <p>两条路由:
 * <ol>
 *   <li>Bean 实现了 {@link BizActionHandler} → 调 {@code handle(ctx)};</li>
 *   <li>否则找唯一一个"只接收 BizActionContext(或其父类型)"的公开方法 → 反射调用。</li>
 * </ol>
 * 这样业务方既可以写一个规范接口,也可以只在既有 Service 上挂一个方法,不必为流程重构代码。
 *
 * <p>业务方法抛出的运行时异常原样向上抛:它在同一个事务里,流程推进会被一起回滚——
 * 这正是"业务与流程同生共死"的实现方式。
 */
@Component
public class BizActionDispatcher {

    private final ApplicationContext applicationContext;

    public BizActionDispatcher(ApplicationContext applicationContext) {
        this.applicationContext = applicationContext;
    }

    public void dispatch(String reference, BizActionContext context) {
        if (reference == null || reference.isBlank()) {
            return;
        }
        String beanName = reference;
        String methodName = null;
        int hash = reference.indexOf('#');
        if (hash > 0) {
            beanName = reference.substring(0, hash);
            methodName = reference.substring(hash + 1);
        }

        Object bean;
        try {
            bean = applicationContext.getBean(beanName);
        } catch (RuntimeException e) {
            throw new ShiException(CommonErrorCode.INTERNAL_ERROR,
                    "流程配置的业务 Bean 不存在:" + beanName);
        }

        if (bean instanceof BizActionHandler handler) {
            handler.handle(context);
            return;
        }
        if (methodName == null || methodName.isBlank()) {
            throw new ShiException(CommonErrorCode.INTERNAL_ERROR,
                    "Bean[" + beanName + "]没有实现 BizActionHandler,请在配置里写成 bean#method");
        }
        final String targetBean = beanName;
        final String targetMethod = methodName;

        Method method = Arrays.stream(bean.getClass().getMethods())
                .filter(m -> m.getName().equals(targetMethod) && m.getParameterCount() == 1)
                .filter(m -> m.getParameterTypes()[0].isAssignableFrom(BizActionContext.class))
                .findFirst()
                .orElseThrow(() -> new ShiException(CommonErrorCode.INTERNAL_ERROR,
                        "Bean[" + targetBean + "]找不到方法 " + targetMethod + "(BizActionContext)"));
        try {
            method.invoke(bean, context);
        } catch (java.lang.reflect.InvocationTargetException e) {
            Throwable cause = e.getTargetException();
            if (cause instanceof RuntimeException runtime) {
                throw runtime;
            }
            throw new ShiException(CommonErrorCode.INTERNAL_ERROR,
                    "业务动作执行失败:" + reference + " - " + cause.getMessage());
        } catch (IllegalAccessException e) {
            throw new ShiException(CommonErrorCode.INTERNAL_ERROR,
                    "业务动作不可访问:" + reference);
        }
    }
}
