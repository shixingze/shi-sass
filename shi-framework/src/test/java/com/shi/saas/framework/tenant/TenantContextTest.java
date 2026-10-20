package com.shi.saas.framework.tenant;

import com.shi.saas.common.api.CommonErrorCode;
import com.shi.saas.common.api.ShiException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TenantContextTest {

    @AfterEach
    void cleanup() {
        TenantContext.clear();
    }

    @Test
    void requireFailsClosedWhenNoTenant() {
        assertThatThrownBy(TenantContext::require)
                .isInstanceOf(ShiException.class)
                .extracting(e -> ((ShiException) e).getErrorCode())
                .isEqualTo(CommonErrorCode.TENANT_MISSING);
    }

    @Test
    void runAsRestoresPreviousContext() {
        TenantContext.set(1);
        long inner = TenantContext.runAs(2L, (java.util.function.Supplier<Long>) TenantContext::require);
        assertThat(inner).isEqualTo(2);
        assertThat(TenantContext.require()).isEqualTo(1);
    }

    @Test
    void runAsClearsWhenThereWasNoPreviousContext() {
        TenantContext.runAs(5L, () -> {
            assertThat(TenantContext.require()).isEqualTo(5);
        });
        assertThat(TenantContext.current()).isEmpty();
    }

    @Test
    void taskDecoratorPropagatesAndCleansUp() throws Exception {
        TenantContext.set(7);
        long[] seen = new long[1];
        Runnable decorated = new TenantTaskDecorator().decorate(() -> seen[0] = TenantContext.require());
        TenantContext.clear();

        Thread worker = new Thread(decorated);
        worker.start();
        worker.join();

        assertThat(seen[0]).isEqualTo(7);
        assertThat(TenantContext.current()).isEmpty();
    }
}
