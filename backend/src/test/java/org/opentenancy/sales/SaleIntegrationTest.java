package org.opentenancy.sales;

import static org.opentenancy.jooq.Tables.BILL;
import static org.opentenancy.jooq.Tables.CHARGE;
import static org.opentenancy.jooq.Tables.COST_TYPE;
import static org.opentenancy.jooq.Tables.OWNERSHIP;
import static org.opentenancy.jooq.Tables.PAYMENT;
import static org.opentenancy.jooq.Tables.PAYMENT_ALLOCATION;
import static org.opentenancy.jooq.Tables.UNIT_ACCOUNT;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.jooq.DSLContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * Purchase and sale (requirement 063) with the hand-calculated examples of the plan: W3 owned by Anna is sold to Bert
 * with the transfer of benefits and burdens on 16.04.2027.
 */
@IntegrationTest
class SaleIntegrationTest {

    private static final LocalDate TRANSFER = LocalDate.of(2027, 4, 16);

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private DSLContext owner;
    private long tenant;
    private TestUser manager;
    private TestUser clerk;
    private long propertyId;
    private long building;
    private long w3;
    private long anna;
    private long bert;
    private long annaW3;

    @BeforeEach
    void setUp() {
        owner = database.asOwner();
        tenant = database.createOrganization("Sales " + UUID.randomUUID());
        manager = database.createUser(tenant, "MANAGER");
        clerk = database.createUser(tenant, "CLERK");
        propertyId = id(post(manager, "/api/v1/properties", """
                {"name": "Lindenhof", "address": {"street": "Lindenstraße", "houseNumber": "12",
                 "zipCode": "10969", "city": "Berlin"}}
                """));
        building = ((Number) JsonPath.read(body(get(manager, "/api/v1/properties/" + propertyId)),
                "$.buildings[0].id")).longValue();
        w3 = id(post(manager, "/api/v1/properties/" + propertyId + "/units", """
                {"type": "APARTMENT", "name": "W3", "buildingId": %d, "areaSqm": 60}
                """.formatted(building)));
        anna = contact("Anna", "Alpha");
        bert = contact("Bert", "Beta");
        annaW3 = id(post(manager, "/api/v1/properties/" + propertyId + "/ownerships", """
                {"ownerContactId": %d, "unitId": %d, "shareNumerator": 1, "shareDenominator": 1,
                 "validFrom": "2020-01-01"}
                """.formatted(anna, w3)));
    }

    private long contact(String first, String last) {
        return id(post(manager, "/api/v1/contacts", """
                {"kind": "PERSON", "firstName": "%s", "lastName": "%s"}
                """.formatted(first, last)));
    }

    private long lease(long unit, LocalDate start) {
        long tenantContact = contact("Jonas", "Schulz");
        return id(post(manager, "/api/v1/leases", """
                {"propertyId": %d, "unitIds": [%d], "usage": "RESIDENTIAL", "startDate": "%s",
                 "noticePeriodMonths": 3, "rentType": "STANDARD",
                 "parties": [{"contactId": %d, "role": "TENANT"}],
                 "rentComponents": [{"type": "BASE_RENT", "amount": 900.00}],
                 "deposit": {"type": "CASH", "amount": 2700.00, "receivedDate": "%s"}, "activate": true}
                """.formatted(propertyId, unit, start, tenantContact, start)));
    }

    private String saleRequest(long sellerOwnership, String buyers) {
        return """
                {"contractDate": "2027-03-01", "transferDate": "%s", "items": [
                  {"sellerOwnershipId": %d, "soldShareNumerator": 1, "soldShareDenominator": 1, "buyers": %s}]}
                """.formatted(TRANSFER, sellerOwnership, buyers);
    }

    private String record(String request) {
        MvcTestResult result = post(manager, "/api/v1/properties/" + propertyId + "/sales", request);
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return body(result);
    }

    private record Owned(long contactId, String validFrom, String validTo) {
    }

