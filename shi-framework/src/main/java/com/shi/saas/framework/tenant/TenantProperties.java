package com.shi.saas.framework.tenant;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

/** 多租户配置。 */
@Getter
@Setter
@ConfigurationProperties(prefix = "shi.tenant")
public class TenantProperties {

    /** 租户列名。 */
    private String column = "tenant_id";

    /**
     * 不隔离租户的全局表。其余表默认受租户隔离。
     * 扩展项目新增全局表时在此追加(需评审)。
     */
    private List<String> ignoreTables = new ArrayList<>(List.of(
            "sys_tenant",
            "sys_tenant_package",
            "sys_package_menu",
            "sys_menu",
            "sys_dict_type",
            "sys_dict_data",
            // 定时任务由平台统一管理,不属于任何租户
            "sys_job",
            "sys_job_log"));
}
