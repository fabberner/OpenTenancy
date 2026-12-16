package org.opentenancy.accounting;

import static org.opentenancy.jooq.Tables.BILL;
import static org.opentenancy.jooq.Tables.CHARGE;
import static org.opentenancy.jooq.Tables.COST_TYPE;
import static org.opentenancy.jooq.Tables.DOCUMENT;
import static org.opentenancy.jooq.Tables.LEASE;
import static org.opentenancy.jooq.Tables.NOTIFICATION;
import static org.opentenancy.jooq.Tables.OUTGOING_EMAIL;
import static org.opentenancy.jooq.Tables.OWNER_PAYOUT;
import static org.opentenancy.jooq.Tables.OWNER_REPORT;
import static org.opentenancy.jooq.Tables.PAYMENT;
import static org.opentenancy.jooq.Tables.PAYMENT_ALLOCATION;
import static org.opentenancy.jooq.Tables.PORTAL_ACCOUNT;
import static org.opentenancy.jooq.Tables.TICKET;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.UnsupportedEncodingException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.opentenancy.templates.DocumentType;
import org.opentenancy.templates.GoldenText;
import org.opentenancy.shared.jobs.NightlyJob;
import org.opentenancy.shared.jobs.NightlyJobs;
import org.opentenancy.shared.tenant.TenantContext;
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
 * The monthly owner report (requirement 186): a hand-calculated month and the job that creates, shares and emails the
 * reports of the previous month.
 */
@IntegrationTest
class MonthlyOwnerReportIntegrationTest {


    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    @Autowired
    private MonthlyOwnerReportJob job;

    @Autowired
    private NightlyJobs nightly;

    private long tenant;
    private String organization;
    private TestUser manager;
    private long property;
    private long flat1;
    private long flat2;

    private String bearer() {
        return "Bearer " + tokens.forSubject(manager.subject(), "Manager", manager.subject() + "@example.com");
    }

