package org.opentenancy.condominium;

import static org.opentenancy.jooq.Tables.BILL;
import static org.opentenancy.jooq.Tables.CHARGE;
import static org.opentenancy.jooq.Tables.COST_TYPE;
import static org.opentenancy.jooq.Tables.OWNERSHIP;
import static org.opentenancy.jooq.Tables.PAYMENT;
import static org.opentenancy.jooq.Tables.PAYMENT_ALLOCATION;
import static org.opentenancy.jooq.Tables.UNIT_ACCOUNT;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.opentenancy.templates.DocumentType;
import org.opentenancy.templates.GoldenText;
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
 * WEG annual statement and asset report (requirement 030) with the reference example of {@code phase-6.md}: budget
 * 12,000.00 (house money 295/250/250/205), actual costs 7,800.00 plus fee 1,200.00 and reserve 3,600.00, W4 paid
 * eleven months; roof repair 5,000.00 from the reserve.
 *
 * <pre>
 * Settlement W1 3,720.00 − 3,540.00 = 180.00, W2/W3 3,150.00 − 3,000.00 = 150.00, W4 2,580.00 − 2,460.00 = 120.00.
 * Reserve 20,000.00 + 3,600.00 − 5,000.00 = 18,600.00.
 * Bank 20,000.00 + receipts 11,795.00 (12 × 795.00 + 11 × 205.00) − payments 12,800.00 = 18,995.00.
 * </pre>
 */
@IntegrationTest
class CommunityStatementIntegrationTest {

    // Per test, not static: a run across midnight would compare with the date of yesterday.
    private final LocalDate today = LocalDate.now(ZoneId.of("Europe/Berlin"));
    /** A complete past year, so all twelve months of house money are charged. */
    private final int year = today.getYear() - 1;

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private long tenant;
    private String organization;
    private TestUser manager;
    private TestUser clerk;
    private TestUser accountant;
    private long propertyId;
    private long[] units;
    private long community;
    private long bankAccount;
    private long reserve;

