package org.opentenancy.reports;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/**
 * Requirement 068: every report answers within one second for 200 units and ten years of data (200 leases with
 * 120 months of two rent charges each, all paid, and 1,200 bills).
 */
@IntegrationTest
class ReportPerformanceIntegrationTest {

    private static final Duration LIMIT = Duration.ofSeconds(1);

    /**
     * After one warm-up call, the fastest of three calls counts: a moment of load on a busy machine (parallel builds)
     * does not fail the test, a report that is really slow is slow every time.
     */
    private static final int MEASUREMENTS = 3;

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    @Test
    void reportsAnswerWithinOneSecond() {
        long tenant = database.createOrganization("Reports load " + UUID.randomUUID());
        TestUser accountant = database.createUser(tenant, "ACCOUNTANT");
        generate(database, tenant);

        List<String> reports = List.of("letting/vacancy?from=2017-01&to=2026-12", "letting/turnover", "rents/roll",
                "rents/received?from=2025-01&to=2026-12", "rents/arrears", "costs/operating", "costs/per-unit",
                "costs/heating", "costs/repairs", "finances?from=2017-01&to=2026-12", "dashboard");
        for (String report : reports) {
            get(accountant, report);
            Duration fastest = null;
            for (int run = 0; run < MEASUREMENTS; run++) {
                long start = System.nanoTime();
                assertThat(get(accountant, report)).as(report).isEqualTo(200);
                Duration took = Duration.ofNanos(System.nanoTime() - start);
                fastest = fastest == null || took.compareTo(fastest) < 0 ? took : fastest;
            }
            assertThat(fastest).as(report + " took at best " + fastest.toMillis() + " ms").isLessThan(LIMIT);
        }
    }

    private int get(TestUser user, String report) {
        return mvc.get().uri("/api/v1/reports/" + report)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.forSubject(user.subject()))
                .exchange().getResponse().getStatus();
    }

    /** 200 units with one lease each since January 2017, monthly charges paid on the due date, bills per year. */
    static void generate(TestDatabase database, long tenant) {
        var dsl = database.asOwner();
        String t = Long.toString(tenant);
        dsl.execute("""
                INSERT INTO property (tenant_id, name, street, house_number, zip_code, city, country_code)
                SELECT {0}, 'Haus ' || p, 'Lindenstraße', p::text, '10969', 'Berlin', 'DE' FROM generate_series(1, 10) p;
                INSERT INTO building (tenant_id, property_id, name, historic_preservation)
                SELECT {0}, id, 'Haupthaus', false FROM property WHERE tenant_id = {0};
                INSERT INTO unit (tenant_id, building_id, type, name, area_sqm, has_garden, has_kitchen_room,
                                  has_built_in_kitchen, subsidized_housing)
                SELECT {0}, b.id, 'APARTMENT', 'W' || u, 50 + u, false, false, false, false
                FROM building b, generate_series(1, 20) u WHERE b.tenant_id = {0};
                INSERT INTO lease (tenant_id, property_id, usage, start_date, rent_type, activated_at, reference)
                SELECT {0}, b.property_id, 'RESIDENTIAL', DATE '2017-01-01', 'STANDARD', now(), 'L-' || u.id
                FROM unit u JOIN building b ON b.id = u.building_id WHERE u.tenant_id = {0};
                INSERT INTO lease_unit (tenant_id, lease_id, unit_id)
                SELECT {0}, l.id, u.id FROM lease l JOIN unit u ON 'L-' || u.id = l.reference WHERE l.tenant_id = {0};
                INSERT INTO rent_term (tenant_id, lease_id, valid_from, reason)
                SELECT {0}, id, start_date, 'INITIAL' FROM lease WHERE tenant_id = {0};
                INSERT INTO rent_component (tenant_id, rent_term_id, type, amount)
                SELECT {0}, id, c.type, c.amount FROM rent_term,
                    (VALUES ('BASE_RENT', 700.00), ('UTILITY_PREPAYMENT', 180.00)) c (type, amount)
                WHERE tenant_id = {0};
                INSERT INTO charge (tenant_id, lease_id, type, rent_component_type, origin, period_from, period_to,
                                    amount, due_date)
                SELECT {0}, l.id, 'RENT', c.type, 'GENERATED', m, (m + interval '1 month - 1 day')::date, c.amount,
                       (m + interval '2 days')::date
                FROM lease l, generate_series(DATE '2017-01-01', DATE '2026-12-01', interval '1 month') m,
                     (VALUES ('BASE_RENT', 700.00), ('UTILITY_PREPAYMENT', 180.00)) c (type, amount)
                WHERE l.tenant_id = {0} AND m <= current_date;
                INSERT INTO payment (tenant_id, booking_date, amount, direction, source, status, lease_id)
                SELECT {0}, due_date, amount, 'IN', 'MANUAL', 'ALLOCATED', lease_id FROM charge WHERE tenant_id = {0};
                INSERT INTO payment_allocation (tenant_id, payment_id, charge_id, amount)
                SELECT {0}, p.id, c.id, c.amount FROM charge c
                JOIN LATERAL (SELECT id FROM payment p WHERE p.tenant_id = {0} AND p.lease_id = c.lease_id
                              AND p.booking_date = c.due_date AND p.amount = c.amount
                              ORDER BY id LIMIT 1) p ON true
                WHERE c.tenant_id = {0};
                INSERT INTO bill (tenant_id, property_id, cost_type_id, invoice_date, gross_amount, apportionable_amount,
                                  paid_date)
                SELECT {0}, p.id, ct.id, make_date(y, 6, 15), 1000.00, 0.00, make_date(y, 6, 30)
                FROM property p, generate_series(2017, 2026) y,
                     (SELECT id FROM cost_type WHERE tenant_id = {0}
                      AND code IN ('MAINTENANCE', 'MANAGEMENT_FEE', 'BANK_CHARGES', 'OTHER_EXPENSES', 'TRAVEL',
                                   'LEGAL_ADVICE', 'INSURANCE_NOT_APPORTIONABLE', 'MODERNIZATION', 'BETRKV_10_GARDEN',
                                   'BETRKV_04_HEATING', 'BETRKV_02_WATER_SUPPLY', 'BETRKV_11_LIGHTING')) ct
                WHERE p.tenant_id = {0};
                """.replace("{0}", t));
        // As in operation, the statistics are up to date (autovacuum); without them the planner guesses.
        dsl.execute("ANALYZE");
    }
}
