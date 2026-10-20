package com.shi.saas.module.system.mapper;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 授权查询(只读)。租户条件由拦截器自动追加到 sys_user_role / sys_role / sys_role_menu / sys_role_dept;
 * sys_menu 与 sys_package_menu 是全局表,不受租户拦截。
 */
public interface RbacMapper {

    /**
     * 用户的有效权限点 = 用户所有"启用且未删除"角色的菜单权限 ∩ 租户套餐包含的菜单。
     * 套餐是上限:即使角色里残留了套餐之外的菜单(例如套餐被收缩),也不会生效。
     */
    @Select("""
            SELECT DISTINCT m.permission
              FROM sys_user_role ur
              JOIN sys_role r ON r.id = ur.role_id AND r.deleted = 0 AND r.status = 0
              JOIN sys_role_menu rm ON rm.role_id = r.id
              JOIN sys_menu m ON m.id = rm.menu_id AND m.deleted = 0 AND m.status = 0
              JOIN sys_package_menu pm ON pm.menu_id = m.id AND pm.package_id = #{packageId}
             WHERE ur.user_id = #{userId} AND m.permission IS NOT NULL AND m.permission <> ''
            """)
    List<String> selectPermissions(@Param("userId") Long userId, @Param("packageId") Long packageId);

    /**
     * 某个角色(假如启用)能带来的权限点 = 角色菜单 ∩ 套餐菜单。用于"不能授予自己没有的权限"的校验,
     * 所以不看角色当前是否启用:停用的角色一旦被重新启用,同样会带来这些权限。
     */
    @Select("""
            SELECT DISTINCT m.permission
              FROM sys_role_menu rm
              JOIN sys_menu m ON m.id = rm.menu_id AND m.deleted = 0 AND m.status = 0
              JOIN sys_package_menu pm ON pm.menu_id = m.id AND pm.package_id = #{packageId}
             WHERE rm.role_id = #{roleId} AND m.permission IS NOT NULL AND m.permission <> ''
            """)
    List<String> selectRolePermissions(@Param("roleId") Long roleId, @Param("packageId") Long packageId);

    @Select("""
            SELECT r.id AS roleId, r.data_scope AS dataScope
              FROM sys_user_role ur
              JOIN sys_role r ON r.id = ur.role_id AND r.deleted = 0 AND r.status = 0
             WHERE ur.user_id = #{userId}
            """)
    List<RoleScope> selectRoleScopes(@Param("userId") Long userId);

    @Select("""
            <script>
            SELECT DISTINCT dept_id FROM sys_role_dept
             WHERE role_id IN
            <foreach collection="roleIds" item="id" open="(" separator="," close=")">#{id}</foreach>
            </script>
            """)
    List<Long> selectCustomDeptIds(@Param("roleIds") List<Long> roleIds);

    /** 角色的数据范围行。 */
    class RoleScope {
        private Long roleId;
        private Integer dataScope;

        public Long getRoleId() {
            return roleId;
        }

        public void setRoleId(Long roleId) {
            this.roleId = roleId;
        }

        public Integer getDataScope() {
            return dataScope;
        }

        public void setDataScope(Integer dataScope) {
            this.dataScope = dataScope;
        }
    }
}