    private List<Owned> ownershipsOfW3() {
        return owner.select(OWNERSHIP.OWNER_CONTACT_ID, OWNERSHIP.VALID_FROM, OWNERSHIP.VALID_TO).from(OWNERSHIP)
                .where(OWNERSHIP.UNIT_ID.eq(w3)).orderBy(OWNERSHIP.ID)
                .fetch(r -> new Owned(r.value1(), String.valueOf(r.value2()), String.valueOf(r.value3())));
    }

    private String process(String sale) {
        long process = ((Number) JsonPath.read(sale, "$.processId")).longValue();
        return body(get(manager, "/api/v1/processes/" + process));
    }

    @Test
    void aLetUnitIsSoldAndTheTenantsAreInformedAfterTheLandRegisterEntry() {
        long lease = lease(w3, LocalDate.of(2026, 1, 1));
        String bertOnly = "[{\"contactId\": %d, \"shareNumerator\": 1, \"shareDenominator\": 1}]".formatted(bert);

        // The check of the wizard shows the changes, the lease with its deposit and the skipped steps.
        String check = body(post(manager, "/api/v1/properties/" + propertyId + "/sales/check",
                saleRequest(annaW3, bertOnly)));
        assertThat(JsonPath.<List<String>>read(check, "$.changes[*].kind")).containsExactly("END", "BUYER");
        assertThat(JsonPath.<String>read(check, "$.changes[0].validTo")).isEqualTo("2027-04-15");
        assertThat(JsonPath.<List<Integer>>read(check, "$.leases[*].leaseId")).containsExactly((int) lease);
        assertThat(JsonPath.<List<Double>>read(check, "$.leases[*].depositAmount")).containsExactly(2700.0);
        assertThat(JsonPath.<List<String>>read(check, "$.skippedSteps")).hasSize(3);
        assertThat(post(clerk, "/api/v1/properties/" + propertyId + "/sales", saleRequest(annaW3, bertOnly)))
                .hasStatus(HttpStatus.FORBIDDEN);
        // The buyers' shares must equal the share sold.
        assertThat(post(manager, "/api/v1/properties/" + propertyId + "/sales", saleRequest(annaW3,
                "[{\"contactId\": %d, \"shareNumerator\": 1, \"shareDenominator\": 2}]".formatted(bert))))
                .hasStatus(HttpStatus.BAD_REQUEST);

        String sale = record(saleRequest(annaW3, bertOnly));
        long saleId = ((Number) JsonPath.read(sale, "$.id")).longValue();
        // Anna ends on 15.04.2027, Bert owns from 16.04.2027.
        assertThat(ownershipsOfW3()).containsExactly(new Owned(anna, "2020-01-01", "2027-04-15"),
                new Owned(bert, "2027-04-16", "null"));
        assertThat(JsonPath.<List<String>>read(sale, "$.items[0].buyers[*].share")).containsExactly("1/1");

        // The process runs; no WEG, no consent, no pre-emption right: those steps are skipped with the reason.
        String process = process(sale);
        assertThat(JsonPath.<String>read(process, "$.status")).isEqualTo("RUNNING");
        assertThat(JsonPath.<String>read(process, "$.objectType")).isEqualTo("OWNERSHIP_CHANGE");
        assertThat(JsonPath.<List<Integer>>read(process, "$.steps[?(@.status == 'SKIPPED')].position"))
                .containsExactly(1, 2, 8);
        assertThat(JsonPath.<String>read(process, "$.steps[8].skipReason")).isNotBlank();
        assertThat(JsonPath.<String>read(process, "$.steps[4].status")).isEqualTo("WAITING");

        // A later sale of W3 with an earlier transfer is refused.
        long bertW3 = owner.select(OWNERSHIP.ID).from(OWNERSHIP)
                .where(OWNERSHIP.UNIT_ID.eq(w3), OWNERSHIP.OWNER_CONTACT_ID.eq(bert)).fetchSingle(OWNERSHIP.ID);
        assertThat(post(manager, "/api/v1/properties/" + propertyId + "/sales/check", """
                {"transferDate": "2027-04-10", "items": [{"sellerOwnershipId": %d, "soldShareNumerator": 1,
                 "soldShareDenominator": 1, "buyers": [{"contactId": %d, "shareNumerator": 1,
                 "shareDenominator": 1}]}]}
                """.formatted(bertW3, anna))).hasStatus(HttpStatus.BAD_REQUEST);

        // The land register date completes its step; the tenant letter step opens 14 days later.
        String dated = body(put(manager, "/api/v1/sales/" + saleId + "/land-register-date",
                "{\"landRegisterDate\": \"2027-05-10\", \"version\": 0}"));
        assertThat(JsonPath.<String>read(dated, "$.landRegisterDate")).isEqualTo("2027-05-10");
        process = process(sale);
        assertThat(JsonPath.<String>read(process, "$.steps[3].status")).isEqualTo("DONE");
        assertThat(JsonPath.<String>read(process, "$.steps[3].completion")).isEqualTo("AUTOMATIC");
        assertThat(JsonPath.<String>read(process, "$.steps[4].status")).isEqualTo("OPEN");
        assertThat(JsonPath.<String>read(process, "$.steps[4].dueDate")).isEqualTo("2027-05-24");

        // The change of landlord goes to every lease of the sold unit and completes the step.
        assertThat(JsonPath.<Integer>read(body(post(manager, "/api/v1/sales/" + saleId + "/tenant-letters", "")),
                "$.letters")).isEqualTo(1);
        assertThat(JsonPath.<String>read(process(sale), "$.steps[4].status")).isEqualTo("DONE");
        assertThat(body(get(manager, "/api/v1/leases/" + lease + "/documents"))).contains("Wechsel des Vermieters");

        // With a step after the contract done, the sale cannot be undone any more.
        assertThat(JsonPath.<Boolean>read(body(get(manager, "/api/v1/sales/" + saleId)), "$.undoable")).isFalse();
        assertThat(post(manager, "/api/v1/sales/" + saleId + "/cancellation",
                "{\"reason\": \"Fehler\", \"version\": 1}")).hasStatus(HttpStatus.CONFLICT);
        assertThat(JsonPath.<List<Integer>>read(body(get(manager, "/api/v1/properties/" + propertyId
                + "/sales?unitId=" + w3)), "$[*].id")).containsExactly((int) saleId);
    }

