package com.shi.plugin.workflow.engine;

/** 自定义节点执行完之后的指令。 */
public enum NodeSignal {

    /** 沿出边继续推进。 */
    ADVANCE,

    /** 停在这个节点等外部事件(例如人工干预),不生成待办。 */
    WAIT,

    /** 结束当前令牌。 */
    COMPLETE
}
