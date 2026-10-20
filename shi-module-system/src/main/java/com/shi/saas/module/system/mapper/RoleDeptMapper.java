package com.shi.saas.module.system.mapper;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.Collection;
import java.util.List;

/** 角色-部门关系表(自定义数据范围):租户条件由拦截器追加。 */
public interface RoleDeptMapper {

    @Select("SELECT dept_id FROM sys_role_dept WHERE role_id = #{roleId}")
    List<Long> selectDeptIds(@Param("roleId") Long roleId);

    @Delete("DELETE FROM sys_role_dept WHERE role_id = #{roleId}")
    int deleteByRoleId(@Param("roleId") Long roleId);

    @Insert("""
            <script>
            INSERT INTO sys_role_dept (tenant_id, role_id, dept_id) VALUES
            <foreach collection="deptIds" item="deptId" separator=",">(#{tenantId}, #{roleId}, #{deptId})</foreach>
            </script>
            """)
    int insertBatch(@Param("tenantId") Long tenantId, @Param("roleId") Long roleId,
                    @Param("deptIds") Collection<Long> deptIds);
}
