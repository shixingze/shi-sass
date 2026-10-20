package com.shi.saas.module.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.shi.saas.framework.datascope.DataScope;
import com.shi.saas.module.system.entity.SysDept;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

public interface SysDeptMapper extends BaseMapper<SysDept> {

    /**
     * 当前用户数据范围内可见的部门。部门表自身没有"创建人"维度,所以"仅本人"范围看不到任何部门。
     * 手写 SQL 不会自动追加逻辑删除条件,必须自己写 deleted = 0。
     */
    @DataScope(table = "sys_dept", deptColumn = "id", userColumn = "")
    @Select("SELECT * FROM sys_dept WHERE deleted = 0 ORDER BY sort, id")
    List<SysDept> selectVisible();

    /** 防 IDOR:按 id 读取也必须经过数据范围,范围外的部门表现为"不存在"。 */
    @DataScope(table = "sys_dept", deptColumn = "id", userColumn = "")
    @Select("SELECT * FROM sys_dept WHERE id = #{id} AND deleted = 0")
    SysDept selectVisibleById(@Param("id") Long id);
}
