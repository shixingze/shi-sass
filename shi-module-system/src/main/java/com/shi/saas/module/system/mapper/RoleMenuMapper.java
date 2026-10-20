package com.shi.saas.module.system.mapper;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.Collection;
import java.util.List;

/** 角色-菜单关系表(复合主键、无公共字段):租户条件由拦截器追加。 */
public interface RoleMenuMapper {

    @Select("SELECT menu_id FROM sys_role_menu WHERE role_id = #{roleId}")
    List<Long> selectMenuIds(@Param("roleId") Long roleId);

    @Delete("DELETE FROM sys_role_menu WHERE role_id = #{roleId}")
    int deleteByRoleId(@Param("roleId") Long roleId);

    /** 当前租户所有角色里的某个菜单(菜单被删除时清理)。 */
    @Delete("DELETE FROM sys_role_menu WHERE menu_id = #{menuId}")
    int deleteByMenuId(@Param("menuId") Long menuId);

    /**
     * 当前租户所有角色里超出套餐的菜单(套餐收缩、租户换套餐时清理)。
     * 即使不清理这些残留也不会生效(权限始终与套餐求交集),但留着会在套餐重新扩大时悄悄复活,所以直接删除。
     */
    @Delete("""
            DELETE FROM sys_role_menu
             WHERE menu_id NOT IN (SELECT menu_id FROM sys_package_menu WHERE package_id = #{packageId})
            """)
    int deleteOutsidePackage(@Param("packageId") Long packageId);

    @Insert("""
            <script>
            INSERT INTO sys_role_menu (tenant_id, role_id, menu_id) VALUES
            <foreach collection="menuIds" item="menuId" separator=",">(#{tenantId}, #{roleId}, #{menuId})</foreach>
            </script>
            """)
    int insertBatch(@Param("tenantId") Long tenantId, @Param("roleId") Long roleId,
                    @Param("menuIds") Collection<Long> menuIds);
}