    @Test
    void aSaleIsUndoneWhileOnlyTheContractIsOnFile() {
        // Vacant W3: the steps about tenants are skipped too.
        String sale = record(saleRequest(annaW3,
                "[{\"contactId\": %d, \"shareNumerator\": 1, \"shareDenominator\": 2}, {\"contactId\": %d, \"shareNumerator\": 1, \"shareDenominator\": 2}]"
                        .formatted(bert, contact("Clara", "Gamma"))));
        long saleId = ((Number) JsonPath.read(sale, "$.id")).longValue();
        assertThat(ownershipsOfW3()).hasSize(3);
        assertThat(JsonPath.<List<Integer>>read(process(sale), "$.steps[?(@.status == 'SKIPPED')].position"))
                .containsExactly(1, 2, 4, 5, 6, 7, 8);
        assertThat(JsonPath.<Boolean>read(sale, "$.undoable")).isTrue();
        assertThat(post(manager, "/api/v1/sales/" + saleId + "/cancellation",
                "{\"reason\": \"\", \"version\": 0}")).hasStatus(HttpStatus.BAD_REQUEST);

        String undone = body(post(manager, "/api/v1/sales/" + saleId + "/cancellation",
                "{\"reason\": \"Kaufvertrag nicht zustande gekommen\", \"version\": 0}"));
        assertThat(JsonPath.<String>read(undone, "$.status")).isEqualTo("CANCELLED");
        assertThat(ownershipsOfW3()).containsExactly(new Owned(anna, "2020-01-01", "null"));
        assertThat(JsonPath.<String>read(process(sale), "$.status")).isEqualTo("CANCELLED");
        // A cancelled sale does not block a new one.
        record(saleRequest(annaW3, "[{\"contactId\": %d, \"shareNumerator\": 1, \"shareDenominator\": 1}]"
                .formatted(bert)));
    }