    private MvcTestResult get(String uri) {
        return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer()).exchange();
    }

    private MvcTestResult send(String method, String uri, String json) {
        var request = "PUT".equals(method) ? mvc.put() : mvc.post();
        return request.uri(uri).header(HttpHeaders.AUTHORIZATION, bearer()).contentType(MediaType.APPLICATION_JSON)
                .content(json.getBytes(StandardCharsets.UTF_8)).exchange();
    }

    private static String body(MvcTestResult result) {
        try {
            return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static long id(MvcTestResult result) {
        assertThat(result.getResponse().getStatus()).as(body(result)).isBetween(200, 299);
        return ((Number) JsonPath.read(body(result), "$.id")).longValue();
    }

    private DSLContext db() {
        return database.asOwner();
    }

    private long contact(String first, String last, String email) {
        return id(send("POST", "/api/v1/contacts", """
                {"kind": "PERSON", "firstName": "%s", "lastName": "%s", "email": %s}
                """.formatted(first, last, email == null ? "null" : "\"" + email + "\"")));
    }

    private void own(long owner, int numerator, int denominator) {
        id(send("POST", "/api/v1/properties/" + property + "/ownerships", """
                {"ownerContactId": %d, "shareNumerator": %d, "shareDenominator": %d}
                """.formatted(owner, numerator, denominator)));
    }

    private long lease(long unit, LocalDate start, long tenantContact) {
        long lease = id(send("POST", "/api/v1/leases", """
                {"propertyId": %d, "unitIds": [%d], "usage": "RESIDENTIAL", "startDate": "%s",
                 "noticePeriodMonths": 3, "rentType": "STANDARD", "parties": [{"contactId": %d, "role": "TENANT"}],
                 "rentComponents": [{"type": "BASE_RENT", "amount": 800.00}], "numberOfPersons": 1,
                 "activate": true}
                """.formatted(property, unit, start, tenantContact)));
        // The charges of the example are set by hand.
        db().deleteFrom(PAYMENT_ALLOCATION).where(PAYMENT_ALLOCATION.CHARGE_ID.in(
                db().select(CHARGE.ID).from(CHARGE).where(CHARGE.LEASE_ID.eq(lease)))).execute();
        db().deleteFrom(CHARGE).where(CHARGE.LEASE_ID.eq(lease)).execute();
        return lease;
    }

    private long charge(long lease, LocalDate due, String amount) {
        return db().insertInto(CHARGE).set(CHARGE.TENANT_ID, tenant).set(CHARGE.LEASE_ID, lease)
                .set(CHARGE.TYPE, "RENT").set(CHARGE.RENT_COMPONENT_TYPE, "BASE_RENT").set(CHARGE.ORIGIN, "MANUAL").set(CHARGE.PERIOD_FROM, due.withDayOfMonth(1))
                .set(CHARGE.PERIOD_TO, due.withDayOfMonth(due.lengthOfMonth())).set(CHARGE.AMOUNT, new BigDecimal(amount))
                .set(CHARGE.DUE_DATE, due).returning(CHARGE.ID).fetchSingle().getId();
    }

    private long payment(LocalDate booked, String amount, String direction) {
        return db().insertInto(PAYMENT).set(PAYMENT.TENANT_ID, tenant).set(PAYMENT.BOOKING_DATE, booked)
                .set(PAYMENT.AMOUNT, new BigDecimal(amount)).set(PAYMENT.DIRECTION, direction)
                .set(PAYMENT.SOURCE, "MANUAL").set(PAYMENT.STATUS, "ALLOCATED")
                .returning(PAYMENT.ID).fetchSingle().getId();
    }

    private void pay(long charge, LocalDate booked, String amount) {
        long payment = payment(booked, amount, "IN");
        db().insertInto(PAYMENT_ALLOCATION).set(PAYMENT_ALLOCATION.TENANT_ID, tenant)
                .set(PAYMENT_ALLOCATION.PAYMENT_ID, payment).set(PAYMENT_ALLOCATION.CHARGE_ID, charge)
                .set(PAYMENT_ALLOCATION.AMOUNT, new BigDecimal(amount)).execute();
    }

    private void bill(LocalDate invoiceDate, String gross, Long ticket) {
        long costType = db().select(COST_TYPE.ID).from(COST_TYPE).where(COST_TYPE.TENANT_ID.eq(tenant))
                .orderBy(COST_TYPE.ID).limit(1).fetchSingle(COST_TYPE.ID);
        db().insertInto(BILL).set(BILL.TENANT_ID, tenant).set(BILL.PROPERTY_ID, property)
                .set(BILL.COST_TYPE_ID, costType).set(BILL.INVOICE_DATE, invoiceDate)
                .set(BILL.GROSS_AMOUNT, new BigDecimal(gross)).set(BILL.APPORTIONABLE_AMOUNT, BigDecimal.ZERO)
                .set(BILL.STATUS, "RECORDED").set(BILL.TICKET_ID, ticket).execute();
    }

    private static OffsetDateTime at(int month, int day) {
        return OffsetDateTime.of(2026, month, day, 10, 0, 0, 0, ZoneOffset.UTC);
    }

    @BeforeEach
    void setUp() {
        organization = "Eigentümerbericht " + UUID.randomUUID();
        tenant = database.createOrganization(organization);
        manager = database.createUser(tenant, "MANAGER");
        property = id(send("POST", "/api/v1/properties", """
                {"name": "Ahornhof", "address": {"street": "Ahornweg", "houseNumber": "9",
                 "zipCode": "10115", "city": "Berlin"}}
                """));
        long building = ((Number) JsonPath.read(body(get("/api/v1/properties/" + property)), "$.buildings[0].id"))
                .longValue();
        flat1 = id(send("POST", "/api/v1/properties/" + property + "/units",
                "{\"type\": \"APARTMENT\", \"name\": \"WE 1\", \"buildingId\": %d, \"areaSqm\": 60}".formatted(building)));
        flat2 = id(send("POST", "/api/v1/properties/" + property + "/units",
                "{\"type\": \"APARTMENT\", \"name\": \"WE 2\", \"buildingId\": %d, \"areaSqm\": 40}".formatted(building)));
    }

    /**
     * November 2026, owner Olga with half of the property:
     * <ul>
     * <li>WE 1 (M-A): rent 800.00 due 3 Nov; 500.00 paid 10 Nov, 300.00 only on 2 Dec → received 500.00, arrears 300.00
     * at month end (October 800.00 fully paid in October).</li>
     * <li>WE 2 (M-B): let from 16 Nov → vacant 1–15 Nov = 15 days; rent 300.00 due and paid on 16 Nov.</li>
     * <li>Totals: target 800 + 300 = 1,100.00; received 500 + 300 = 800.00; arrears 300.00.</li>
     * <li>Ticket opened 5 Nov, done 20 Nov, bill 238.00 → ticket costs 238.00; another bill 119.00 → bills 357.00,
     * Olga's half 178.50; a December bill is left out.</li>
     * <li>Payout of 400.00 to Olga on 25 Nov.</li>
     * </ul>
     */
    @Test
    void theFiguresOfAHandCalculatedMonth() {
        long olga = contact("Olga", "Eigner", "olga@example.com");
        own(olga, 1, 2);
        own(contact("Otto", "Eigner", null), 1, 2);
        long tenantA = contact("Anna", "Mieter", null);
        long tenantB = contact("Bert", "Mieter", null);
        long leaseA = lease(flat1, LocalDate.of(2026, 1, 1), tenantA);
        long leaseB = lease(flat2, LocalDate.of(2026, 11, 16), tenantB);
        String refA = db().select(LEASE.REFERENCE).from(LEASE).where(LEASE.ID.eq(leaseA)).fetchSingle(LEASE.REFERENCE);

        long october = charge(leaseA, LocalDate.of(2026, 10, 3), "800.00");
        pay(october, LocalDate.of(2026, 10, 5), "800.00");
        long november = charge(leaseA, LocalDate.of(2026, 11, 3), "800.00");
        pay(november, LocalDate.of(2026, 11, 10), "500.00");
        pay(november, LocalDate.of(2026, 12, 2), "300.00");
        long half = charge(leaseB, LocalDate.of(2026, 11, 16), "300.00");
        pay(half, LocalDate.of(2026, 11, 16), "300.00");

        long ticket = id(send("POST", "/api/v1/tickets", """
                {"propertyId": %d, "title": "Heizung kalt", "priority": "NORMAL", "reportedAt": "2026-11-05"}
                """.formatted(property)));
        db().update(TICKET).set(TICKET.CREATED_AT, at(11, 5)).set(TICKET.STATUS, "DONE")
                .set(TICKET.DONE_AT, at(11, 20)).where(TICKET.ID.eq(ticket)).execute();
        bill(LocalDate.of(2026, 11, 21), "238.00", ticket);
        bill(LocalDate.of(2026, 11, 12), "119.00", null);
        bill(LocalDate.of(2026, 12, 1), "999.00", null);

        long payout = payment(LocalDate.of(2026, 11, 25), "400.00", "OUT");
        db().insertInto(OWNER_PAYOUT).set(OWNER_PAYOUT.TENANT_ID, tenant).set(OWNER_PAYOUT.PAYMENT_ID, payout)
                .set(OWNER_PAYOUT.OWNER_CONTACT_ID, olga).set(OWNER_PAYOUT.PROPERTY_ID, property).execute();

        assertThat(get("/api/v1/owner-reports/preview?contactId=%d&period=2026-11".formatted(olga))).hasStatusOk()
                .bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.totals.target").isEqualTo(1100.0);
                    json.assertThat().extractingPath("$.totals.received").isEqualTo(800.0);
                    json.assertThat().extractingPath("$.totals.arrears").isEqualTo(300.0);
                    json.assertThat().extractingPath("$.totals.vacancyDays").isEqualTo(15);
                    json.assertThat().extractingPath("$.totals.ticketCosts").isEqualTo(238.0);
                    json.assertThat().extractingPath("$.totals.bills").isEqualTo(178.5);
                    json.assertThat().extractingPath("$.totals.payouts").isEqualTo(400.0);
                    json.assertThat().extractingPath("$.sections[0].shareDenominator").isEqualTo(2);
                    json.assertThat().extractingPath("$.sections[0].billsTotal").isEqualTo(357.0);
                    json.assertThat().extractingPath("$.sections[0].leases[0].lease").isEqualTo(refA);
                    json.assertThat().extractingPath("$.sections[0].leases[0].received").isEqualTo(500.0);
                    json.assertThat().extractingPath("$.sections[0].vacancy[0].unit").isEqualTo("WE 2");
                    json.assertThat().extractingPath("$.sections[0].tickets[0].opened").isEqualTo(true);
                    json.assertThat().extractingPath("$.sections[0].tickets[0].closed").isEqualTo(true);
                });
        // No tenant names in the report.
        assertThat(body(get("/api/v1/owner-reports/preview?contactId=%d&period=2026-11".formatted(olga))))
                .doesNotContain("Mieter");
        MvcTestResult pdf = get("/api/v1/owner-reports/preview.pdf?contactId=%d&period=2026-11".formatted(olga));
        assertThat(pdf).hasStatusOk().hasContentType(MediaType.APPLICATION_PDF);
        // Requirement 217, L38: the text of the owner report stays as it is.
        GoldenText.assertMatches(DocumentType.OWNER_REPORT, "de", pdf.getResponse().getContentAsByteArray(),
                GoldenText.values(Map.of("organization", organization, "leaseA", refA, "leaseB",
                        db().select(LEASE.REFERENCE).from(LEASE).where(LEASE.ID.eq(leaseB))
                                .fetchSingle(LEASE.REFERENCE)),
                        GoldenText.dates("today", LocalDate.now(java.time.ZoneId.of("Europe/Berlin")))));
        assertThat(get("/api/v1/owner-reports/preview?contactId=%d&period=2026-11".formatted(tenantA)))
                .hasStatus(HttpStatus.NOT_FOUND);

        // Creating now: Olga by email, Otto without email address gets the PDF stored only.
        assertThat(send("POST", "/api/v1/owner-reports/2026-11", "{}")).hasStatusOk().bodyJson()
                .extractingPath("$.created").isEqualTo(2);
        assertThat(send("POST", "/api/v1/owner-reports/2026-11", "{}")).bodyJson()
                .extractingPath("$.created").isEqualTo(0);
        assertThat(get("/api/v1/owner-reports?period=2026-11")).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.owners[?(@.contactId == %d)].delivery".formatted(olga)).asArray()
                    .containsExactly("EMAIL");
            json.assertThat().extractingPath("$.owners.length()").isEqualTo(2);
        });
        assertThat(db().fetchCount(OUTGOING_EMAIL, OUTGOING_EMAIL.TENANT_ID.eq(tenant),
                OUTGOING_EMAIL.SOURCE.eq("OWNER_REPORT"))).isEqualTo(1);
    }

    @Test
    void theJobCreatesTheReportsOfThePreviousMonthForOwnersWhoWantThem() {
        long portalOwner = contact("Paula", "Portal", "paula@example.com");
        long emailOwner = contact("Erik", "Email", "erik@example.com");
        long offOwner = contact("Olaf", "Aus", "olaf@example.com");
        own(portalOwner, 1, 3);
        own(emailOwner, 1, 3);
        own(offOwner, 1, 3);
        db().insertInto(PORTAL_ACCOUNT).set(PORTAL_ACCOUNT.TENANT_ID, tenant).set(PORTAL_ACCOUNT.CONTACT_ID, portalOwner)
                .set(PORTAL_ACCOUNT.SUBJECT, UUID.randomUUID().toString()).set(PORTAL_ACCOUNT.STATUS, "ACTIVE")
                .set(PORTAL_ACCOUNT.ACTIVATED_AT, OffsetDateTime.now()).execute();
        assertThat(send("PUT", "/api/v1/owner-reports/owners/" + offOwner, "{\"enabled\": false}"))
                .hasStatus(HttpStatus.NO_CONTENT);

        // Switched off for the organization: nothing happens.
        assertThat(send("PUT", "/api/v1/owner-reports/settings", "{\"enabled\": false}"))
                .hasStatus(HttpStatus.NO_CONTENT);
        nightly.runNow(job);
        assertThat(db().fetchCount(OWNER_REPORT, OWNER_REPORT.TENANT_ID.eq(tenant))).isZero();

        assertThat(send("PUT", "/api/v1/owner-reports/settings", "{\"enabled\": true}"))
                .hasStatus(HttpStatus.NO_CONTENT);
        nightly.runNow(job);
        nightly.runNow(job);
        LocalDate period = YearMonth.now().minusMonths(1).atDay(1);
        assertThat(db().select(OWNER_REPORT.CONTACT_ID, OWNER_REPORT.DELIVERY).from(OWNER_REPORT)
                .where(OWNER_REPORT.TENANT_ID.eq(tenant), OWNER_REPORT.PERIOD.eq(period))
                .orderBy(OWNER_REPORT.CONTACT_ID).fetch().map(r -> r.value1() + ":" + r.value2()))
                .containsExactly(portalOwner + ":PORTAL", emailOwner + ":EMAIL");
        // The portal owner's report is shared in the portal; the other one went by email.
        long document = db().select(OWNER_REPORT.DOCUMENT_ID).from(OWNER_REPORT)
                .where(OWNER_REPORT.CONTACT_ID.eq(portalOwner)).fetchSingle(OWNER_REPORT.DOCUMENT_ID);
        assertThat(db().select(DOCUMENT.PORTAL_AUDIENCE).from(DOCUMENT).where(DOCUMENT.ID.eq(document))
                .fetchSingle(DOCUMENT.PORTAL_AUDIENCE)).isNotEqualTo("NONE");
        assertThat(db().fetchCount(OUTGOING_EMAIL, OUTGOING_EMAIL.TENANT_ID.eq(tenant),
                OUTGOING_EMAIL.SOURCE.eq("OWNER_REPORT"))).isEqualTo(1);
        assertThat(get("/api/v1/owner-reports")).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.enabled").isEqualTo(true);
            json.assertThat().extractingPath("$.owners[?(@.contactId == %d)].switchedOff".formatted(offOwner))
                    .asArray().containsExactly(true);
        });
    }

    @Test
    void ownersNobodyReachesAreReportedOnceForTheMonth() {
        own(contact("Ida", "Post", null), 1, 1);
        assertThat(send("PUT", "/api/v1/owner-reports/settings", "{\"enabled\": true}"))
                .hasStatus(HttpStatus.NO_CONTENT);

        nightly.runNow(job);
        nightly.runNow(job);

        YearMonth month = YearMonth.now().minusMonths(1);
        assertThat(db().select(NOTIFICATION.RECORD_ID).from(NOTIFICATION)
                .where(NOTIFICATION.TENANT_ID.eq(tenant), NOTIFICATION.KIND.eq("OWNER_REPORT_BY_POST"))
                .fetchSet(NOTIFICATION.RECORD_ID))
                .containsExactly(month.getYear() * 100L + month.getMonthValue());
    }

    @Test
    void theJobMakesUpForTheMonthsTheApplicationWasOff() {
        long owner = contact("Erik", "Email", "erik@example.com");
        own(owner, 1, 1);
        assertThat(send("PUT", "/api/v1/owner-reports/settings", "{\"enabled\": true}"))
                .hasStatus(HttpStatus.NO_CONTENT);
        YearMonth month = YearMonth.now();

        TenantContext.callWithTenant(tenant, () -> job.run(new NightlyJob.Due(
                List.of(month.minusMonths(1).atDay(5), month.atDay(5)), Instant.now())));

        assertThat(db().select(OWNER_REPORT.PERIOD).from(OWNER_REPORT).where(OWNER_REPORT.TENANT_ID.eq(tenant))
                .orderBy(OWNER_REPORT.PERIOD).fetch(OWNER_REPORT.PERIOD))
                .containsExactly(month.minusMonths(2).atDay(1), month.minusMonths(1).atDay(1));
    }
}
