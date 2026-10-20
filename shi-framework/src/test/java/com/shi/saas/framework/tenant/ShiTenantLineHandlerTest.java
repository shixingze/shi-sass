package com.shi.saas.framework.tenant;

import com.shi.saas.common.api.ShiException;
import net.sf.jsqlparser.expression.LongValue;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ShiTenantLineHandlerTest {

    private final ShiTenantLineHandler handler = new ShiTenantLineHandler(new TenantProperties());

    @AfterEach
    void cleanup() {
        TenantContext.clear();
    }

    @Test
    void globalTablesAreIgnoredAndTenantTablesAreNot() {
        assertThat(handler.ignoreTable("sys_menu")).isTrue();
        assertThat(handler.ignoreTable("`SYS_TENANT`")).isTrue();
        assertThat(handler.ignoreTable("flyway_schema_history_ext")).isTrue();
        assertThat(handler.ignoreTable("sys_dept")).isFalse();
        assertThat(handler.ignoreTable("demo_note")).isFalse();
    }

    @Test
    void tenantIdComesFromContextAndFailsClosedWithoutIt() {
        assertThatThrownBy(handler::getTenantId).isInstanceOf(ShiException.class);
        TenantContext.set(42);
        assertThat(((LongValue) handler.getTenantId()).getValue()).isEqualTo(42L);
        assertThat(handler.getTenantIdColumn()).isEqualTo("tenant_id");
    }
}
