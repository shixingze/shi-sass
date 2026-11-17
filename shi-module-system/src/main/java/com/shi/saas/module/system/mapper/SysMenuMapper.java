package com.shi.saas.module.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.shi.saas.module.system.entity.SysMenu;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.Collection;
import java.util.List;

public interface SysMenuMapper extends BaseMapper<SysMenu> {

    /**
     * 属于"当前没有生效的插件"的权限点(没装,或被配置停用)。
     *
     * <p>用途:权限加载时把这些权限点从快照里减掉——模块都下线了,它的按钮权限不该还算数
     * (否则角色授权界面、权限诊断里会一直挂着一堆点不开的权限)。
     *
     * @param enabledPluginIds 当前真正生效的插件;为空表示一个都没有,那么所有插件权限都算关闭
     */
    @Select("""
            <script>
            SELECT DISTINCT permission
              FROM sys_menu
             WHERE deleted = 0 AND status = 0 AND plugin_id IS NOT NULL
               AND permission IS NOT NULL AND permission != ''
            <if test="enabledPluginIds != null and enabledPluginIds.size() > 0">
               AND plugin_id NOT IN
               <foreach collection="enabledPluginIds" item="id" open="(" separator="," close=")">#{id}</foreach>
            </if>
            </script>
            """)
    List<String> selectPermissionsOfClosedPlugins(@Param("enabledPluginIds") Collection<String> enabledPluginIds);
}
