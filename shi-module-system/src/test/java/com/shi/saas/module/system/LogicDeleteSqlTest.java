package com.shi.saas.module.system;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfo;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.shi.saas.module.system.entity.SysDept;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 离线验证(架构文档第 20 节第 3 条):MyBatis-Plus 能否把逻辑删除生成为 "SET deleted = id"。
 * 不需要数据库;真实 MySQL 上的唯一索引行为由 ShiServerDbTest 验证。
 */
class LogicDeleteSqlTest {

    @Test
    void logicDeleteSetsDeletedToTheRowId() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfo info = TableInfoHelper.initTableInfo(assistant, SysDept.class);

        assertThat(info.isWithLogicDelete()).isTrue();
        String setClause = info.getLogicDeleteSql(false, false);
        String whereClause = info.getLogicDeleteSql(false, true);
        System.out.println("LOGIC-DELETE SET   : " + setClause);
        System.out.println("LOGIC-DELETE WHERE : " + whereClause);

        assertThat(setClause.replaceAll("\\s+", "")).contains("deleted=id");
        assertThat(whereClause.replaceAll("\\s+", "")).contains("deleted=0");
    }
}