    @Test
    void aWegUnitAccountSplitsAtTheTransferAndTheArrearsStay() {
        long community = id(post(manager, "/api/v1/properties/" + propertyId + "/community", """
                {"name": "WEG Lindenhof", "totalShares": 1000, "votingPrinciple": "HEAD",
                 "managementStart": "2026-01-01", "saleConsentRequired": true}
                """));
        long account = owner.insertInto(UNIT_ACCOUNT).set(UNIT_ACCOUNT.TENANT_ID, tenant)
                .set(UNIT_ACCOUNT.COMMUNITY_ID, community).set(UNIT_ACCOUNT.UNIT_ID, w3)
                .set(UNIT_ACCOUNT.REFERENCE, "W-%06d".formatted(Math.abs(UUID.randomUUID().hashCode() % 1000000)))
                .set(UNIT_ACCOUNT.VALID_FROM, LocalDate.of(2026, 1, 1))
                .returning(UNIT_ACCOUNT.ID).fetchSingle(UNIT_ACCOUNT.ID);
        TestUser accountant = database.createUser(tenant, "ACCOUNTANT");
        // 250.00 house money arrears of Anna, due before the transfer.
        assertThat(post(accountant, "/api/v1/unit-accounts/" + account + "/charges", """
                {"amount": 250.00, "dueDate": "2027-04-01", "description": "Hausgeld April"}
                """)).hasStatusOk();

        String check = body(post(manager, "/api/v1/properties/" + propertyId + "/sales/check",
                saleRequest(annaW3, "[{\"contactId\": %d, \"shareNumerator\": 1, \"shareDenominator\": 1}]"
                        .formatted(bert))));
        assertThat(JsonPath.<List<Double>>read(check, "$.accounts[*].openAtTransfer")).containsExactly(250.0);
        assertThat(JsonPath.<List<String>>read(check, "$.warnings[*].code")).contains("HOUSE_MONEY_ARREARS");

        String sale = record(saleRequest(annaW3, "[{\"contactId\": %d, \"shareNumerator\": 1, \"shareDenominator\": 1}]"
                .formatted(bert)));
        assertThat(JsonPath.<Boolean>read(sale, "$.items[0].unitAccountSplit")).isTrue();
        var accounts = owner.select(UNIT_ACCOUNT.ID, UNIT_ACCOUNT.VALID_FROM, UNIT_ACCOUNT.VALID_TO).from(UNIT_ACCOUNT)
                .where(UNIT_ACCOUNT.UNIT_ID.eq(w3)).orderBy(UNIT_ACCOUNT.VALID_FROM).fetch();
        assertThat(accounts).hasSize(2);
        assertThat(accounts.get(0).value3()).isEqualTo(LocalDate.of(2027, 4, 15));
        assertThat(accounts.get(1).value2()).isEqualTo(TRANSFER);
        // The arrears stay on Anna's account.
        assertThat(owner.select(CHARGE.UNIT_ACCOUNT_ID).from(CHARGE).where(CHARGE.UNIT_ACCOUNT_ID.in(
                accounts.get(0).value1(), accounts.get(1).value1())).fetch(CHARGE.UNIT_ACCOUNT_ID))
                .containsExactly(account);
        // WEG with consent: the consent and house money steps apply.
        String process = process(sale);
        assertThat(JsonPath.<String>read(process, "$.steps[2].status")).isEqualTo("OPEN");
        assertThat(JsonPath.<String>read(process, "$.steps[8].status")).isEqualTo("OPEN");
        long saleId = ((Number) JsonPath.read(sale, "$.id")).longValue();
        assertThat(post(manager, "/api/v1/sales/" + saleId + "/consent-letter",
                "{\"contactId\": %d}".formatted(anna))).hasStatusOk();
        assertThat(JsonPath.<String>read(process(sale), "$.steps[2].status")).isEqualTo("DONE");

        // Undoing is not possible now (the consent step is done).
        assertThat(JsonPath.<Boolean>read(body(get(manager, "/api/v1/sales/" + saleId)), "$.undoable")).isFalse();
    }

