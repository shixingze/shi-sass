package com.shi.plugin.workflow.dto;

import com.shi.plugin.workflow.contract.FlowIssue;

import java.util.List;

/**
 * 流程定义详情:给设计器加载用。
 *
 * @param definition 定义元信息
 * @param flowJson   当前草稿(没有草稿时回退到已发布快照)
 * @param publishedJson 已发布快照(用于对比)
 * @param issues     后端校验结果(前端也有一份等价校验,这里用于兜底)
 */
public record DefinitionDetailResp(DefinitionResp definition,
                                   String flowJson,
                                   String publishedJson,
                                   List<FlowIssue> issues) {
}
