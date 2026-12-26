package org.opentenancy.accounting;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import org.jooq.DSLContext;
import org.junit.jupiter.api.Test;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.shared.tenant.TenantContext;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * ADR-066: a lookup per lease stays quick in a large organization after the same connection worked for a small one, as
 * in the nightly jobs. With a plan kept from the small organization every lookup reads all charges of the large one.
 */
@IntegrationTest
class ChargeLookupPerformanceIntegrationTest {

    private static final int LOOKUPS = 200;
    private static final int CHARGES_PER_LEASE = 20;
    private static final Duration LIMIT = Duration.ofSeconds(2);

    @Autowired
    private ChargeRepository charges;

    @Autowired
    private TestDatabase database;

    @Test
    void chargesOfALeaseAreFoundQuicklyAfterASmallOrganization() {
        long small = database.createOrganization("Small " + UUID.randomUUID());
        long large = database.createOrganization("Large " + UUID.randomUUID());
        List<Long> smallLeases = createLeases(small, 15, 1);
        List<Long> largeLeases = createLeases(large, 5000, CHARGES_PER_LEASE);
        database.asOwner().execute("ANALYZE lease; ANALYZE charge; ANALYZE payment_allocation");

        // More than ten calls on one connection: from then on PostgreSQL may keep one plan for the statement.
        lookUp(small, smallLeases);
        long started = System.nanoTime();
        int found = lookUp(large, largeLeases.subList(0, LOOKUPS));
        Duration took = Duration.ofNanos(System.nanoTime() - started);

        System.out.printf("%d lookups in 100,000 charges: %d ms%n", LOOKUPS, took.toMillis());
        assertThat(found).isEqualTo(LOOKUPS * CHARGES_PER_LEASE);
        assertThat(took).isLessThan(LIMIT);
    }

    private int lookUp(long tenant, List<Long> leases) {
        return TenantContext.callWithTenant(tenant,
                () -> leases.stream().mapToInt(lease -> charges.findGenerated(lease).size()).sum());
    }

    /** Activated leases with monthly rent charges. */
    private List<Long> createLeases(long tenant, int leases, int chargesPerLease) {
        DSLContext owner = database.asOwner();
        owner.execute("""
                INSERT INTO property (tenant_id, name, street, house_number, zip_code, city, country_code)
                VALUES ({0}, 'Haus', 'Ahornweg', '1', '10969', 'Berlin', 'DE');
                INSERT INTO lease (tenant_id, property_id, usage, start_date, rent_type, activated_at, reference)
                SELECT {0}, p.id, 'RESIDENTIAL', DATE '2005-01-01', 'STANDARD', now(), 'L-' || g
                FROM property p, generate_series(1, {1}) g WHERE p.tenant_id = {0};
                INSERT INTO charge (tenant_id, lease_id, type, rent_component_type, origin, period_from, period_to,
                                    amount, due_date)
                SELECT {0}, l.id, 'RENT', 'BASE_RENT', 'GENERATED', m, (m + interval '1 month - 1 day')::date, 700.00,
                       (m + interval '2 days')::date
                FROM lease l, generate_series(1, {2}) g,
                     LATERAL (SELECT (DATE '2004-12-01' + g * interval '1 month')::date AS m) month
                WHERE l.tenant_id = {0};
                """.replace("{0}", Long.toString(tenant)).replace("{1}", Integer.toString(leases))
                .replace("{2}", Integer.toString(chargesPerLease)));
        return owner.fetch("SELECT id FROM lease WHERE tenant_id = ? ORDER BY id", tenant).getValues(0, Long.class);
    }
}