    @BeforeEach
    void setUp() {
        organization = "WEG statement " + UUID.randomUUID();
        tenant = database.createOrganization(organization);
        manager = database.createUser(tenant, "MANAGER");
        clerk = database.createUser(tenant, "CLERK");
        accountant = database.createUser(tenant, "ACCOUNTANT");
        propertyId = id(post(manager, "/api/v1/properties", """
                {"name": "Ahornweg 5", "address": {"street": "Ahornweg", "houseNumber": "5",
                 "zipCode": "10115", "city": "Berlin"}}
                """));
        long building = ((Number) JsonPath.read(body(get(manager, "/api/v1/properties/" + propertyId)),
                "$.buildings[0].id")).longValue();
        int[] shares = {300, 250, 250, 200};
        units = new long[4];
        for (int i = 0; i < 4; i++) {
            units[i] = id(post(manager, "/api/v1/properties/" + propertyId + "/units", """
                    {"type": "APARTMENT", "name": "W%d", "buildingId": %d, "areaSqm": 70}
                    """.formatted(i + 1, building)));
            id(post(manager, "/api/v1/properties/" + propertyId + "/allocation-values",
                    "{\"unitId\": %d, \"value\": %d}".formatted(units[i], shares[i])));
            long contact = id(post(manager, "/api/v1/contacts", """
                    {"kind": "PERSON", "firstName": "Owner", "lastName": "W%c"}
                    """.formatted((char) ('A' + i))));
            id(post(manager, "/api/v1/properties/" + propertyId + "/ownerships", """
                    {"ownerContactId": %d, "unitId": %d, "shareNumerator": 1, "shareDenominator": 1}
                    """.formatted(contact, units[i])));
        }
        community = id(post(clerk, "/api/v1/properties/" + propertyId + "/community", """
                {"name": "WEG Ahornweg 5", "totalShares": 1000, "votingPrinciple": "HEAD",
                 "managementStart": "%d-01-01"}
                """.formatted(year)));
        reserve = ((Number) JsonPath.read(body(post(clerk, "/api/v1/communities/" + community + "/reserves", """
                {"name": "Erhaltungsrücklage", "openingBalance": 20000.00, "openingDate": "%d-01-01"}
                """.formatted(year))), "$.id")).longValue();
        long budget = id(post(clerk, "/api/v1/communities/" + community + "/budgets", "{\"year\": " + year + "}"));
        assertThat(put(clerk, "/api/v1/budgets/" + budget + "/lines", """
                {"version": 0, "lines": [
                  {"kind": "COST", "costTypeId": %1$d, "amount": 2400.00, "allocationKey": "CO_OWNERSHIP_SHARE"},
                  {"kind": "COST", "costTypeId": %2$d, "amount": 3600.00, "allocationKey": "CO_OWNERSHIP_SHARE"},
                  {"kind": "COST", "costTypeId": %3$d, "amount": 1200.00, "allocationKey": "CO_OWNERSHIP_SHARE"},
                  {"kind": "FEE", "description": "Verwaltervergütung", "amount": 1200.00, "allocationKey": "UNITS"},
                  {"kind": "RESERVE", "reserveId": %4$d, "amount": 3600.00, "allocationKey": "CO_OWNERSHIP_SHARE"}]}
                """.formatted(costType("BETRKV_13_INSURANCE"), costType("BETRKV_14_CARETAKER"),
                costType("BETRKV_11_LIGHTING"), reserve))).hasStatusOk();
        assertThat(post(accountant, "/api/v1/budgets/" + budget + "/activation", """
                {"activeFrom": "%d-01", "resolutionDate": "%d-12-01", "version": 1}
                """.formatted(year, year - 1))).hasStatusOk();

        bankAccount = id(post(accountant, "/api/v1/bank-accounts", """
                {"name": "Hausgeldkonto", "iban": "DE89 3704 0044 0532 0130 00"}
                """));
        assertThat(post(clerk, "/api/v1/communities/" + community + "/bank-accounts", """
                {"bankAccountId": %d, "openingBalance": 20000.00, "openingDate": "%d-01-01"}
                """.formatted(bankAccount, year))).hasStatusOk();

        DSLContext owner = database.asOwner();
        paidBill("BETRKV_13_INSURANCE", "2400.00", "2400.00", null, LocalDate.of(year, 2, 14), false);
        paidBill("BETRKV_14_CARETAKER", "4000.00", "4000.00", "4000.00", LocalDate.of(year, 3, 31), false);
        paidBill("BETRKV_11_LIGHTING", "1400.00", "1400.00", null, LocalDate.of(year, 4, 30), false);
        paidBill("BETRKV_17_OTHER", "5000.00", "0.00", null, LocalDate.of(year, 5, 20), true);
        // House money: W1–W3 paid all twelve months, W4 eleven (December's 205.00 stays open).
        owner.select(CHARGE.ID, CHARGE.AMOUNT, CHARGE.UNIT_ACCOUNT_ID, CHARGE.PERIOD_FROM, UNIT_ACCOUNT.UNIT_ID)
                .from(CHARGE).join(UNIT_ACCOUNT).on(UNIT_ACCOUNT.ID.eq(CHARGE.UNIT_ACCOUNT_ID))
                .where(CHARGE.TENANT_ID.eq(tenant), CHARGE.TYPE.eq("HOUSE_MONEY"))
                .forEach(c -> {
                    if (c.value5() == units[3] && c.value4().getMonthValue() == 12) {
                        return;
                    }
                    long payment = owner.insertInto(PAYMENT).set(PAYMENT.TENANT_ID, tenant)
                            .set(PAYMENT.BANK_ACCOUNT_ID, bankAccount).set(PAYMENT.BOOKING_DATE, c.value4())
                            .set(PAYMENT.AMOUNT, c.value2()).set(PAYMENT.DIRECTION, "IN")
                            .set(PAYMENT.SOURCE, "MANUAL").set(PAYMENT.STATUS, "ALLOCATED")
                            .set(PAYMENT.UNIT_ACCOUNT_ID, c.value3())
                            .returning(PAYMENT.ID).fetchSingle(PAYMENT.ID);
                    owner.insertInto(PAYMENT_ALLOCATION).set(PAYMENT_ALLOCATION.TENANT_ID, tenant)
                            .set(PAYMENT_ALLOCATION.PAYMENT_ID, payment).set(PAYMENT_ALLOCATION.CHARGE_ID, c.value1())
                            .set(PAYMENT_ALLOCATION.AMOUNT, c.value2()).execute();
                });
    }

