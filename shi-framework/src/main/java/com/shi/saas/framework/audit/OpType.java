package com.shi.saas.framework.audit;

/** 操作类型,与审计表 op_type 对应。 */
public enum OpType {

    ADD(1),
    UPDATE(2),
    DELETE(3),
    OTHER(4);

    private final int code;

    OpType(int code) {
        this.code = code;
    }

    public int code() {
        return code;
    }
}
