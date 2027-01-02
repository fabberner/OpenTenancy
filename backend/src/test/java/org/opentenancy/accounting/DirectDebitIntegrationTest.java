package org.opentenancy.accounting;

import static org.opentenancy.jooq.Tables.CHARGE;
import static org.opentenancy.jooq.Tables.PAYMENT_ALLOCATION;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.UnsupportedEncodingException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** SEPA direct debit via the REST API (requirement 181, decisions 509–515). */
@IntegrationTest
class DirectDebitIntegrationTest {

    // Per test, not static: a run across midnight would compare with the date of yesterday.
    private final LocalDate today = LocalDate.now(ZoneId.of("Europe/Berlin"));
    private final YearMonth month = YearMonth.from(today);
    private static final String ACCOUNT_IBAN = "DE02120300000000202051";
    private static final String TENANT_IBAN = "DE89370400440532013000";

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private TestUser admin;
    private TestUser accountant;
    private TestUser reader;
    private long leaseId;
    private String reference;
    private long accountId;

    @BeforeEach
    void createLeaseAndAccount() {
        long tenant = database.createOrganization("Direct debit " + UUID.randomUUID());
        admin = database.createUser(tenant, "ADMIN");
        accountant = database.createUser(tenant, "ACCOUNTANT");
        reader = database.createUser(tenant, "READONLY");
        long propertyId = id(post(admin, "/api/v1/properties", """
                {"name": "Lindenhof", "address": {"street": "Lindenstraße", "houseNumber": "12",
                 "zipCode": "10969", "city": "Berlin"}}
                """));
        long building = ((Number) JsonPath.read(body(get(admin, "/api/v1/properties/" + propertyId)),
                "$.buildings[0].id")).longValue();
        long unit = id(post(admin, "/api/v1/properties/" + propertyId + "/units", """
                {"type": "APARTMENT", "name": "WE 01", "buildingId": %d, "areaSqm": 70}
                """.formatted(building)));
        long contact = id(post(admin, "/api/v1/contacts",
                "{\"kind\": \"PERSON\", \"firstName\": \"Jonas\", \"lastName\": \"Schulz\"}"));
        // Hand-calculated: 820.00 base rent + 180.00 operating costs + 95.00 heating = 1,095.00 per month.
        MvcTestResult lease = post(admin, "/api/v1/leases", """
                {"propertyId": %d, "unitIds": [%d], "usage": "RESIDENTIAL", "startDate": "%s",
                 "rentType": "STANDARD", "parties": [{"contactId": %d, "role": "TENANT"}],
                 "rentComponents": [{"type": "BASE_RENT", "amount": 820.00},
                                    {"type": "UTILITY_PREPAYMENT", "amount": 180.00},
                                    {"type": "HEATING_PREPAYMENT", "amount": 95.00}], "activate": true}
                """.formatted(propertyId, unit, month.minusMonths(2).atDay(1), contact));
        leaseId = id(lease);
        reference = JsonPath.read(body(lease), "$.reference");
        accountId = id(post(accountant, "/api/v1/bank-accounts", """
                {"name": "Mietkonto", "iban": "%s", "propertyIds": [%d]}
                """.formatted(ACCOUNT_IBAN, propertyId)));
    }

