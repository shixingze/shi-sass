package com.shi.plugin.workflow;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shi.plugin.workflow.contract.FlowDefinition;
import com.shi.plugin.workflow.contract.FlowIssue;
import com.shi.plugin.workflow.contract.FlowParser;
import com.shi.plugin.workflow.contract.FlowValidator;
import com.shi.plugin.workflow.demo.DefaultFlows;
import com.shi.plugin.workflow.engine.ExpressionEvaluator;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 契约与表达式的纯单元测试:不连数据库,只验证"这份 JSON 能被读懂、能被校验、条件能被安全求值"。
 *
 * <p>这三个点是插件能否被别的项目直接拿去用的关键——契约解析、校验规则、表达式沙箱。
 */
class FlowContractTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final FlowParser parser = new FlowParser(objectMapper);
    private final FlowValidator validator = new FlowValidator();
    private final ExpressionEvaluator evaluator = new ExpressionEvaluator();

    @Test
    void builtInLeaveFlowIsParseableAndValid() {
        FlowDefinition definition = parser.parse(DefaultFlows.LEAVE_APPROVAL);

        assertEquals(DefaultFlows.LEAVE_KEY, definition.key());
        assertEquals(5, definition.nodes().size());
        assertEquals(5, definition.edges().size());

        List<FlowIssue> issues = validator.validate(definition);
        assertTrue(issues.isEmpty(), () -> "内置流程应当零问题,实际:" + issues);
    }

    @Test
    void parseThenWriteRoundTrips() {
        FlowDefinition definition = parser.parse(DefaultFlows.LEAVE_APPROVAL);
        String written = parser.write(definition);
        FlowDefinition again = parser.parse(written);

        assertEquals(definition.key(), again.key());
        assertEquals(definition.nodes().size(), again.nodes().size());
        assertEquals(definition.edges().size(), again.edges().size());
    }

    @Test
    void validatorRejectsFlowWithoutStartNode() {
        String json = """
                {
                  "schemaVersion": "1.0",
                  "key": "broken",
                  "nodes": [
                    { "id": "t1", "type": "userTask", "name": "审批", "props": { "assignee": "role:manager" } }
                  ],
                  "edges": []
                }
                """;
        List<FlowIssue> issues = validator.validate(parser.parse(json));
        assertFalse(issues.isEmpty());
        assertTrue(issues.stream().anyMatch(issue -> issue.message().contains("开始节点")));
    }

    @Test
    void expressionEvaluatesVariablesAndStarter() {
        Map<String, Object> variables = new HashMap<>();
        variables.put("days", 5);

        assertTrue(evaluator.evaluate("vars.days > 3", variables, 1001L, "leave", "1"));
        assertTrue(evaluator.evaluate("days > 3", variables, 1001L, "leave", "1"));
        assertTrue(evaluator.evaluate("starter == 1001", variables, 1001L, "leave", "1"));
        assertFalse(evaluator.evaluate("vars.days > 10", variables, 1001L, "leave", "1"));
    }

    @Test
    void expressionSandboxBlocksTypeReference() {
        // 条件表达式来自设计器,是"可编辑的输入",必须挡掉 RCE 这条路:
        // SimpleEvaluationContext 不支持 T(...) 类型引用,求值会失败而不是执行。
        Map<String, Object> variables = new HashMap<>();
        variables.put("days", 1);
        assertThrows(RuntimeException.class,
                () -> evaluator.evaluate("T(java.lang.Runtime).getRuntime().exec('echo hacked')",
                        variables, 1L, null, null));
    }
}
