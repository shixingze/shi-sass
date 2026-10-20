package com.shi.saas.module.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.shi.saas.framework.datascope.DataScope;
import com.shi.saas.module.system.entity.SysUser;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;

/**
 * 注意:注解里手写的 SQL 不会自动追加逻辑删除条件(租户条件由拦截器追加),所以必须自己写 deleted = 0。
 * 这些更新是原子的单条语句,避免"读-改-写"在并发登录失败时丢计数。
 * <p>管理端的查询(列表、按 id)带 {@link DataScope}:只能看到自己数据范围内的用户,范围外表现为"不存在"。
 * 这些查询<b>不选出 password 列</b>,密码哈希只在登录、改密流程里读取。
 */
public interface SysUserMapper extends BaseMapper<SysUser> {

    String SAFE_COLUMNS = "id, tenant_id, dept_id, username, nickname, email, mobile, avatar, status, "
            + "must_change_password, password_changed_at, failed_login_count, locked_until, last_login_at, "
            + "last_login_ip, remark, created_by, created_at, updated_by, updated_at, deleted, version";

    /** 本人范围按用户自身 id 判断("仅本人"只能看到自己)。关键字已在服务层转义 LIKE 通配符。 */
    @DataScope(table = "sys_user", deptColumn = "dept_id", userColumn = "id")
    @Select("<script>SELECT " + SAFE_COLUMNS + " FROM sys_user WHERE deleted = 0 "
            + "<if test='q.keyword != null'> AND (username LIKE CONCAT('%', #{q.keyword}, '%') "
            + "OR nickname LIKE CONCAT('%', #{q.keyword}, '%') OR mobile LIKE CONCAT('%', #{q.keyword}, '%')) </if>"
            + "<if test='q.deptId != null'> AND dept_id IN (SELECT id FROM sys_dept WHERE deleted = 0 "
            + "AND (id = #{q.deptId} OR ancestors LIKE CONCAT('%,', #{q.deptId}, ',%'))) </if>"
            + "<if test='q.status != null'> AND status = #{q.status} </if>"
            + "ORDER BY id DESC</script>")
    IPage<SysUser> selectVisiblePage(IPage<SysUser> page, @Param("q") UserFilter q);

    /** 防 IDOR:按 id 读取也必须经过数据范围。 */
    @DataScope(table = "sys_user", deptColumn = "dept_id", userColumn = "id")
    @Select("SELECT " + SAFE_COLUMNS + " FROM sys_user WHERE id = #{id} AND deleted = 0")
    SysUser selectVisibleById(@Param("id") Long id);

    /**
     * 持有内置租户管理员角色的账号(平台重置租户管理员密码用)。不带数据范围:调用方是平台管理员,
     * 隔离靠租户上下文(调用方必须在目标租户的 runAs 里执行)。
     */
    @Select("SELECT " + SAFE_COLUMNS + " FROM sys_user WHERE deleted = 0 AND id IN ("
            + "SELECT ur.user_id FROM sys_user_role ur JOIN sys_role r ON r.id = ur.role_id "
            + "WHERE r.deleted = 0 AND r.type = 1 AND r.code = #{roleCode}) ORDER BY id")
    java.util.List<SysUser> selectBuiltinAdmins(@Param("roleCode") String roleCode);

    @Update("UPDATE sys_user SET failed_login_count = failed_login_count + 1 WHERE id = #{id} AND deleted = 0")
    int incrementFailedLogin(@Param("id") Long id);

    @Update("UPDATE sys_user SET locked_until = #{until} WHERE id = #{id} AND deleted = 0")
    int lockUntil(@Param("id") Long id, @Param("until") LocalDateTime until);

    @Update("""
            UPDATE sys_user
               SET failed_login_count = 0, locked_until = NULL,
                   last_login_at = #{now}, last_login_ip = #{ip}
             WHERE id = #{id} AND deleted = 0
            """)
    int recordLoginSuccess(@Param("id") Long id, @Param("now") LocalDateTime now, @Param("ip") String ip);

    @Update("""
            UPDATE sys_user
               SET password = #{hash}, password_changed_at = #{now}, must_change_password = 0,
                   failed_login_count = 0, locked_until = NULL
             WHERE id = #{id} AND deleted = 0
            """)
    int updatePassword(@Param("id") Long id, @Param("hash") String hash, @Param("now") LocalDateTime now);

    /** 管理员重置密码:新密码必须在首次登录时修改,同时解除锁定。 */
    @Update("""
            UPDATE sys_user
               SET password = #{hash}, password_changed_at = #{now}, must_change_password = 1,
                   failed_login_count = 0, locked_until = NULL
             WHERE id = #{id} AND deleted = 0
            """)
    int resetPassword(@Param("id") Long id, @Param("hash") String hash, @Param("now") LocalDateTime now);

    @Update("UPDATE sys_user SET failed_login_count = 0, locked_until = NULL WHERE id = #{id} AND deleted = 0")
    int unlock(@Param("id") Long id);

    /** 登录时发现哈希算法需要升级,静默重新哈希(不改变 mustChangePassword 等状态)。 */
    @Update("UPDATE sys_user SET password = #{hash} WHERE id = #{id} AND deleted = 0")
    int rehashPassword(@Param("id") Long id, @Param("hash") String hash);

    /** 列表筛选条件(MyBatis 参数对象)。 */
    class UserFilter {
        private final String keyword;
        private final Long deptId;
        private final Integer status;

        public UserFilter(String keyword, Long deptId, Integer status) {
            this.keyword = keyword;
            this.deptId = deptId;
            this.status = status;
        }

        public String getKeyword() {
            return keyword;
        }

        public Long getDeptId() {
            return deptId;
        }

        public Integer getStatus() {
            return status;
        }
    }
}
