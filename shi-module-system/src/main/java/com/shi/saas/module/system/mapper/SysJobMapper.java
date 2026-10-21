package com.shi.saas.module.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.shi.saas.module.system.entity.SysJob;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;

public interface SysJobMapper extends BaseMapper<SysJob> {

    /**
     * 记录最近一次执行结果。只更新这三个字段:不改乐观锁版本(否则每次执行都会让各节点重新注册调度)、
     * 也不覆盖管理员同时做的修改。
     */
    @Update("UPDATE sys_job SET last_run_at = #{startedAt}, last_status = #{status}, last_duration_ms = #{durationMs} "
            + "WHERE id = #{id} AND deleted = 0")
    int recordRun(@Param("id") long id, @Param("startedAt") LocalDateTime startedAt,
                  @Param("status") int status, @Param("durationMs") int durationMs);
}
