package com.shi.plugin.workflow.demo;

/**
 * 演示用的内置流程模板(请假审批)。
 *
 * <p>它同时是一份"契约长什么样"的活文档:节点表 + 边表、变量声明、业务回调、网关条件、默认分支。
 * 新建流程时前端也会用一份等价模板,所以空白创建出来的图一定可发布。
 */
public final class DefaultFlows {

    private DefaultFlows() {
    }

    public static final String LEAVE_KEY = "leave_approval";

    /** 发起 → 主管审批 → (天数 > 3)人事备案 → 结束。 */
    public static final String LEAVE_APPROVAL = """
            {
              "schemaVersion": "1.0",
              "key": "leave_approval",
              "name": "请假审批",
              "description": "部门主管审批;超过 3 天再走人事备案",
              "nodes": [
                { "id": "start", "type": "start", "name": "发起", "x": 80, "y": 170, "props": {} },
                { "id": "manager", "type": "userTask", "name": "部门主管审批", "x": 230, "y": 170,
                  "props": { "assignee": "role:manager", "formKey": "leave_form", "dueInHours": 24,
                             "bizActions": { "onEnter": "leaveBizHandler#handle" } } },
                { "id": "gw_days", "type": "exclusiveGateway", "name": "天数判断", "x": 450, "y": 170, "props": {} },
                { "id": "hr", "type": "userTask", "name": "人事备案", "x": 600, "y": 80,
                  "props": { "assignee": "role:hr", "dueInHours": 48,
                             "bizActions": { "onEnter": "leaveBizHandler#handle" } } },
                { "id": "end", "type": "end", "name": "结束", "x": 790, "y": 170,
                  "props": { "bizActions": { "onEnter": "leaveBizHandler#handle" } } }
              ],
              "edges": [
                { "id": "e1", "source": "start", "target": "manager", "name": "", "props": {} },
                { "id": "e2", "source": "manager", "target": "gw_days", "name": "同意", "props": {} },
                { "id": "e3", "source": "gw_days", "target": "hr", "name": "超过 3 天",
                  "props": { "condition": "vars.days > 3" } },
                { "id": "e4", "source": "gw_days", "target": "end", "name": "3 天以内",
                  "props": { "isDefault": true } },
                { "id": "e5", "source": "hr", "target": "end", "name": "", "props": {} }
              ],
              "variables": [
                { "key": "title", "name": "事由", "type": "string", "required": true },
                { "key": "days", "name": "请假天数", "type": "number", "required": true }
              ],
              "extensions": { "template": "leave_approval" }
            }
            """;
}
