package com.shi.plugin.workflow.contract;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * 流程变量声明。引擎不强制校验类型,它是给设计器与业务表单用的"说明书":
 * 新增任务节点时可以据此渲染表单,发起流程时可以据此做必填校验。
 *
 * @param key      变量名
 * @param name     展示名
 * @param type     string / number / boolean / date / object
 * @param required 发起时是否必填
 * @param remark   备注
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record FlowVariable(String key,
                           String name,
                           String type,
                           Boolean required,
                           String remark) {

    public FlowVariable {
        type = type == null ? "string" : type;
        required = required != null && required;
    }
}
