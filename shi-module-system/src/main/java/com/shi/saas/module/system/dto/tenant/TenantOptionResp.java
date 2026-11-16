package com.shi.saas.module.system.dto.tenant;

/**
 * 登录页租户下拉的选项:只有编码和名称,不含任何业务字段。
 * 该接口未登录即可访问,只返回启用中的租户。
 */
public record TenantOptionResp(String code, String name) {
}