    @Test
    void aRunCollectsTheChargesOfTheMonthAndAReturnedDebitReopensThemWithTheFee() {
        // Without creditor identifier no run.
        assertThat(post(accountant, "/api/v1/direct-debit-runs", run())).hasStatus(HttpStatus.CONFLICT).bodyJson()
                .extractingPath("$.code").isEqualTo("CREDITOR_ID_MISSING");
        assertThat(put(accountant, "/api/v1/direct-debit/creditor-id", "{\"creditorId\": \"DE97ZZZ09999999999\"}"))
                .hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(put(accountant, "/api/v1/direct-debit/creditor-id", "{\"creditorId\": \"de98 zzz 09999999999\"}"))
                .hasStatusOk().bodyJson().extractingPath("$.creditorId").isEqualTo("DE98ZZZ09999999999");

        long mandate = id(post(accountant, "/api/v1/sepa-mandates", """
                {"leaseId": %d, "debtorName": "Jonas Schulz", "iban": "DE89 3704 0044 0532 0130 00",
                 "signedOn": "%s"}
                """.formatted(leaseId, today.minusDays(10))));
        assertThat(get(accountant, "/api/v1/leases/" + leaseId + "/sepa-mandates")).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$[0].reference").isEqualTo(reference + "-01");
            json.assertThat().extractingPath("$[0].status").isEqualTo("ACTIVE");
            json.assertThat().extractingPath("$[0].iban").isEqualTo(TENANT_IBAN);
        });
        assertThat(get(reader, "/api/v1/leases/" + leaseId + "/sepa-mandates")).bodyJson()
                .extractingPath("$[0].iban").isEqualTo("…3000");
        assertThat(get(accountant, "/api/v1/sepa-mandates/" + mandate + "/form.pdf")).hasStatusOk()
                .hasContentType(MediaType.APPLICATION_PDF);
        assertThat(post(accountant, "/api/v1/sepa-mandates", """
                {"leaseId": %d, "debtorName": "Jonas Schulz", "iban": "%s"}
                """.formatted(leaseId, TENANT_IBAN))).hasStatus(HttpStatus.CONFLICT);

        // The run: the open charges of the month only (no arrears of earlier months), first collection.
        String created = body(post(accountant, "/api/v1/direct-debit-runs", run()));
        long runId = ((Number) JsonPath.read(created, "$.id")).longValue();
        assertThat((Integer) JsonPath.read(created, "$.lineCount")).isEqualTo(1);
        assertThat((Double) JsonPath.read(created, "$.total")).isEqualTo(1095.0);
        assertThat((String) JsonPath.read(created, "$.lines[0].sequenceType")).isEqualTo("FRST");
        assertThat((Boolean) JsonPath.read(created, "$.lines[0].notifyNeeded")).isTrue();
        long lineId = ((Number) JsonPath.read(created, "$.lines[0].id")).longValue();

        // Pre-notification: the tenant has no email address, so it is recorded as made by letter.
        assertThat(post(accountant, "/api/v1/direct-debit-runs/" + runId + "/pre-notifications", "{}")).bodyJson()
                .extractingPath("$.withoutEmail").asArray().containsExactly((int) lineId);
        assertThat(post(accountant, "/api/v1/direct-debit-runs/" + runId + "/lines/" + lineId + "/notified", "{}"))
                .bodyJson().extractingPath("$.lines[0].notifyNeeded").isEqualTo(false);

        MvcTestResult file = post(accountant, "/api/v1/direct-debit-runs/" + runId + "/file", "{}");
        assertThat(file).hasStatusOk();
        String xml = body(file);
        String endToEnd = "OT" + runId + "M" + mandate;
        assertThat(xml).contains("<EndToEndId>" + endToEnd + "</EndToEndId>")
                .contains("<InstdAmt Ccy=\"EUR\">1095.00</InstdAmt>").contains("<MndtId>" + reference + "-01</MndtId>")
                .contains("<Id>DE98ZZZ09999999999</Id>");
        assertThat(put(accountant, "/api/v1/direct-debit-runs/" + runId + "/lines/" + lineId,
                "{\"included\": false, \"version\": 0}")).hasStatus(HttpStatus.CONFLICT);
        assertThat(get(accountant, "/api/v1/direct-debit-runs/" + runId + "/file")).hasStatusOk();
        // The file has the full IBANs, readers do not get it.
        assertThat(get(reader, "/api/v1/direct-debit-runs/" + runId + "/file")).hasStatus(HttpStatus.FORBIDDEN);

        // The collection in the statement pays the month.
        assertThat(importFile(statement("""
                <Ntry><Amt Ccy="EUR">1095.00</Amt><CdtDbtInd>CRDT</CdtDbtInd><Sts>BOOK</Sts>
                  <BookgDt><Dt>%s</Dt></BookgDt><AcctSvcrRef>C-%s</AcctSvcrRef>
                  <NtryDtls><TxDtls><Refs><EndToEndId>%s</EndToEndId></Refs>
                    <RltdPties><Dbtr><Nm>Jonas Schulz</Nm></Dbtr></RltdPties></TxDtls></NtryDtls></Ntry>
                """.formatted(today, runId, endToEnd)))).hasStatusOk().bodyJson().extractingPath("$.allocated")
                .isEqualTo(1);
        assertThat(paidThisMonth()).isEqualByComparingTo("1095.00");

        // Returned (MD06, disputed) with 3.00 bank fee: the month is open again, the fee is a charge, mandate stops.
        importFile(statement("""
                <Ntry><Amt Ccy="EUR">1098.00</Amt><CdtDbtInd>DBIT</CdtDbtInd><Sts>BOOK</Sts>
                  <BookgDt><Dt>%s</Dt></BookgDt><AcctSvcrRef>R-%s</AcctSvcrRef>
                  <NtryDtls><TxDtls><Refs><EndToEndId>%s</EndToEndId></Refs>
                    <RtrInf><Rsn><Cd>MD06</Cd></Rsn></RtrInf></TxDtls></NtryDtls></Ntry>
                """.formatted(today, runId, endToEnd)));
        assertThat(paidThisMonth()).isEqualByComparingTo("0.00");
        assertThat(database.asOwner().select(CHARGE.AMOUNT).from(CHARGE)
                .where(CHARGE.LEASE_ID.eq(leaseId), CHARGE.TYPE.eq("RETURN_FEE")).fetch(CHARGE.AMOUNT))
                .singleElement().satisfies(a -> assertThat(a).isEqualByComparingTo("3.00"));
        assertThat(get(accountant, "/api/v1/direct-debit-runs/" + runId)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.lines[0].status").isEqualTo("RETURNED");
            json.assertThat().extractingPath("$.lines[0].returnReason").isEqualTo("MD06");
            json.assertThat().extractingPath("$.returned").isEqualTo(1);
        });
        assertThat(get(accountant, "/api/v1/leases/" + leaseId + "/sepa-mandates")).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$[0].status").isEqualTo("SUSPENDED");
            json.assertThat().extractingPath("$[0].lastReturnReason").isEqualTo("MD06");
        });
        assertThat(get(accountant, "/api/v1/payments?status=RETURNED")).bodyJson()
                .extractingPath("$.totalItems").isEqualTo(2);
    }

    @Test
    void aBatchBookingIsSplitIntoTheCollectionsAndTheNextRunIsRecurrent() {
        // The account's own creditor identifier (e.g. of a WEG) suffices.
        assertThat(put(accountant, "/api/v1/bank-accounts/" + accountId + "/creditor-id",
                "{\"creditorId\": \"DE98ZZZ09999999999\"}")).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(get(reader, "/api/v1/direct-debit/creditor-id")).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.creditorId").isNull();
            json.assertThat().extractingPath("$.accounts[0].creditorId").isEqualTo("DE98ZZZ09999999999");
        });
        id(post(accountant, "/api/v1/sepa-mandates", """
                {"leaseId": %d, "debtorName": "Jonas Schulz", "iban": "%s", "signedOn": "%s"}
                """.formatted(leaseId, TENANT_IBAN, today.minusDays(30))));
        long runId = id(post(accountant, "/api/v1/direct-debit-runs", run()));
        String xml = body(post(accountant, "/api/v1/direct-debit-runs/" + runId + "/file", "{}"));
        Matcher block = Pattern.compile("<PmtInfId>([^<]+)</PmtInfId>").matcher(xml);
        assertThat(block.find()).isTrue();

        // The bank books the block as one credit without details.
        assertThat(importFile(statement("""
                <Ntry><Amt Ccy="EUR">1095.00</Amt><CdtDbtInd>CRDT</CdtDbtInd><Sts>BOOK</Sts>
                  <BookgDt><Dt>%s</Dt></BookgDt><AcctSvcrRef>B-%s</AcctSvcrRef>
                  <NtryDtls><Btch><PmtInfId>%s</PmtInfId><NbOfTxs>1</NbOfTxs></Btch></NtryDtls></Ntry>
                """.formatted(today, runId, block.group(1))))).hasStatusOk().bodyJson()
                .extractingPath("$.allocated").isEqualTo(1);
        assertThat(paidThisMonth()).isEqualByComparingTo("1095.00");
        assertThat(get(accountant, "/api/v1/direct-debit-runs/" + runId)).bodyJson()
                .extractingPath("$.lines[0].status").isEqualTo("COLLECTED");
        assertThat(post(accountant, "/api/v1/direct-debit-runs/" + runId + "/submission", "{\"version\": 1}"))
                .hasStatusOk().bodyJson().extractingPath("$.status").isEqualTo("SUBMITTED");

        // Next month, not charged yet: planned from the rent components (820 + 180 + 95 = 1,095.00), recurrent.
        String next = body(post(accountant, "/api/v1/direct-debit-runs", """
                {"bankAccountId": %d, "month": "%s", "collectionDate": "%s"}
                """.formatted(accountId, month.plusMonths(1), TargetCalendar.addWorkingDays(today, 30))));
        assertThat((Integer) JsonPath.read(next, "$.lineCount")).isEqualTo(1);
        assertThat((Double) JsonPath.read(next, "$.total")).isEqualTo(1095.0);
        assertThat((String) JsonPath.read(next, "$.lines[0].sequenceType")).isEqualTo("RCUR");
    }

    private String run() {
        return """
                {"bankAccountId": %d, "month": "%s", "collectionDate": "%s"}
                """.formatted(accountId, month, TargetCalendar.addWorkingDays(today, 15));
    }

    private BigDecimal paidThisMonth() {
        return database.asOwner().select(DSL.coalesce(DSL.sum(PAYMENT_ALLOCATION.AMOUNT), BigDecimal.ZERO))
                .from(PAYMENT_ALLOCATION).join(CHARGE).on(CHARGE.ID.eq(PAYMENT_ALLOCATION.CHARGE_ID))
                .where(CHARGE.LEASE_ID.eq(leaseId), CHARGE.TYPE.eq("RENT"), CHARGE.PERIOD_FROM.eq(month.atDay(1)))
                .fetchSingle().value1();
    }

    private String statement(String entries) {
        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <Document xmlns="urn:iso:std:iso:20022:tech:xsd:camt.053.001.02">
                  <BkToCstmrStmt><Stmt><Acct><Id><IBAN>%s</IBAN></Id></Acct>
                    %s
                  </Stmt></BkToCstmrStmt>
                </Document>
                """.formatted(ACCOUNT_IBAN, entries);
    }

    private MvcTestResult importFile(String xml) {
        return mvc.post().uri("/api/v1/bank-accounts/" + accountId + "/imports")
                .header(HttpHeaders.AUTHORIZATION, bearer(accountant)).multipart()
                .file(new MockMultipartFile("file", "auszug-" + UUID.randomUUID() + ".xml", "text/xml",
                        xml.getBytes(StandardCharsets.UTF_8))).exchange();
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
