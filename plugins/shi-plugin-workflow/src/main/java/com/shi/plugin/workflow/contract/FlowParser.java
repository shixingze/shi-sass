package com.shi.plugin.workflow.contract;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 契约的读写入口。所有 JSON 进出引擎都走这里,保证"只有一种解析方式"。
 *
 * <p>未知字段一律忽略({@link com.fasterxml.jackson.annotation.JsonIgnoreProperties}),并原样保留在
 * {@code extensions} 里——这样别的项目往流程里塞私有字段,本引擎不会因为"看不懂"而拒绝保存。
 */
@Component
public class FlowParser {

    private final ObjectMapper objectMapper;

    public FlowParser(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public FlowDefinition parse(String json) {
        if (json == null || json.isBlank()) {
            throw new IllegalArgumentException("流程内容为空");
        }
        try {
            FlowDefinition definition = objectMapper.readValue(json, FlowDefinition.class);
            if (definition.nodes().isEmpty()) {
                throw new IllegalArgumentException("流程里没有任何节点");
            }
            return definition;
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("流程 JSON 解析失败:" + e.getOriginalMessage(), e);
        }
    }

    /** 规范化输出(用于落库快照与导出)。 */
    public String write(FlowDefinition definition) {
        try {
            return objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(definition);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("流程 JSON 序列化失败", e);
        }
    }

    /** 读取流程变量(落库格式是 JSON 对象,空值视为空表)。 */
    public Map<String, Object> readMap(String json) {
        if (json == null || json.isBlank()) {
            return new LinkedHashMap<>();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<Map<String, Object>>() {
            });
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("JSON 解析失败", e);
        }
    }

    public String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("JSON 序列化失败", e);
        }
    }
}
