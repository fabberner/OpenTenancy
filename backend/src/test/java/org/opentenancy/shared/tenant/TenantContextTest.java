package org.opentenancy.shared.tenant;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class TenantContextTest {

    @Test
    void noTenantOutsideOfBinding() {
        assertThat(TenantContext.currentTenant()).isEmpty();
    }

    @Test
    void tenantIsBoundOnlyWhileTheOperationRuns() {
        long inside = TenantContext.callWithTenant(42L, () -> TenantContext.currentTenant().orElseThrow());

        assertThat(inside).isEqualTo(42L);
        assertThat(TenantContext.currentTenant()).isEmpty();
    }

    @Test
    void innerBindingWinsAndOuterIsRestored() {
        long[] seen = new long[2];
        TenantContext.callWithTenant(1L, () -> {
            seen[0] = TenantContext.callWithTenant(2L, () -> TenantContext.currentTenant().orElseThrow());
            seen[1] = TenantContext.currentTenant().orElseThrow();
            return null;
        });

        assertThat(seen).containsExactly(2L, 1L);
    }

    @Test
    void systemWorkHasATenantButNoUser() {
        TenantContext.callWithTenant(1L, () -> {
            assertThat(TenantContext.currentTenant()).hasValue(1L);
            assertThat(TenantContext.currentUser()).isEmpty();
            return null;
        });
    }

    @Test
    void userIsBoundTogetherWithTheTenant() {
        TenantContext.callAsUser(1L, 7L, () -> {
            assertThat(TenantContext.currentTenant()).hasValue(1L);
            assertThat(TenantContext.currentUser()).hasValue(7L);
            return null;
        });

        assertThat(TenantContext.currentUser()).isEmpty();
    }
}