    @Test
    void aSaleOfAWegUnitIsUndoneWithItsAccounts() {
        long community = id(post(manager, "/api/v1/properties/" + propertyId + "/community", """
                {"name": "WEG Lindenhof", "totalShares": 1000, "votingPrinciple": "HEAD",
                 "managementStart": "2026-01-01"}
                """));
        owner.insertInto(UNIT_ACCOUNT).set(UNIT_ACCOUNT.TENANT_ID, tenant).set(UNIT_ACCOUNT.COMMUNITY_ID, community)
                .set(UNIT_ACCOUNT.UNIT_ID, w3)
                .set(UNIT_ACCOUNT.REFERENCE, "W-%06d".formatted(Math.abs(UUID.randomUUID().hashCode() % 1000000)))
                .set(UNIT_ACCOUNT.VALID_FROM, LocalDate.of(2026, 1, 1)).execute();
        String sale = record(saleRequest(annaW3, "[{\"contactId\": %d, \"shareNumerator\": 1, \"shareDenominator\": 1}]"
                .formatted(bert)));
        // Without the consent requirement the consent step is skipped.
        assertThat(JsonPath.<String>read(process(sale), "$.steps[2].status")).isEqualTo("SKIPPED");
        long saleId = ((Number) JsonPath.read(sale, "$.id")).longValue();
        assertThat(post(manager, "/api/v1/sales/" + saleId + "/cancellation",
                "{\"reason\": \"Rücktritt\", \"version\": 0}")).hasStatusOk();
        var accounts = owner.select(UNIT_ACCOUNT.VALID_TO).from(UNIT_ACCOUNT).where(UNIT_ACCOUNT.UNIT_ID.eq(w3))
                .fetch(UNIT_ACCOUNT.VALID_TO);
        assertThat(accounts).hasSize(1).containsOnlyNulls();
        assertThat(ownershipsOfW3()).containsExactly(new Owned(anna, "2020-01-01", "null"));
    }

