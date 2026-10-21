package com.shi.saas.framework.job;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JobHandlerRegistryTest {

    private static JobHandler handler(String name) {
        return new JobHandler() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public String description() {
                return name;
            }

            @Override
            public void execute(JobContext context) {
            }
        };
    }

    @Test
    void findsHandlersByNameAndListsThemSorted() {
        JobHandlerRegistry registry = new JobHandlerRegistry(List.of(handler("b.job"), handler("a.job")));

        assertThat(registry.find("a.job")).isPresent();
        assertThat(registry.find("nope")).isEmpty();
        assertThat(registry.find(null)).isEmpty();
        assertThat(registry.all()).extracting(JobHandler::name).containsExactly("a.job", "b.job");
    }

    @Test
    void duplicateOrBlankNamesFailAtStartup() {
        assertThatThrownBy(() -> new JobHandlerRegistry(List.of(handler("a.job"), handler("a.job"))))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("重复");
        assertThatThrownBy(() -> new JobHandlerRegistry(List.of(handler(" "))))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void defaultParamValidationAcceptsAnything() {
        handler("a.job").validateParams("whatever");
        handler("a.job").validateParams(null);
    }
}
