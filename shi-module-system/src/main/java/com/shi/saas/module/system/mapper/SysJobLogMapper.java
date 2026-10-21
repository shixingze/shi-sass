package com.shi.saas.module.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.shi.saas.module.system.entity.SysJobLog;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;

public interface SysJobLogMapper extends BaseMapper<SysJobLog> {

    /** 按保留期物理删除(逻辑删除会让表无限增长)。 */
    @Delete("DELETE FROM sys_job_log WHERE started_at < #{before}")
    int deleteStartedBefore(@Param("before") LocalDateTime before);

    /** 把长时间停在"运行中"的记录标为失败:执行节点宕机时没有机会写结束状态。 */
    @Update("UPDATE sys_job_log SET status = 2, finished_at = #{now}, message = '执行被中断(节点可能已退出)' "
            + "WHERE status = 0 AND started_at < #{startedBefore}")
    int abortStale(@Param("startedBefore") LocalDateTime startedBefore, @Param("now") LocalDateTime now);
}
