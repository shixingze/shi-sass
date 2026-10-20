package com.shi.saas.framework.security;

/** 执行者类型,与审计表 actor_type 对应。 */
public enum ActorType {

    USER(1),
    SYSTEM(2),
    /** AI 代理(预留,后续版本启用)。 */
    AGENT(3);

    private final int code;

    ActorType(int code) {
        this.code = code;
    }

    public int code() {
        return code;
    }
}
