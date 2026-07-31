package com.aihub.shared.tenant;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TenantContextTest {

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    @DisplayName("require() fails rather than silently returning no tenant")
    void requireThrowsWhenUnset() {
        // The safe failure mode: a missing tenant must never degrade into an
        // unfiltered, cross-tenant query.
        assertThatThrownBy(TenantContext::require)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("No tenant bound");
    }

    @Test
    @DisplayName("require() rejects a blank tenant id")
    void requireThrowsWhenBlank() {
        TenantContext.set("   ");
        assertThatThrownBy(TenantContext::require).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void getReturnsEmptyWhenUnset() {
        assertThat(TenantContext.get()).isEmpty();
    }

    @Test
    void setAndGetRoundTrip() {
        TenantContext.set("tenant-a");
        assertThat(TenantContext.get()).contains("tenant-a");
        assertThat(TenantContext.require()).isEqualTo("tenant-a");
    }

    @Test
    void clearRemovesTheBinding() {
        TenantContext.set("tenant-a");
        TenantContext.clear();
        assertThat(TenantContext.get()).isEmpty();
    }

    @Test
    @DisplayName("one thread's tenant is never visible to another")
    void isolatedAcrossThreads() throws Exception {
        TenantContext.set("tenant-a");

        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<String> otherThread = executor.submit(() -> TenantContext.get().orElse("<none>"));
            assertThat(otherThread.get()).isEqualTo("<none>");
        }

        assertThat(TenantContext.require()).isEqualTo("tenant-a");
    }
}
