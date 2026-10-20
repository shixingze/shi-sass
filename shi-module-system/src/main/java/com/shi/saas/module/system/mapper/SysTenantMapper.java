package com.shi.saas.module.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.shi.saas.module.system.entity.SysTenant;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.Collection;
import java.util.List;

public interface SysTenantMapper extends BaseMapper<SysTenant> {

    /** 每个套餐被多少个(未删除的)租户使用,列表页一次查出。 */
    @Select("""
            <script>
            SELECT package_id AS packageId, COUNT(*) AS total FROM sys_tenant
             WHERE deleted = 0 AND package_id IN
            <foreach collection="packageIds" item="id" open="(" separator="," close=")">#{id}</foreach>
             GROUP BY package_id
            </script>
            """)
    List<PackageUsage> countByPackages(@Param("packageIds") Collection<Long> packageIds);

    class PackageUsage {
        private Long packageId;
        private Long total;

        public Long getPackageId() {
            return packageId;
        }

        public void setPackageId(Long packageId) {
            this.packageId = packageId;
        }

        public Long getTotal() {
            return total;
        }

        public void setTotal(Long total) {
            this.total = total;
        }
    }
}