    @Test
    void theOwnerStatementOverTheTransferSplitsByBookingDate() {
        long lease = lease(w3, LocalDate.of(2027, 1, 1));
        // Rent 900.00 received on 03.04.2027 and 03.05.2027; a bill of 300.00 paid on 20.04.2027.
        for (int month : new int[] {4, 5}) {
            LocalDate first = LocalDate.of(2027, month, 1);
            long charge = owner.insertInto(CHARGE).set(CHARGE.TENANT_ID, tenant).set(CHARGE.LEASE_ID, lease)
                    .set(CHARGE.TYPE, "RENT").set(CHARGE.RENT_COMPONENT_TYPE, "BASE_RENT").set(CHARGE.ORIGIN, "GENERATED")
                    .set(CHARGE.PERIOD_FROM, first).set(CHARGE.PERIOD_TO, first.plusMonths(1).minusDays(1))
                    .set(CHARGE.DUE_DATE, first).set(CHARGE.AMOUNT, new BigDecimal("900.00"))
                    .returning(CHARGE.ID).fetchSingle(CHARGE.ID);
            long payment = owner.insertInto(PAYMENT).set(PAYMENT.TENANT_ID, tenant)
                    .set(PAYMENT.BOOKING_DATE, first.withDayOfMonth(3)).set(PAYMENT.AMOUNT, new BigDecimal("900.00"))
                    .set(PAYMENT.DIRECTION, "IN").set(PAYMENT.SOURCE, "MANUAL").set(PAYMENT.STATUS, "ALLOCATED")
                    .set(PAYMENT.LEASE_ID, lease).returning(PAYMENT.ID).fetchSingle(PAYMENT.ID);
            owner.insertInto(PAYMENT_ALLOCATION).set(PAYMENT_ALLOCATION.TENANT_ID, tenant)
                    .set(PAYMENT_ALLOCATION.PAYMENT_ID, payment).set(PAYMENT_ALLOCATION.CHARGE_ID, charge)
                    .set(PAYMENT_ALLOCATION.AMOUNT, new BigDecimal("900.00")).execute();
        }
        long repairs = owner.insertInto(COST_TYPE).set(COST_TYPE.TENANT_ID, tenant).set(COST_TYPE.CODE, "REPAIRS_T")
                .set(COST_TYPE.NAME, "Reparatur").set(COST_TYPE.APPORTIONABLE_BY_DEFAULT, false)
                .set(COST_TYPE.DEFAULT_ALLOCATION_KEY, "AREA").set(COST_TYPE.EXPENSE_GROUP, "MAINTENANCE")
                .set(COST_TYPE.TAX_CATEGORY, "MAINTENANCE").returning(COST_TYPE.ID).fetchSingle(COST_TYPE.ID);
        owner.insertInto(BILL).set(BILL.TENANT_ID, tenant).set(BILL.PROPERTY_ID, propertyId)
                .set(BILL.UNIT_ID, w3).set(BILL.COST_TYPE_ID, repairs).set(BILL.INVOICE_DATE, LocalDate.of(2027, 4, 18))
                .set(BILL.PAID_DATE, LocalDate.of(2027, 4, 20)).set(BILL.GROSS_AMOUNT, new BigDecimal("300.00"))
                .set(BILL.APPORTIONABLE_AMOUNT, BigDecimal.ZERO).execute();
        record(saleRequest(annaW3, "[{\"contactId\": %d, \"shareNumerator\": 1, \"shareDenominator\": 1}]"
                .formatted(bert)));

        TestUser accountant = database.createUser(tenant, "ACCOUNTANT");
        long statement = id(post(accountant, "/api/v1/owner-statements",
                "{\"propertyId\": %d, \"periodFrom\": \"2027-04-01\", \"periodTo\": \"2027-05-31\"}"
                        .formatted(propertyId)));
        String shares = body(get(accountant, "/api/v1/owner-statements/" + statement + "/shares"));
        // Cash basis by booking date: Anna gets April's rent 900.00; Bert May's 900.00 minus the bill 300.00.
        assertThat(JsonPath.<List<Double>>read(shares, "$[?(@.ownerName == 'Alpha, Anna')].income"))
                .containsExactly(900.0);
        assertThat(JsonPath.<List<Double>>read(shares, "$[?(@.ownerName == 'Alpha, Anna')].expenses"))
                .containsExactly(0.0);
        assertThat(JsonPath.<List<Double>>read(shares, "$[?(@.ownerName == 'Beta, Bert')].income"))
                .containsExactly(900.0);
        assertThat(JsonPath.<List<Double>>read(shares, "$[?(@.ownerName == 'Beta, Bert')].expenses"))
                .containsExactly(300.0);
        // The check of a later sale names the owner statement covering the transfer.
        long bertW3 = owner.select(OWNERSHIP.ID).from(OWNERSHIP)
                .where(OWNERSHIP.UNIT_ID.eq(w3), OWNERSHIP.OWNER_CONTACT_ID.eq(bert)).fetchSingle(OWNERSHIP.ID);
        String check = body(post(manager, "/api/v1/properties/" + propertyId + "/sales/check", """
                {"transferDate": "2027-05-20", "items": [{"sellerOwnershipId": %d, "soldShareNumerator": 1,
                 "soldShareDenominator": 1, "buyers": [{"contactId": %d, "shareNumerator": 1,
                 "shareDenominator": 1}]}]}
                """.formatted(bertW3, anna)));
        assertThat(JsonPath.<List<String>>read(check, "$.warnings[*].code")).contains("OWNER_STATEMENT_DRAFT");
    }

    // HTTP helpers

    private MvcTestResult get(TestUser user, String uri) {
        return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user)).exchange();
    }

    private MvcTestResult post(TestUser user, String uri, String json) {
        return mvc.post().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user))
                .contentType(MediaType.APPLICATION_JSON).content(json.getBytes(StandardCharsets.UTF_8)).exchange();
    }

    private MvcTestResult put(TestUser user, String uri, String json) {
        return mvc.put().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user))
                .contentType(MediaType.APPLICATION_JSON).content(json.getBytes(StandardCharsets.UTF_8)).exchange();
    }

    private String bearer(TestUser user) {
        return "Bearer " + tokens.forSubject(user.subject());
    }

    private static long id(MvcTestResult result) {
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return ((Number) JsonPath.read(body(result), "$.id")).longValue();
    }

    private static String body(MvcTestResult result) {
        return new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
    }
}
