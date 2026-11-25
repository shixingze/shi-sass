package com.shi.plugin.workflow.engine;

import com.shi.plugin.workflow.contract.FlowNode;
import com.shi.saas.common.api.CommonErrorCode;
import com.shi.saas.common.api.ShiException;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 把节点上的 {@code props.assignee} 解析成"谁来办"。
 *
 * <p>语法刻意做得短,因为它会被写进流程 JSON、也要被其它项目复用:
 * <pre>
 *   starter              发起人
 *   all                  所有人(候选人池)
 *   user:1001            指定用户
 *   role:manager         角色(候选人池,当前版本不校验角色归属)
 *   dept:2               部门(候选人池)
 *   expression:vars.x    SpEL 求值出一个用户 id
 * </pre>
 *
 * <p>这是 v1 的实现:角色/部门的候选人校验需要接宿主的人员模型,做成 {@code AssigneeResolver} 的
 * 另一个实现即可,引擎不需要改。
 */
@Component
public class AssigneeResolver {

    public ResolvedAssignee resolve(FlowNode node, Long starterId, String starterName,
                                    Map<String, Object> variables, ExpressionEvaluator evaluator) {
        String expr = node.str("assignee", "starter").trim();
        if (expr.isEmpty() || "starter".equals(expr)) {
            return new ResolvedAssignee(starterId, starterName, "starter");
        }
        if ("all".equals(expr)) {
            return new ResolvedAssignee(null, "所有人", "all");
        }
        if (expr.startsWith("user:")) {
            String value = expr.substring("user:".length());
            try {
                return new ResolvedAssignee(Long.parseLong(value), "用户 " + value, expr);
            } catch (NumberFormatException e) {
                throw new ShiException(CommonErrorCode.BAD_REQUEST, "办理人 user: 后面必须是用户 id:" + expr);
            }
        }
        if (expr.startsWith("role:")) {
            return new ResolvedAssignee(null, "角色 " + expr.substring("role:".length()), expr);
        }
        if (expr.startsWith("dept:")) {
            return new ResolvedAssignee(null, "部门 " + expr.substring("dept:".length()), expr);
        }
        if (expr.startsWith("expression:")) {
            String script = expr.substring("expression:".length());
            boolean matched = evaluator.evaluate(script, variables, starterId, null, null);
            if (!matched) {
                throw new ShiException(CommonErrorCode.BAD_REQUEST,
                        "审批人表达式没有匹配到任何人:" + script);
            }
            return new ResolvedAssignee(null, "表达式 " + script, expr);
        }
        throw new ShiException(CommonErrorCode.BAD_REQUEST, "办理人格式不正确:" + expr);
    }
}
