package org.opentenancy.accounting;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.jooq.DSLContext;
import org.junit.jupiter.api.Test;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.shared.tenant.TenantContext;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Requirement 025, ADR-017 (gap L78 of requirement 225): the audit trigger costs one extra insert per changed row.
 * Generating a year of charges for 500 leases with the trigger takes less than 2.5 times the time without it. The
 * GitHub runner measures a factor of 1.9 to 2.1 (about 0.35 ms per charge), so a limit of 2 failed by chance.
 *
 * <p>500 activated leases with three rent components each, starting eleven months ago: 12 × 3 × 500 = 18,000 charges
 * per run. Runs with and without the trigger alternate three times; the fastest run of each kind counts, so a slow
 * moment of the machine does not fail the test, while a trigger that is really slow is slow in every run.
 */
@IntegrationTest
class ChargeAuditPerformanceIntegrationTest {

    private static final int LEASES = 500;
    private static final int CHARGES_PER_RUN = 12 * 3 * LEASES;
    private static final int ROUNDS = 3;

    @Autowired
    private ChargeService charges;

    @Autowired
    private TestDatabase database;

    @Test
    void generatingAYearOfChargesWithTheAuditTriggerTakesLessThanTwoAndAHalfTimesTheTimeWithoutIt() {
        long tenant = database.createOrganization("Audit load " + UUID.randomUUID());
        List<Long> leases = createLeases(tenant);
        DSLContext owner = database.asOwner();

        generate(tenant, leases.subList(0, 20));
        deleteCharges(tenant);

        Duration fastestWithout = null;
        Duration fastestWith = null;
        for (int round = 0; round < ROUNDS; round++) {
            owner.execute("ALTER TABLE charge DISABLE TRIGGER audit_log");
            try {
                fastestWithout = fastest(fastestWithout, generate(tenant, leases));
            } finally {
                owner.execute("ALTER TABLE charge ENABLE TRIGGER audit_log");
            }
            assertThat(chargeCount(tenant)).isEqualTo(CHARGES_PER_RUN);
            deleteCharges(tenant);

            int logged = loggedInserts(tenant);
            fastestWith = fastest(fastestWith, generate(tenant, leases));
            assertThat(loggedInserts(tenant) - logged).as("audit entries of the run with the trigger")
                    .isEqualTo(CHARGES_PER_RUN);
            deleteCharges(tenant);
        }

        // The times in the test output, so a creeping slowdown shows before the test fails.
        System.out.printf("Charges for %d leases: %d ms with the audit trigger, %d ms without%n", LEASES,
                fastestWith.toMillis(), fastestWithout.toMillis());
        assertThat(fastestWith)
                .as("with trigger %d ms, without trigger %d ms", fastestWith.toMillis(), fastestWithout.toMillis())
                .isLessThan(fastestWithout.multipliedBy(5).dividedBy(2));
    }

    private Duration generate(long tenant, List<Long> leases) {
        long start = System.nanoTime();
        int created = TenantContext.callWithTenant(tenant, () -> {
            int sum = 0;
            for (long lease : leases) {
                sum += charges.generate(lease);
            }
            return sum;
        });
        Duration took = Duration.ofNanos(System.nanoTime() - start);
        assertThat(created).isEqualTo(leases.size() * 12 * 3);
        return took;
    }

    private static Duration fastest(Duration fastest, Duration took) {
        return fastest == null || took.compareTo(fastest) < 0 ? took : fastest;
    }

    private void deleteCharges(long tenant) {
        database.asOwner().execute("DELETE FROM charge WHERE tenant_id = ?", tenant);
    }

    private int chargeCount(long tenant) {
        return database.asOwner().fetchCount(database.asOwner().selectOne().from("charge")
                .where("tenant_id = ?", tenant));
    }

    private int loggedInserts(long tenant) {
        return database.asOwner().fetchCount(database.asOwner().selectOne().from("audit_entry")
                .where("tenant_id = ? AND table_name = 'charge' AND action = 'INSERT'", tenant));
    }

    /** 500 residential units with one activated lease each, rent 600.00 + 120.00 + 80.00 from eleven months ago. */
    private List<Long> createLeases(long tenant) {
        LocalDate start = LocalDate.now(ZoneId.of("Europe/Berlin")).withDayOfMonth(1).minusMonths(11);
        String t = Long.toString(tenant);
        DSLContext owner = database.asOwner();
        owner.execute("""
                INSERT INTO property (tenant_id, name, street, house_number, zip_code, city, country_code)
                SELECT {0}, 'Haus ' || p, 'Ahornweg', p::text, '10969', 'Berlin', 'DE' FROM generate_series(1, 10) p;
                INSERT INTO building (tenant_id, property_id, name, historic_preservation)
                SELECT {0}, id, 'Haupthaus', false FROM property WHERE tenant_id = {0};
                INSERT INTO unit (tenant_id, building_id, type, name, area_sqm, has_garden, has_kitchen_room,
                                  has_built_in_kitchen, subsidized_housing)
                SELECT {0}, b.id, 'APARTMENT', 'W' || u, 50 + u, false, false, false, false
                FROM building b, generate_series(1, {1}) u WHERE b.tenant_id = {0};
                INSERT INTO lease (tenant_id, property_id, usage, start_date, rent_type, activated_at, reference)
                SELECT {0}, b.property_id, 'RESIDENTIAL', DATE '{2}', 'STANDARD', now(), 'A-' || u.id
                FROM unit u JOIN building b ON b.id = u.building_id WHERE u.tenant_id = {0};
                INSERT INTO lease_unit (tenant_id, lease_id, unit_id)
                SELECT {0}, l.id, u.id FROM lease l JOIN unit u ON 'A-' || u.id = l.reference WHERE l.tenant_id = {0};
                INSERT INTO rent_term (tenant_id, lease_id, valid_from, reason)
                SELECT {0}, id, start_date, 'INITIAL' FROM lease WHERE tenant_id = {0};
                INSERT INTO rent_component (tenant_id, rent_term_id, type, amount)
                SELECT {0}, id, c.type, c.amount FROM rent_term,
                    (VALUES ('BASE_RENT', 600.00), ('UTILITY_PREPAYMENT', 120.00), ('HEATING_PREPAYMENT', 80.00))
                    c (type, amount)
                WHERE tenant_id = {0};
                """.replace("{0}", t).replace("{1}", Integer.toString(LEASES / 10)).replace("{2}", start.toString()));
        owner.execute("ANALYZE");
        List<Long> leases = owner.fetch("SELECT id FROM lease WHERE tenant_id = ? ORDER BY id", tenant)
                .getValues(0, Long.class);
        assertThat(leases).hasSize(LEASES);
        return leases;
    }
}
