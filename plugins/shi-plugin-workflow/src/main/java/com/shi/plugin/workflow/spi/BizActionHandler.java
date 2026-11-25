package com.shi.plugin.workflow.spi;

import com.shi.plugin.workflow.engine.BizActionContext;

/**
 * 业务回调 SPI —— 业务模块唯一需要实现的东西。
 *
 * <p>实现后注册为 Spring Bean,在流程节点上写 {@code "onEnter": "leaveBizHandler"} 即可被调用。
 * 业务代码里不会出现任何引擎 API,换引擎、换版本都不需要改这里。
 */
public interface BizActionHandler {

    /** 只读上下文,业务方返回后引擎继续推进;抛异常则整体回滚。 */
    void handle(BizActionContext context);
}
