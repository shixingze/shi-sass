package com.shi.saas.module.system.mapper;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.Collection;
import java.util.List;

/** 套餐-菜单(全局表):套餐是租户能获得的权限上限。 */
public interface PackageMenuMapper {

    @Select("SELECT menu_id FROM sys_package_menu WHERE package_id = #{packageId}")
    List<Long> selectMenuIds(@Param("packageId") Long packageId);

    @Select("SELECT package_id FROM sys_package_menu WHERE menu_id = #{menuId}")
    List<Long> selectPackageIds(@Param("menuId") Long menuId);

    @Delete("DELETE FROM sys_package_menu WHERE package_id = #{packageId}")
    int deleteByPackageId(@Param("packageId") Long packageId);

    @Delete("DELETE FROM sys_package_menu WHERE menu_id = #{menuId}")
    int deleteByMenuId(@Param("menuId") Long menuId);

    @Insert("""
            <script>
            INSERT INTO sys_package_menu (package_id, menu_id) VALUES
            <foreach collection="menuIds" item="menuId" separator=",">(#{packageId}, #{menuId})</foreach>
            </script>
            """)
    int insertBatch(@Param("packageId") Long packageId, @Param("menuIds") Collection<Long> menuIds);
}
