package org.opentenancy.accounting;

import static org.opentenancy.jooq.Tables.CHARGE;
import static org.opentenancy.jooq.Tables.LEASE;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.UnsupportedEncodingException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.jooq.impl.DSL;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * Deposit management via the REST API with the hand-calculated example of requirement 072: lease 01.01.–31.10.2026,
 * base rent 450.00, cash deposit 2,040.00 in 3 instalments of 680.00. All charges (10 × 450.00 + 2,040.00 =
 * 6,540.00) except the October rent are paid (6,090.00); interest 3.12 gives the balance 2,043.12. The settlement
 * offsets the open rent 450.00 and a damage of 280.00, keeps 300.00 for the utility statement and pays out 1,013.12;
 * the release offsets the back payment 186.40 and pays out 113.60.
 */
@IntegrationTest
class DepositIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private long tenant;
    private TestUser manager;
    private TestUser accountant;
    private TestUser clerk;
    private TestUser reader;
    private long propertyId;
    private long building;

    @BeforeEach
    void createProperty() {
        tenant = database.createOrganization("Deposits " + UUID.randomUUID());
        manager = database.createUser(tenant, "MANAGER");
        accountant = database.createUser(tenant, "ACCOUNTANT");
        clerk = database.createUser(tenant, "CLERK");
        reader = database.createUser(tenant, "READONLY");
        propertyId = id(post(manager, "/api/v1/properties", """
                {"name": "Lindenhof", "address": {"street": "Lindenstraße", "houseNumber": "12",
                 "zipCode": "10969", "city": "Berlin"}}
                """));
        building = ((Number) JsonPath.read(body(get(manager, "/api/v1/properties/" + propertyId)),
                "$.buildings[0].id")).longValue();
    }

    @Test
    void settlementWithRetentionAndRelease() {
        long lease = lease("2026-01-01", "2026-10-31", "CASH", 3);
        // Three deposit charges of 680.00.
        assertThat(get(accountant, "/api/v1/leases/" + lease + "/charges?size=50")).bodyJson()
                .extractingPath("$.items[?(@.type == 'DEPOSIT')].amount").asArray()
                .containsExactly(680.0, 680.0, 680.0);
        assertThat(post(accountant, "/api/v1/leases/" + lease + "/payments",
                "{\"bookingDate\": \"2026-11-01\", \"amount\": 6090.00, \"purpose\": \"Miete\"}"))
                .hasStatus(HttpStatus.CREATED);
        // Clerks may record interest (master data), but not settle.
        assertThat(post(clerk, deposit(lease) + "/interest", "{\"date\": \"2026-10-31\", \"amount\": 3.12}"))
                .hasStatusOk().bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.received").isEqualTo(2040.0);
                    json.assertThat().extractingPath("$.balance").isEqualTo(2043.12);
                    json.assertThat().extractingPath("$.status").isEqualTo("RECEIVED");
                    json.assertThat().extractingPath("$.settlementPossible").isEqualTo(true);
                });
        long openRent = ((Number) JsonPath.read(body(get(accountant, deposit(lease) + "/account")),
                "$.openItems[0].chargeId")).longValue();
        String draft = """
                {"deductions": [
                   {"kind": "OPEN_ITEM", "chargeId": %d, "reason": "Miete Oktober 2026", "amount": 450.00},
                   {"kind": "OTHER", "reason": "Schaden Küchenarbeitsplatte", "amount": 280.00}],
                 "retention": 300.00, "retentionReason": "Nebenkostenabrechnung 2026 steht aus",
                 "payoutIban": "DE89 3704 0044 0532 0130 00", "version": %s}
                """;
        assertThat(put(clerk, deposit(lease) + "/settlement", draft.formatted(openRent, "null")))
                .hasStatus(HttpStatus.FORBIDDEN);
        MvcTestResult saved = put(accountant, deposit(lease) + "/settlement", draft.formatted(openRent, "null"));
        assertThat(saved).hasStatusOk().bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.status").isEqualTo("SETTLEMENT_IN_PROGRESS");
                    json.assertThat().extractingPath("$.settlement.offset").isEqualTo(730.0);
                    json.assertThat().extractingPath("$.settlement.retention").isEqualTo(300.0);
                    json.assertThat().extractingPath("$.settlement.payout").isEqualTo(1013.12);
                    json.assertThat().extractingPath("$.settlement.payoutIban").isEqualTo("DE89370400440532013000");
                });
        assertThat(post(accountant, deposit(lease) + "/settlement/finalize", "{\"version\": 0}")).hasStatusOk()
                .bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.settlement.status").isEqualTo("FINAL");
                    json.assertThat().extractingPath("$.settlement.letterDocumentId").isNotNull();
                    json.assertThat().extractingPath("$.status").isEqualTo("SETTLEMENT_IN_PROGRESS");
                    // The open rent and the damage are paid from the deposit.
                    json.assertThat().extractingPath("$.openItems.length()").isEqualTo(0);
                });
        assertThat(get(accountant, "/api/v1/leases/" + lease + "/account")).bodyJson()
                .extractingPath("$.balance").isEqualTo(0.0);
        // A final settlement cannot be changed.
        assertThat(put(accountant, deposit(lease) + "/settlement", draft.formatted(openRent, "1")))
                .hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code")
                .isEqualTo("DEPOSIT_SETTLEMENT_FINAL");

        // The utility statement shows a back payment of 186.40.
        database.asOwner().insertInto(CHARGE).set(CHARGE.TENANT_ID, tenant).set(CHARGE.LEASE_ID, lease)
                .set(CHARGE.TYPE, "STATEMENT_BALANCE").set(CHARGE.ORIGIN, "MANUAL")
                .set(CHARGE.PERIOD_FROM, LocalDate.of(2026, 1, 1)).set(CHARGE.PERIOD_TO, LocalDate.of(2026, 10, 31))
                .set(CHARGE.AMOUNT, new BigDecimal("186.40")).set(CHARGE.DUE_DATE, LocalDate.of(2026, 11, 20))
                .set(CHARGE.DESCRIPTION, "Nebenkostenabrechnung 2026").execute();
        assertThat(post(accountant, deposit(lease) + "/settlement/release", "{\"version\": 1}")).hasStatusOk()
                .bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.settlement.status").isEqualTo("RETENTION_RELEASED");
                    json.assertThat().extractingPath("$.settlement.releaseOffset").isEqualTo(186.4);
                    json.assertThat().extractingPath("$.settlement.releasePayout").isEqualTo(113.6);
                    json.assertThat().extractingPath("$.settlement.releaseLetterDocumentId").isNotNull();
                    json.assertThat().extractingPath("$.status").isEqualTo("REPAID");
                    json.assertThat().extractingPath("$.openItems.length()").isEqualTo(0);
                });
        assertThat(post(accountant, deposit(lease) + "/settlement/release", "{\"version\": 2}"))
                .hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code").isEqualTo("DEPOSIT_NO_RETENTION");
        // The lease shows the return: 1,013.12 + 113.60 = 1,126.72.
        assertThat(get(reader, "/api/v1/leases/" + lease)).bodyJson()
                .extractingPath("$.deposit.returnedAmount").isEqualTo(1126.72);
    }

    @Test
    void overviewGuaranteesAndRules() {
        long running = lease("2026-01-01", null, "CASH", 1);
        long guarantee = lease("2025-01-01", "2026-06-30", "BANK_GUARANTEE", 1);
        // No settlement before the end of the lease.
        assertThat(put(accountant, deposit(running) + "/settlement",
                "{\"deductions\": [], \"retention\": 0}")).hasStatus(HttpStatus.CONFLICT).bodyJson()
                .extractingPath("$.code").isEqualTo("DEPOSIT_SETTLEMENT_NOT_DUE");
        // Guarantees have no charges and no money; the settlement records the return of the document.
        assertThat(get(accountant, "/api/v1/leases/" + guarantee + "/charges?size=50")).bodyJson()
                .extractingPath("$.items[?(@.type == 'DEPOSIT')]").asArray().isEmpty();
        assertThat(put(accountant, deposit(guarantee) + "/settlement",
                "{\"deductions\": [], \"retention\": 0, \"guaranteeReturnedDate\": \"2026-07-15\"}"))
                .hasStatusOk().bodyJson().extractingPath("$.settlement.payout").isEqualTo(0.0);
        assertThat(post(manager, deposit(guarantee) + "/settlement/finalize", "{\"version\": 0}")).hasStatusOk()
                .bodyJson().extractingPath("$.status").isEqualTo("REPAID");
        assertThat(post(accountant, deposit(guarantee) + "/interest", "{\"date\": \"2026-10-31\", \"amount\": 1}"))
                .hasStatus(HttpStatus.BAD_REQUEST);

        // Every staff role sees the overview with sums per property; read-only users do not export.
        assertThat(get(reader, "/api/v1/deposits?propertyId=" + propertyId)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.deposits.length()").isEqualTo(2);
            json.assertThat().extractingPath("$.deposits[?(@.leaseId == %d)].status".formatted(running)).asArray()
                    .containsExactly("AGREED");
            json.assertThat().extractingPath("$.properties[0].amount").isEqualTo(3040.0);
        });
        assertThat(get(clerk, "/api/v1/deposits?status=REPAID")).bodyJson()
                .extractingPath("$.deposits[*].leaseId").asArray().containsExactly((int) guarantee);
        assertThat(get(reader, "/api/v1/deposits/export")).hasStatus(HttpStatus.FORBIDDEN);
        MvcTestResult export = get(accountant, "/api/v1/deposits/export?format=CSV&language=de");
        assertThat(export).hasStatusOk();
        assertThat(export.getResponse().getContentAsByteArray()).asString(StandardCharsets.UTF_8)
                .contains("Bankbürgschaft").contains("zurückgezahlt");
    }

    /**
     * Requirement 214, L40: changing the instalments after a payment recalculates only unpaid instalments.
     *
     * <ul>
     *   <li>Case 1: one instalment of 2,040.00 paid in full, changed to 3: no deposit charge changes (before:
     *       correction −1,360.00 and two new instalments of 680.00).</li>
     *   <li>Case 3: 3 × 680.00, the first paid, the second open, changed to 2: the first stays 680.00, the second
     *       becomes 2,040.00 − 680.00 = 1,360.00 (correction +680.00), there is no third instalment.</li>
     * </ul>
     */
    @Test
    void changingInstalmentsAfterPayment() {
        YearMonth month = YearMonth.now(ZoneId.of("Europe/Berlin"));
        long once = lease(month.minusMonths(2).atDay(1).toString(), null, "CASH", 1);
        assertThat(depositCharges(once)).containsExactly("GENERATED 2040.00 paid 0.00");
        payAndCheck(once, "2040.00", "GENERATED 2040.00 paid 2040.00");
        assertThat(put(manager, deposit(once), depositChange(once, 3))).hasStatusOk();
        assertThat(depositCharges(once)).containsExactly("GENERATED 2040.00 paid 2040.00");

        long threeParts = lease(month.minusMonths(1).atDay(1).toString(), null, "CASH", 3);
        assertThat(depositCharges(threeParts)).containsExactly("GENERATED 680.00 paid 0.00",
                "GENERATED 680.00 paid 0.00");
        payAndCheck(threeParts, "680.00", "GENERATED 680.00 paid 680.00", "GENERATED 680.00 paid 0.00");
        assertThat(put(manager, deposit(threeParts), depositChange(threeParts, 2))).hasStatusOk();
        assertThat(depositCharges(threeParts)).containsExactly("GENERATED 680.00 paid 680.00",
                "GENERATED 680.00 paid 0.00", "CORRECTION 680.00 paid 0.00");
        BigDecimal second = database.asOwner().select(DSL.sum(CHARGE.AMOUNT)).from(CHARGE)
                .where(CHARGE.LEASE_ID.eq(threeParts), CHARGE.TYPE.eq("DEPOSIT"),
                        CHARGE.PERIOD_FROM.ge(month.atDay(1)))
                .fetchSingle().value1();
        assertThat(second).isEqualByComparingTo("1360.00");
    }

    private void payAndCheck(long lease, String amount, String... expected) {
        assertThat(post(accountant, "/api/v1/leases/" + lease + "/payments",
                "{\"bookingDate\": \"%s\", \"amount\": %s, \"purpose\": \"Kaution\"}"
                        .formatted(LocalDate.now(ZoneId.of("Europe/Berlin")), amount)))
                .hasStatus(HttpStatus.CREATED);
        assertThat(depositCharges(lease)).containsExactly(expected);
    }

    private String depositChange(long lease, int instalments) {
        int version = ((Number) JsonPath.read(body(get(manager, "/api/v1/leases/" + lease)), "$.deposit.version"))
                .intValue();
        return """
                {"type": "CASH", "amount": 2040.00, "instalments": %d, "version": %d}
                """.formatted(instalments, version);
    }

    /** The deposit charges of a lease, oldest first: origin, amount and what was paid on it. */
    private List<String> depositCharges(long lease) {
        return database.asOwner().select(CHARGE.ORIGIN, CHARGE.AMOUNT, ChargeRepository.PAID).from(CHARGE)
                .where(CHARGE.LEASE_ID.eq(lease), CHARGE.TYPE.eq("DEPOSIT"))
                .orderBy(CHARGE.PERIOD_FROM, CHARGE.ID)
                .fetch(r -> r.value1() + " " + r.value2().setScale(2).toPlainString() + " paid "
                        + r.value3().setScale(2).toPlainString());
    }

    private long lease(String start, String end, String type, int instalments) {
        long unit = id(post(manager, "/api/v1/properties/" + propertyId + "/units", """
                {"type": "APARTMENT", "name": "%s", "buildingId": %d, "areaSqm": 60}
                """.formatted(UUID.randomUUID().toString().substring(0, 8), building)));
        long contact = id(post(manager, "/api/v1/contacts",
                "{\"kind\": \"PERSON\", \"firstName\": \"Anna\", \"lastName\": \"Alpha\"}"));
        long lease = id(post(manager, "/api/v1/leases", """
                {"propertyId": %d, "unitIds": [%d], "usage": "RESIDENTIAL", "startDate": "%s", "endDate": %s,
                 "rentType": "STANDARD", "parties": [{"contactId": %d, "role": "TENANT"}],
                 "rentComponents": [{"type": "BASE_RENT", "amount": 450.00}],
                 "deposit": {"type": "%s", "amount": %s, "instalments": %d}, "activate": true}
                """.formatted(propertyId, unit, start, end == null ? "null" : "\"" + end + "\"", contact, type,
                "CASH".equals(type) ? "2040.00" : "1000.00",
                instalments)));
        assertThat(database.asOwner().fetchExists(LEASE, LEASE.ID.eq(lease))).isTrue();
        return lease;
    }

    private static String deposit(long lease) {
        return "/api/v1/leases/" + lease + "/deposit";
    }

    private MvcTestResult get(TestUser user, String uri) {
        return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user)).exchange();
    }

    private MvcTestResult post(TestUser user, String uri, String json) {
        return mvc.post().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user))
                .contentType(MediaType.APPLICATION_JSON).content(json).exchange();
    }

    private MvcTestResult put(TestUser user, String uri, String json) {
        return mvc.put().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user))
                .contentType(MediaType.APPLICATION_JSON).content(json).exchange();
    }

    private String bearer(TestUser user) {
        return "Bearer " + tokens.forSubject(user.subject());
    }

    private static long id(MvcTestResult result) {
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return ((Number) JsonPath.read(body(result), "$.id")).longValue();
    }

    private static String body(MvcTestResult result) {
        try {
            return result.getResponse().getContentAsString();
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }
}
