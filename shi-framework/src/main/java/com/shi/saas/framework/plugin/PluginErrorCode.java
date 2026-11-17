package com.shi.saas.framework.plugin;

import com.shi.saas.common.api.ErrorCode;

/**
 * 插件相关的错误码(4xxx 段:业务模块自分配)。
 */
public enum PluginErrorCode implements ErrorCode {

    /**
     * 请求落在某个插件的接口命名空间下,但该插件当前没有安装(没放进 plugins/,或者已被移除)。
     * 以 HTTP 404 下发:功能确实不存在了,不该伪装成服务故障。
     */
    MODULE_CLOSED(4404, "请求的模块已关闭");

    private final int code;
    private final String message;

    PluginErrorCode(int code, String message) {
        this.code = code;
        this.message = message;
    }

    @Override
    public int code() {
        return code;
    }

    @Override
    public String message() {
        return message;
    }
}
