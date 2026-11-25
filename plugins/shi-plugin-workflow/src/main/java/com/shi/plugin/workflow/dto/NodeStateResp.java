package com.shi.plugin.workflow.dto;

/**
 * 节点进度状态。
 *
 * @param nodeId 节点 id
 * @param status completed(已经走过)/ current(当前停留)/ pending(还没到)
 */
public record NodeStateResp(String nodeId, String status) {
}
