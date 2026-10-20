package com.shi.saas.module.system.mapper;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.Collection;
import java.util.List;

/** 用户-角色关系表(复合主键、无公共字段):不建实体,用注解 Mapper 访问,租户条件由拦截器追加。 */
public interface UserRoleMapper {

    @Insert("INSERT INTO sys_user_role (tenant_id, user_id, role_id) VALUES (#{tenantId}, #{userId}, #{roleId})")
    int insert(@Param("tenantId") Long tenantId, @Param("userId") Long userId, @Param("roleId") Long roleId);

    @Insert("""
            <script>
            INSERT INTO sys_user_role (tenant_id, user_id, role_id) VALUES
            <foreach collection="roleIds" item="roleId" separator=",">(#{tenantId}, #{userId}, #{roleId})</foreach>
            </script>
            """)
    int insertBatch(@Param("tenantId") Long tenantId, @Param("userId") Long userId,
                    @Param("roleIds") Collection<Long> roleIds);

    @Delete("DELETE FROM sys_user_role WHERE user_id = #{userId}")
    int deleteByUserId(@Param("userId") Long userId);

    @Select("SELECT role_id FROM sys_user_role WHERE user_id = #{userId}")
    List<Long> selectRoleIds(@Param("userId") Long userId);

    @Select("SELECT COUNT(*) FROM sys_user_role WHERE role_id = #{roleId}")
    long countByRoleId(@Param("roleId") Long roleId);

    /** 一批用户的角色关系,用于列表页一次查出,避免 N+1。 */
    @Select("""
            <script>
            SELECT user_id AS userId, role_id AS roleId FROM sys_user_role
             WHERE user_id IN
            <foreach collection="userIds" item="id" open="(" separator="," close=")">#{id}</foreach>
            </script>
            """)
    List<UserRoleRow> selectByUserIds(@Param("userIds") Collection<Long> userIds);

    class UserRoleRow {
        private Long userId;
        private Long roleId;

        public Long getUserId() {
            return userId;
        }

        public void setUserId(Long userId) {
            this.userId = userId;
        }

        public Long getRoleId() {
            return roleId;
        }

        public void setRoleId(Long roleId) {
            this.roleId = roleId;
        }
    }
}