    @Test
    void referenceExampleFromBillsAndPaymentsToSettlementCharges() throws IOException {
        TestUser reader = database.createUser(tenant, "READONLY");
        assertThat(post(reader, "/api/v1/communities/" + community + "/statements", "{\"year\": " + year + "}"))
                .hasStatus(HttpStatus.FORBIDDEN);
        MvcTestResult created = post(clerk, "/api/v1/communities/" + community + "/statements",
                "{\"year\": " + year + "}");
        assertThat(created).hasStatus(HttpStatus.CREATED);
        String json = body(created);
        long id = ((Number) JsonPath.read(json, "$.statement.id")).longValue();

        assertThat(JsonPath.<Double>read(json, "$.statement.allocatedTotal")).isEqualTo(12600.0);
        assertThat(JsonPath.<List<Double>>read(json, "$.units[*].allocatedTotal"))
                .containsExactly(3720.0, 3150.0, 3150.0, 2580.0);
        assertThat(JsonPath.<List<Double>>read(json, "$.units[*].advancesDue"))
                .containsExactly(3540.0, 3000.0, 3000.0, 2460.0);
        assertThat(JsonPath.<List<Double>>read(json, "$.units[*].settlement"))
                .containsExactly(180.0, 150.0, 150.0, 120.0);
        // W4's unpaid December is no part of the settlement but an open claim of the asset report.
        assertThat(JsonPath.<Double>read(json, "$.units[3].advancesPaid")).isEqualTo(2255.0);
        assertThat(JsonPath.<Double>read(json, "$.assets.claimsTotal")).isEqualTo(205.0);
        assertThat(JsonPath.<List<Double>>read(json, "$.assets.reserves[*].closing")).containsExactly(18600.0);
        assertThat(JsonPath.<List<Double>>read(json, "$.assets.reserves[*].withdrawals")).containsExactly(5000.0);
        assertThat(JsonPath.<List<Double>>read(json, "$.assets.bank[*].receipts")).containsExactly(11795.0);
        assertThat(JsonPath.<List<Double>>read(json, "$.assets.bank[*].payments")).containsExactly(12800.0);
        assertThat(JsonPath.<List<Double>>read(json, "$.assets.bank[*].closing")).containsExactly(18995.0);
        assertThat(JsonPath.<List<Double>>read(json, "$.withdrawals[*].amount")).containsExactly(5000.0);
        assertThat(JsonPath.<List<Boolean>>read(json, "$.checks[*].error")).doesNotContain(true);
        // Individual statement of W1: apportionable 7,800 × 30 % = 2,340.00, § 35a caretaker 4,000 × 30 %.
        assertThat(JsonPath.<Double>read(json, "$.units[0].apportionable")).isEqualTo(2340.0);
        assertThat(JsonPath.<Double>read(json, "$.units[0].laborCost")).isEqualTo(1200.0);

        // A payment of the community account without bill is a bank difference: an error that blocks finalizing.
        DSLContext owner = database.asOwner();
        long stray = owner.insertInto(PAYMENT).set(PAYMENT.TENANT_ID, tenant).set(PAYMENT.BANK_ACCOUNT_ID, bankAccount)
                .set(PAYMENT.BOOKING_DATE, LocalDate.of(year, 6, 1)).set(PAYMENT.AMOUNT, new BigDecimal("100.00"))
                .set(PAYMENT.DIRECTION, "OUT").set(PAYMENT.SOURCE, "MANUAL").set(PAYMENT.STATUS, "OPEN")
                .returning(PAYMENT.ID).fetchSingle(PAYMENT.ID);
        String recalculated = body(post(clerk, "/api/v1/community-statements/" + id + "/calculation",
                "{\"version\": 1}"));
        assertThat(JsonPath.<List<Double>>read(recalculated, "$.checks[?(@.code == 'BANK_DIFFERENCE')].amount"))
                .containsExactly(100.0);
        String finalization = """
                {"resolutionDate": "%s", "resolutionReference": "TOP 3", "version": 2}
                """.formatted(today);
        assertThat(post(clerk, "/api/v1/community-statements/" + id + "/finalization", finalization))
                .hasStatus(HttpStatus.FORBIDDEN);
        assertThat(post(accountant, "/api/v1/community-statements/" + id + "/finalization", finalization))
                .hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code")
                .isEqualTo("COMMUNITY_STATEMENT_HAS_ERRORS");
        owner.deleteFrom(PAYMENT).where(PAYMENT.ID.eq(stray)).execute();
        assertThat(post(clerk, "/api/v1/community-statements/" + id + "/calculation", "{\"version\": 2}"))
                .hasStatusOk();

        MvcTestResult communityPdf = get(manager, "/api/v1/community-statements/" + id + "/pdf");
        assertThat(communityPdf).hasStatusOk().hasContentType(MediaType.APPLICATION_PDF);
        // Requirement 217, L38: the texts of the statements stay as they are.
        GoldenText.assertMatches(DocumentType.COMMUNITY_STATEMENT, "de",
                communityPdf.getResponse().getContentAsByteArray(), golden());

        // Finalizing charges the settlements to the unit accounts, due 30 days after the resolution.
        String finalJson = body(post(accountant, "/api/v1/community-statements/" + id + "/finalization", """
                {"resolutionDate": "%s", "resolutionReference": "TOP 3", "version": 3}
                """.formatted(today)));
        assertThat(JsonPath.<String>read(finalJson, "$.statement.status")).isEqualTo("FINAL");
        assertThat(JsonPath.<String>read(finalJson, "$.settlementDueDate")).isEqualTo(today.plusDays(30).toString());
        assertThat(JsonPath.<List<Object>>read(finalJson, "$.units[*].documentId")).doesNotContainNull();
        assertThat(JsonPath.<Object>read(finalJson, "$.documentId")).isNotNull();
        Map<Long, BigDecimal> settlements = owner.select(UNIT_ACCOUNT.UNIT_ID, CHARGE.AMOUNT).from(CHARGE)
                .join(UNIT_ACCOUNT).on(UNIT_ACCOUNT.ID.eq(CHARGE.UNIT_ACCOUNT_ID))
                .where(CHARGE.TENANT_ID.eq(tenant), CHARGE.TYPE.eq("SETTLEMENT"))
                .fetchMap(UNIT_ACCOUNT.UNIT_ID, CHARGE.AMOUNT);
        assertThat(settlements).containsOnlyKeys(units[0], units[1], units[2], units[3]);
        assertThat(settlements.get(units[0])).isEqualByComparingTo("180.00");
        assertThat(settlements.get(units[3])).isEqualByComparingTo("120.00");
        long unitStatement = ((Number) JsonPath.read(finalJson, "$.units[0].id")).longValue();
        assertThat(get(reader, "/api/v1/unit-statements/" + unitStatement + "/pdf")).hasStatusOk()
                .hasContentType(MediaType.APPLICATION_PDF);

        // Requirement 215 (L51): a co-owner of W1 marked as recipient of letters is the only name in the address
        // of W1's individual statement; the statement stays the one of the unit account.
        long recipient = id(post(manager, "/api/v1/contacts", """
                {"kind": "PERSON", "firstName": "Carla", "lastName": "Co"}
                """));
        id(post(manager, "/api/v1/properties/" + propertyId + "/ownerships", """
                {"ownerContactId": %d, "unitId": %d, "shareNumerator": 1, "shareDenominator": 2,
                 "letterRecipient": true}
                """.formatted(recipient, units[0])));
        long w1Statement = JsonPath.<List<Number>>read(finalJson, "$.units[?(@.unitId == " + units[0] + ")].id")
                .getFirst().longValue();
        MvcTestResult w1Pdf = get(reader, "/api/v1/unit-statements/" + w1Statement + "/pdf");
        assertThat(pdfText(w1Pdf)).contains("Co, Carla").doesNotContain("WA, Owner");
        GoldenText.assertMatches(DocumentType.UNIT_STATEMENT, "de", w1Pdf.getResponse().getContentAsByteArray(),
                golden());

        // Final statements are locked; a new statement of the year is a correction.
        assertThat(post(clerk, "/api/v1/community-statements/" + id + "/calculation", "{\"version\": 4}"))
                .hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code")
                .isEqualTo("COMMUNITY_STATEMENT_NOT_DRAFT");
        String correction = body(post(clerk, "/api/v1/communities/" + community + "/statements",
                "{\"year\": " + year + "}"));
        assertThat(JsonPath.<Boolean>read(correction, "$.statement.correction")).isTrue();
        assertThat(post(clerk, "/api/v1/communities/" + community + "/statements", "{\"year\": " + year + "}"))
                .hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code")
                .isEqualTo("COMMUNITY_STATEMENT_EXISTS");

        TestUser stranger = database.createUser(database.createOrganization("Other " + UUID.randomUUID()), "ADMIN");
        assertThat(get(stranger, "/api/v1/community-statements/" + id)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(get(stranger, "/api/v1/communities/" + community + "/bank-accounts"))
                .hasStatus(HttpStatus.NOT_FOUND);
    }

    /**
     * Owner change (requirement 213, L39; decision 110): W2 is sold on 01.07. of the year. The old owner's account
     * owed 6 × 250.00 = 1,500.00 and paid them; the new owner's account owed 1,500.00 and paid 1,250.00 (December
     * open). The unit's advances count together (due 3,000.00, paid 2,750.00), so the settlement stays 3,150.00 −
     * 3,000.00 = 150.00; finalizing charges it to the account at the resolution, the new owner's. The former owner is
     * listed with 1,500.00 / 1,500.00, and the open 250.00 is a claim of the new account in the asset report.
     */
    @Test
    void ownerChangeChargesTheOwnerAtTheResolution() {
        DSLContext owner = database.asOwner();
        LocalDate transfer = LocalDate.of(year, 7, 1);
        long oldAccount = owner.select(UNIT_ACCOUNT.ID).from(UNIT_ACCOUNT).where(UNIT_ACCOUNT.UNIT_ID.eq(units[1]))
                .fetchSingle(UNIT_ACCOUNT.ID);
        owner.update(UNIT_ACCOUNT).set(UNIT_ACCOUNT.VALID_TO, transfer.minusDays(1))
                .where(UNIT_ACCOUNT.ID.eq(oldAccount)).execute();
        long newAccount = owner.insertInto(UNIT_ACCOUNT).set(UNIT_ACCOUNT.TENANT_ID, tenant)
                .set(UNIT_ACCOUNT.COMMUNITY_ID, community).set(UNIT_ACCOUNT.UNIT_ID, units[1])
                .set(UNIT_ACCOUNT.REFERENCE, "W-%06d".formatted(900000 + Math.abs(UUID.randomUUID().hashCode() % 99999)))
                .set(UNIT_ACCOUNT.VALID_FROM, transfer).returning(UNIT_ACCOUNT.ID).fetchSingle(UNIT_ACCOUNT.ID);
        owner.update(OWNERSHIP).set(OWNERSHIP.VALID_TO, transfer.minusDays(1))
                .where(OWNERSHIP.TENANT_ID.eq(tenant), OWNERSHIP.UNIT_ID.eq(units[1])).execute();
        long buyer = id(post(manager, "/api/v1/contacts", """
                {"kind": "PERSON", "firstName": "Bruno", "lastName": "Buyer"}
                """));
        id(post(manager, "/api/v1/properties/" + propertyId + "/ownerships", """
                {"ownerContactId": %d, "unitId": %d, "shareNumerator": 1, "shareDenominator": 1, "validFrom": "%s"}
                """.formatted(buyer, units[1], transfer)));
        // The house money from July is the new owner's; December stays unpaid.
        List<Long> laterCharges = owner.select(CHARGE.ID).from(CHARGE)
                .where(CHARGE.UNIT_ACCOUNT_ID.eq(oldAccount), CHARGE.TYPE.eq("HOUSE_MONEY"),
                        CHARGE.PERIOD_FROM.ge(transfer))
                .fetch(CHARGE.ID);
        assertThat(laterCharges).hasSize(6);
        owner.update(CHARGE).set(CHARGE.UNIT_ACCOUNT_ID, newAccount).where(CHARGE.ID.in(laterCharges)).execute();
        List<Long> laterPayments = owner.select(PAYMENT_ALLOCATION.PAYMENT_ID).from(PAYMENT_ALLOCATION)
                .where(PAYMENT_ALLOCATION.CHARGE_ID.in(laterCharges)).fetch(PAYMENT_ALLOCATION.PAYMENT_ID);
        owner.update(PAYMENT).set(PAYMENT.UNIT_ACCOUNT_ID, newAccount).where(PAYMENT.ID.in(laterPayments)).execute();
        long december = owner.select(PAYMENT.ID).from(PAYMENT).where(PAYMENT.ID.in(laterPayments))
                .orderBy(PAYMENT.BOOKING_DATE.desc()).limit(1).fetchSingle(PAYMENT.ID);
        owner.deleteFrom(PAYMENT_ALLOCATION).where(PAYMENT_ALLOCATION.PAYMENT_ID.eq(december)).execute();
        owner.deleteFrom(PAYMENT).where(PAYMENT.ID.eq(december)).execute();

        String json = body(post(clerk, "/api/v1/communities/" + community + "/statements", "{\"year\": " + year + "}"));
        long id = ((Number) JsonPath.read(json, "$.statement.id")).longValue();

        assertThat(JsonPath.<Double>read(json, "$.units[1].allocatedTotal")).isEqualTo(3150.0);
        assertThat(JsonPath.<Double>read(json, "$.units[1].advancesDue")).isEqualTo(3000.0);
        assertThat(JsonPath.<Double>read(json, "$.units[1].advancesPaid")).isEqualTo(2750.0);
        assertThat(JsonPath.<Double>read(json, "$.units[1].settlement")).isEqualTo(150.0);
        assertThat(JsonPath.<List<Double>>read(json, "$.units[1].formerOwners[*].advancesDue"))
                .containsExactly(1500.0);
        assertThat(JsonPath.<List<Double>>read(json, "$.units[1].formerOwners[*].advancesPaid"))
                .containsExactly(1500.0);
        assertThat(JsonPath.<List<Double>>read(json,
                "$.assets.claims[?(@.unitAccountId == " + newAccount + ")].total")).containsExactly(250.0);
        assertThat(JsonPath.<List<Double>>read(json,
                "$.assets.claims[?(@.unitAccountId == " + oldAccount + ")].total")).isEmpty();

        assertThat(post(accountant, "/api/v1/community-statements/" + id + "/finalization", """
                {"resolutionDate": "%s", "resolutionReference": "TOP 3", "version": 1}
                """.formatted(today))).hasStatusOk();
        Map<Long, BigDecimal> settlements = owner.select(CHARGE.UNIT_ACCOUNT_ID, CHARGE.AMOUNT).from(CHARGE)
                .where(CHARGE.TENANT_ID.eq(tenant), CHARGE.TYPE.eq("SETTLEMENT"),
                        CHARGE.UNIT_ACCOUNT_ID.in(oldAccount, newAccount))
                .fetchMap(CHARGE.UNIT_ACCOUNT_ID, CHARGE.AMOUNT);
        assertThat(settlements).containsOnlyKeys(newAccount);
        assertThat(settlements.get(newAccount)).isEqualByComparingTo("150.00");
    }

    @Test
    void billsFromOtherAccountsAndUnpaidBillsAreReported() {
        long other = id(post(accountant, "/api/v1/bank-accounts", """
                {"name": "Mietkonto", "iban": "DE02 1203 0000 0000 2020 51"}
                """));
        DSLContext owner = database.asOwner();
        long payment = owner.insertInto(PAYMENT).set(PAYMENT.TENANT_ID, tenant).set(PAYMENT.BANK_ACCOUNT_ID, other)
                .set(PAYMENT.BOOKING_DATE, LocalDate.of(year, 7, 1)).set(PAYMENT.AMOUNT, new BigDecimal("300.00"))
                .set(PAYMENT.DIRECTION, "OUT").set(PAYMENT.SOURCE, "MANUAL").set(PAYMENT.STATUS, "ALLOCATED")
                .returning(PAYMENT.ID).fetchSingle(PAYMENT.ID);
        insertBill("BETRKV_10_GARDEN", "300.00", "300.00", null, LocalDate.of(year, 6, 20), payment,
                LocalDate.of(year, 7, 1), null);
        insertBill("BETRKV_09_BUILDING_CLEANING", "450.00", "450.00", "450.00", LocalDate.of(year, 12, 15), null,
                null, null);

        String json = body(post(clerk, "/api/v1/communities/" + community + "/statements", "{\"year\": " + year + "}"));

        assertThat(JsonPath.<List<String>>read(json, "$.checks[*].code"))
                .contains("BILL_OTHER_ACCOUNT", "UNPAID_BILLS");
        assertThat(JsonPath.<Double>read(json, "$.statement.allocatedTotal")).isEqualTo(12600.0);
        assertThat(JsonPath.<Double>read(json, "$.assets.liabilitiesTotal")).isEqualTo(450.0);
    }

    /**
     * Heating per HeizkostenV for the whole year, one owner per unit: gas 1,000.00 with 70 % by allocator units
     * (300/250/250/200 of 1,000) and 30 % by heated area (70 m² each of 280 m²):
     * W1 700 × 0.30 + 300 × 0.25 = 285.00, W2/W3 175.00 + 75.00 = 250.00, W4 140.00 + 75.00 = 215.00.
     */
    @Test
    void heatingIsAllocatedPerHeizkostenV() {
        int[] consumption = {300, 250, 250, 200};
        for (int i = 0; i < 4; i++) {
            long meter = id(post(manager, "/api/v1/properties/" + propertyId + "/meters", """
                    {"unitId": %d, "officialId": "HKV-%s", "type": "HEAT_COST_ALLOCATOR", "measurementUnit": "UNITS"}
                    """.formatted(units[i], UUID.randomUUID())));
            reading(meter, LocalDate.of(year, 1, 1), 0);
            reading(meter, LocalDate.of(year, 12, 31), consumption[i]);
        }
        assertThat(post(accountant, "/api/v1/properties/" + propertyId + "/heating-setups", """
                {"validFrom": "%d-01-01", "system": "HEATING", "fuel": "GAS",
                 "heatingMeterType": "HEAT_COST_ALLOCATOR", "heatingPercent": 70}
                """.formatted(year))).hasStatus(HttpStatus.CREATED);
        assertThat(post(manager, "/api/v1/properties/" + propertyId + "/allocation-rules", """
                {"costTypeId": %d, "allocationKey": "HEATING_COSTS", "unitScope": "ALL", "validFrom": "%d-01-01"}
                """.formatted(costType("BETRKV_04_HEATING"), year))).hasStatus(HttpStatus.CREATED);
        paidBill("BETRKV_04_HEATING", "1000.00", "1000.00", null, LocalDate.of(year, 9, 30), false);

        String json = body(post(clerk, "/api/v1/communities/" + community + "/statements", "{\"year\": " + year + "}"));

        assertThat(JsonPath.<List<Double>>read(json, "$.lines[?(@.id == 'heating')].amount")).containsExactly(1000.0);
        assertThat(JsonPath.<List<Double>>read(json, "$.units[*].lines[?(@.lineId == 'heating')].amount"))
                .containsExactly(285.0, 250.0, 250.0, 215.0);
        assertThat(JsonPath.<List<Double>>read(json, "$.units[*].settlement"))
                .containsExactly(465.0, 400.0, 400.0, 335.0);
        assertThat(JsonPath.<List<String>>read(json, "$.checks[*].code")).doesNotContain("BANK_DIFFERENCE",
                "HEATING_ACCRUAL");
    }

    /** The values of the golden statements that change from run to run: organization, today and the year. */
    private Map<String, String> golden() {
        return GoldenText.values(Map.of("organization", organization),
                GoldenText.dates("today", LocalDate.now(ZoneId.of("Europe/Berlin"))),
                GoldenText.dates("resolved", LocalDate.now(ZoneId.of("Europe/Berlin")).plusDays(30)),
                Map.of("year", String.valueOf(year), "nextYear", String.valueOf(year + 1)));
    }

    private static String pdfText(MvcTestResult pdf) throws IOException {
        assertThat(pdf).hasStatusOk();
        try (PDDocument document = Loader.loadPDF(pdf.getResponse().getContentAsByteArray())) {
            return new PDFTextStripper().getText(document);
        }
    }

    private void reading(long meter, LocalDate date, int value) {
        assertThat(post(accountant, "/api/v1/meters/" + meter + "/readings", """
                {"readingDate": "%s", "value": %d, "reason": "REGULAR"}
                """.formatted(date, value))).hasStatus(HttpStatus.CREATED);
    }

    private void paidBill(String costType, String gross, String apportionable, String labor, LocalDate paid,
            boolean fromReserve) {
        long payment = database.asOwner().insertInto(PAYMENT).set(PAYMENT.TENANT_ID, tenant)
                .set(PAYMENT.BANK_ACCOUNT_ID, bankAccount).set(PAYMENT.BOOKING_DATE, paid)
                .set(PAYMENT.AMOUNT, new BigDecimal(gross)).set(PAYMENT.DIRECTION, "OUT")
                .set(PAYMENT.SOURCE, "MANUAL").set(PAYMENT.STATUS, "ALLOCATED")
                .returning(PAYMENT.ID).fetchSingle(PAYMENT.ID);
        insertBill(costType, gross, apportionable, labor, paid.minusDays(10), payment, paid,
                fromReserve ? reserve : null);
    }

    private void insertBill(String costType, String gross, String apportionable, String labor, LocalDate invoiced,
            Long payment, LocalDate paid, Long reserveId) {
        DSLContext owner = database.asOwner();
        long type = owner.select(COST_TYPE.ID).from(COST_TYPE)
                .where(COST_TYPE.TENANT_ID.eq(tenant), COST_TYPE.CODE.eq(costType)).fetchSingle(COST_TYPE.ID);
        owner.insertInto(BILL).set(BILL.TENANT_ID, tenant).set(BILL.PROPERTY_ID, propertyId)
                .set(BILL.COST_TYPE_ID, type).set(BILL.INVOICE_DATE, invoiced)
                .set(BILL.GROSS_AMOUNT, new BigDecimal(gross)).set(BILL.APPORTIONABLE_AMOUNT, new BigDecimal(apportionable))
                .set(BILL.LABOR_COST, labor == null ? null : new BigDecimal(labor))
                .set(BILL.PAYMENT_ID, payment).set(BILL.PAID_DATE, paid).set(BILL.RESERVE_ID, reserveId)
                .execute();
    }

    private long costType(String code) {
        return JsonPath.<List<Number>>read(body(get(manager, "/api/v1/cost-types")),
                "$[?(@.code == '" + code + "')].id").getFirst().longValue();
    }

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
