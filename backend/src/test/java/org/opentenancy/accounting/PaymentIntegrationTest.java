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

/** Bank accounts, statement import, matching and allocation via the REST API (requirement 008). */
@IntegrationTest
class PaymentIntegrationTest {

    // Per test, not static: a run across midnight would compare with the date of yesterday.
    private final LocalDate today = LocalDate.now(ZoneId.of("Europe/Berlin"));
    private final LocalDate start = YearMonth.from(today).minusMonths(3).atDay(1);
    private static final String ACCOUNT_IBAN = "DE02120300000000202051";
    private static final String TENANT_IBAN = "DE89370400440532013000";

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private long tenant;
    private TestUser accountant;
    private long leaseId;
    private String reference;
    private long accountId;
    private long propertyId;
    private TestUser manager;

    @BeforeEach
    void createLeaseWithChargesAndBankAccount() {
        tenant = database.createOrganization("Payments " + UUID.randomUUID());
        manager = database.createUser(tenant, "MANAGER");
        accountant = database.createUser(tenant, "ACCOUNTANT");
        propertyId = id(post(manager, "/api/v1/properties", """
                {"name": "Lindenhof", "address": {"street": "Lindenstraße", "houseNumber": "12",
                 "zipCode": "10969", "city": "Berlin"}}
                """));
        long building = ((Number) JsonPath.read(body(get(manager, "/api/v1/properties/" + propertyId)),
                "$.buildings[0].id")).longValue();
        long unit = id(post(manager, "/api/v1/properties/" + propertyId + "/units", """
                {"type": "APARTMENT", "name": "WE 01", "buildingId": %d, "areaSqm": 70}
                """.formatted(building)));
        long contact = id(post(manager, "/api/v1/contacts",
                "{\"kind\": \"PERSON\", \"firstName\": \"Jonas\", \"lastName\": \"Schulz\"}"));
        assertThat(post(manager, "/api/v1/contacts/" + contact + "/bank-accounts",
                "{\"iban\": \"" + TENANT_IBAN + "\"}")).hasStatus(HttpStatus.CREATED);
        // Four months of 750.00 base rent and 200.00 prepayment = 950.00 per month, no deposit.
        MvcTestResult lease = post(manager, "/api/v1/leases", """
                {"propertyId": %d, "unitIds": [%d], "usage": "RESIDENTIAL", "startDate": "%s",
                 "rentType": "STANDARD", "parties": [{"contactId": %d, "role": "TENANT"}],
                 "rentComponents": [{"type": "BASE_RENT", "amount": 750.00},
                                    {"type": "UTILITY_PREPAYMENT", "amount": 200.00}], "activate": true}
                """.formatted(propertyId, unit, start, contact));
        leaseId = id(lease);
        reference = JsonPath.read(body(lease), "$.reference");
        accountId = id(post(accountant, "/api/v1/bank-accounts", """
                {"name": "Mietkonto", "iban": "DE02 1203 0000 0000 2020 51"}
                """));
    }

    @Test
    void importsCamtStatementsAllocatesUnambiguousPaymentsAndSkipsDuplicates() {
        MvcTestResult imported = importFile(statement(""));
        assertThat(imported).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.read").isEqualTo(3);
            json.assertThat().extractingPath("$.allocated").isEqualTo(1);
            json.assertThat().extractingPath("$.open").isEqualTo(1);
            json.assertThat().extractingPath("$.skipped").isEqualTo(0);
        });
        // The rent payment with the reference pays the first month: base rent and prepayment.
        assertThat(paidOf("RENT", start)).isEqualByComparingTo("950.00");
        assertThat(get(accountant, "/api/v1/payments?status=OPEN&direction=IN")).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.totalItems").isEqualTo(1);
            json.assertThat().extractingPath("$.items[0].amount").isEqualTo(123.45);
        });
        assertThat(get(accountant, "/api/v1/payments?direction=OUT")).bodyJson()
                .extractingPath("$.items[0].counterpartyName").isEqualTo("Stadtwerke");
        // Booking period and sorting by counterparty (requirement 043).
        assertThat(get(accountant, "/api/v1/payments?from=2000-01-01&to=2099-12-31&sort=counterparty"))
                .hasStatusOk().bodyJson().extractingPath("$.totalItems").isEqualTo(3);
        assertThat(get(accountant, "/api/v1/payments?from=2099-01-01")).bodyJson()
                .extractingPath("$.totalItems").isEqualTo(0);
        assertThat(get(accountant, "/api/v1/payments?to=2000-01-01")).bodyJson()
                .extractingPath("$.totalItems").isEqualTo(0);
        assertThat(get(accountant, "/api/v1/leases/" + leaseId + "/payments")).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.items[0].status").isEqualTo("ALLOCATED");
            json.assertThat().extractingPath("$.items[0].leaseReference").isEqualTo(reference);
        });

        assertThat(importFile(statement(""))).hasStatus(HttpStatus.CONFLICT).bodyJson()
                .extractingPath("$.code").isEqualTo("STATEMENT_ALREADY_IMPORTED");
        assertThat(importFile(statement("<!-- second download -->"))).hasStatusOk().bodyJson()
                .extractingPath("$.skipped").isEqualTo(3);
        assertThat(mvc.post().uri("/api/v1/bank-accounts/" + accountId + "/imports")
                .header(HttpHeaders.AUTHORIZATION, bearer(accountant)).multipart()
                .file(new MockMultipartFile("file", "x.xml", "text/xml",
                        statement("").replace(ACCOUNT_IBAN, "DE75512108001245126199")
                                .getBytes(StandardCharsets.UTF_8)))).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void openPaymentsAreAllocatedByHandAndCanBeUndoneOrIgnored() {
        importFile(statement(""));
        MvcTestResult open = get(accountant, "/api/v1/payments?status=OPEN&direction=IN");
        long payment = ((Number) JsonPath.read(body(open), "$.items[0].id")).longValue();

        assertThat(get(accountant, "/api/v1/payments/" + payment + "/suggestions")).bodyJson()
                .extractingPath("$").asArray().isEmpty();
        assertThat(post(accountant, "/api/v1/payments/" + payment + "/allocation",
                "{\"leaseId\": %d, \"version\": 0}".formatted(leaseId))).hasStatusOk().bodyJson()
                .extractingPath("$.status").isEqualTo("ALLOCATED");
        // 123.45 goes to the base rent of the second month.
        assertThat(paidOf("RENT", start.plusMonths(1))).isEqualByComparingTo("123.45");

        assertThat(delete(accountant, "/api/v1/payments/" + payment + "/allocation?version=1")).hasStatusOk()
                .bodyJson().extractingPath("$.status").isEqualTo("OPEN");
        assertThat(paidOf("RENT", start.plusMonths(1))).isEqualByComparingTo("0.00");
        assertThat(post(accountant, "/api/v1/payments/" + payment + "/ignore", "{\"version\": 2}")).hasStatusOk()
                .bodyJson().extractingPath("$.status").isEqualTo("IGNORED");
        assertThat(post(accountant, "/api/v1/payments/" + payment + "/allocation",
                "{\"leaseId\": %d, \"version\": 3}".formatted(leaseId))).hasStatus(HttpStatus.CONFLICT);
        assertThat(delete(accountant, "/api/v1/payments/" + payment + "/ignore?version=3")).hasStatusOk();
    }

    @Test
    void manualPaymentsPayTheOldestChargesAndOverpaymentsBecomeCreditForLaterCharges() {
        // 2,000.00 pays months 1 and 2 (950.00 each) and 100.00 of the base rent of month 3.
        MvcTestResult cash = post(accountant, "/api/v1/leases/" + leaseId + "/payments",
                "{\"bookingDate\": \"%s\", \"amount\": 2000.00, \"purpose\": \"Bar\"}".formatted(today));
        assertThat(cash).hasStatus(HttpStatus.CREATED).bodyJson().extractingPath("$.status").isEqualTo("ALLOCATED");
        assertThat(paidOf("RENT", start.plusMonths(2))).isEqualByComparingTo("100.00");

        // 2,000.00 more: still open are 650.00 + 200.00 of month 3 and 950.00 of month 4 = 1,800.00;
        // the remaining 200.00 is credit.
        MvcTestResult over = post(accountant, "/api/v1/leases/" + leaseId + "/payments",
                "{\"bookingDate\": \"%s\", \"amount\": 2000.00}".formatted(today));
        assertThat(over).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.status").isEqualTo("PARTIALLY_ALLOCATED");
            json.assertThat().extractingPath("$.credit").isEqualTo(200.0);
        });
        String account = body(get(accountant, "/api/v1/leases/" + leaseId + "/account"));
        assertThat(new BigDecimal(JsonPath.read(account, "$.paid").toString())).isEqualByComparingTo("4000.00");
        // Charged are the charges due up to today (the current month only from its third working day on).
        BigDecimal charged = new BigDecimal(JsonPath.read(account, "$.charged").toString());
        assertThat(new BigDecimal(JsonPath.read(account, "$.balance").toString()))
                .isEqualByComparingTo(charged.subtract(new BigDecimal("4000.00")));

        // A retroactive increase of 30.00 for the last three months creates corrections paid from the credit.
        assertThat(post(manager, "/api/v1/leases/" + leaseId + "/rent-terms", """
                {"validFrom": "%s", "reason": "AGREEMENT", "components": [
                 {"type": "BASE_RENT", "amount": 780.00}, {"type": "UTILITY_PREPAYMENT", "amount": 200.00}]}
                """.formatted(start.plusMonths(1)))).hasStatusOk();
        long overId = id(over);
        assertThat(get(accountant, "/api/v1/leases/" + leaseId + "/payments?sort=bookingDate")).bodyJson()
                .extractingPath("$.items[?(@.id == %d)].credit".formatted(overId)).asArray().containsExactly(110.0);

        // Manual payments can be deleted; their allocations go with them.
        long cashId = id(cash);
        assertThat(delete(accountant, "/api/v1/payments/" + cashId + "?version=1"))
                .hasStatus(HttpStatus.NO_CONTENT);
        assertThat(database.asOwner().fetchCount(PAYMENT_ALLOCATION, PAYMENT_ALLOCATION.PAYMENT_ID.eq(cashId)))
                .isZero();
    }

    @Test
    void paymentsOnAnAccountForOtherPropertiesCannotBeAllocatedToThisLease() {
        // Requirement 115, decision 339 – hand-calculated: the account is used for property B only. The rent payment
        // of 950.00 with the reference of the lease in property A is not allocated automatically, and allocating it
        // by hand is rejected; month 1 of the lease stays unpaid (950.00 open). Once the account is also used for A,
        // the same payment pays month 1 completely: 750.00 base rent and 200.00 prepayment.
        long otherProperty = id(post(manager, "/api/v1/properties", """
                {"name": "Gartenstraße", "address": {"street": "Gartenstraße", "houseNumber": "3",
                 "zipCode": "10115", "city": "Berlin"}}
                """));
        assertThat(put(accountant, "/api/v1/bank-accounts/" + accountId, """
                {"name": "Mietkonto B", "iban": "%s", "propertyIds": [%d], "version": 0}
                """.formatted(ACCOUNT_IBAN, otherProperty))).hasStatusOk();

        assertThat(importFile(statement(""))).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.allocated").isEqualTo(0);
            json.assertThat().extractingPath("$.open").isEqualTo(2);
        });
        assertThat(paidOf("RENT", start)).isEqualByComparingTo("0.00");
        long rent = ((Number) JsonPath.<java.util.List<Object>>read(body(get(accountant,
                "/api/v1/payments?status=OPEN&direction=IN")), "$.items[?(@.amount == 950.0)].id").getFirst())
                .longValue();
        assertThat(get(accountant, "/api/v1/payments/" + rent + "/suggestions")).bodyJson()
                .extractingPath("$").asArray().isEmpty();
        assertThat(post(accountant, "/api/v1/payments/" + rent + "/allocation",
                "{\"leaseId\": %d, \"version\": 0}".formatted(leaseId))).hasStatus(HttpStatus.CONFLICT).bodyJson()
                .extractingPath("$.code").isEqualTo("PAYMENT_PROPERTY_MISMATCH");
        assertThat(post(accountant, "/api/v1/leases/" + leaseId + "/payments",
                "{\"bookingDate\": \"%s\", \"amount\": 10.00, \"bankAccountId\": %d}".formatted(today, accountId)))
                .hasStatus(HttpStatus.CONFLICT);
        assertThat(paidOf("RENT", start)).isEqualByComparingTo("0.00");

        // By property: the open payments of the account belong to B, nothing is assigned to A yet.
        assertThat(get(accountant, "/api/v1/payments?propertyId=" + otherProperty)).bodyJson()
                .extractingPath("$.totalItems").isEqualTo(3);
        assertThat(get(accountant, "/api/v1/payments?propertyId=" + propertyId)).bodyJson()
                .extractingPath("$.totalItems").isEqualTo(0);

        assertThat(put(accountant, "/api/v1/bank-accounts/" + accountId, """
                {"name": "Mietkonto", "iban": "%s", "propertyIds": [%d, %d], "version": 1}
                """.formatted(ACCOUNT_IBAN, otherProperty, propertyId))).hasStatusOk();
        assertThat(post(accountant, "/api/v1/payments/" + rent + "/allocation",
                "{\"leaseId\": %d, \"version\": 0}".formatted(leaseId))).hasStatusOk().bodyJson()
                .extractingPath("$.status").isEqualTo("ALLOCATED");
        assertThat(paidOf("RENT", start)).isEqualByComparingTo("950.00");
        assertThat(get(accountant, "/api/v1/payments?propertyId=" + propertyId)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.totalItems").isEqualTo(3);
            json.assertThat().extractingPath("$.items[?(@.id == %d)].leaseId".formatted(rent)).asArray()
                    .containsExactly((int) leaseId);
        });
        // A manual payment on the account is recorded with it.
        assertThat(post(accountant, "/api/v1/leases/" + leaseId + "/payments",
                "{\"bookingDate\": \"%s\", \"amount\": 10.00, \"bankAccountId\": %d}".formatted(today, accountId)))
                .hasStatus(HttpStatus.CREATED).bodyJson().extractingPath("$.bankAccountId").isEqualTo((int) accountId);
    }

    @Test
    void bankAccountsAreUniqueAndProtectedAndPaymentsBelongToTheOrganization() {
        assertThat(post(accountant, "/api/v1/bank-accounts", """
                {"name": "Doppelt", "iban": "%s"}
                """.formatted(ACCOUNT_IBAN))).hasStatus(HttpStatus.BAD_REQUEST).bodyJson()
                .extractingPath("$.errors[0].code").isEqualTo("Unique");
        assertThat(put(accountant, "/api/v1/bank-accounts/" + accountId, """
                {"name": "Mietkonto", "iban": "%s", "version": 0, "csvMapping": {"delimiter": ";",
                 "encoding": "ISO-8859-1", "dateFormat": "dd.MM.yy", "decimalSeparator": ",",
                 "bookingDateColumn": "Buchungstag", "amountColumn": "Betrag",
                 "counterpartyNameColumn": "Beguenstigter/Zahlungspflichtiger",
                 "counterpartyIbanColumn": "Kontonummer/IBAN", "purposeColumn": "Verwendungszweck"}}
                """.formatted(ACCOUNT_IBAN))).hasStatusOk();
        String csv = "Buchungstag;Betrag;Beguenstigter/Zahlungspflichtiger;Kontonummer/IBAN;Verwendungszweck\n"
                + today.format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.yy"))
                + ";950,00;Jonas Schulz;" + TENANT_IBAN + ";Miete\n";
        assertThat(mvc.post().uri("/api/v1/bank-accounts/" + accountId + "/imports")
                .header(HttpHeaders.AUTHORIZATION, bearer(accountant)).multipart()
                .file(new MockMultipartFile("file", "umsaetze.csv", "text/csv",
                        csv.getBytes(StandardCharsets.ISO_8859_1)))).hasStatusOk().bodyJson()
                .extractingPath("$.allocated").isEqualTo(1);
        assertThat(delete(accountant, "/api/v1/bank-accounts/" + accountId + "?version=1"))
                .hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code").isEqualTo("BANK_ACCOUNT_IN_USE");

        TestUser reader = database.createUser(tenant, "READONLY");
        TestUser stranger = database.createUser(database.createOrganization("Other " + UUID.randomUUID()), "ADMIN");
        assertThat(get(reader, "/api/v1/payments")).hasStatusOk();
        assertThat(post(reader, "/api/v1/leases/" + leaseId + "/payments",
                "{\"bookingDate\": \"%s\", \"amount\": 1}".formatted(today))).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(get(stranger, "/api/v1/payments")).bodyJson().extractingPath("$.totalItems").isEqualTo(0);
        assertThat(get(stranger, "/api/v1/bank-accounts")).bodyJson().extractingPath("$").asArray().isEmpty();
        assertThat(get(stranger, "/api/v1/leases/" + leaseId + "/payments")).hasStatus(HttpStatus.NOT_FOUND);
    }

    private BigDecimal paidOf(String type, LocalDate periodFrom) {
        return database.asOwner().select(DSL.coalesce(DSL.sum(PAYMENT_ALLOCATION.AMOUNT), BigDecimal.ZERO))
                .from(PAYMENT_ALLOCATION).join(CHARGE).on(CHARGE.ID.eq(PAYMENT_ALLOCATION.CHARGE_ID))
                .where(CHARGE.LEASE_ID.eq(leaseId), CHARGE.TYPE.eq(type), CHARGE.PERIOD_FROM.eq(periodFrom))
                .fetchSingle().value1();
    }

    /** A statement with the rent payment (with reference), an unknown sender and an outgoing payment. */
    private String statement(String comment) {
        String day = today.toString();
        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <Document xmlns="urn:iso:std:iso:20022:tech:xsd:camt.053.001.02">%s
                  <BkToCstmrStmt><Stmt><Acct><Id><IBAN>%s</IBAN></Id></Acct>
                    <Ntry><Amt Ccy="EUR">950.00</Amt><CdtDbtInd>CRDT</CdtDbtInd><Sts>BOOK</Sts>
                      <BookgDt><Dt>%s</Dt></BookgDt><AcctSvcrRef>R-%s-1</AcctSvcrRef>
                      <NtryDtls><TxDtls><RltdPties><Dbtr><Nm>Jonas Schulz</Nm></Dbtr>
                        <DbtrAcct><Id><IBAN>%s</IBAN></Id></DbtrAcct></RltdPties>
                        <RmtInf><Ustrd>Miete %s</Ustrd></RmtInf></TxDtls></NtryDtls></Ntry>
                    <Ntry><Amt Ccy="EUR">123.45</Amt><CdtDbtInd>CRDT</CdtDbtInd><Sts>BOOK</Sts>
                      <BookgDt><Dt>%s</Dt></BookgDt><AcctSvcrRef>R-%s-2</AcctSvcrRef>
                      <NtryDtls><TxDtls><RltdPties><Dbtr><Nm>Unbekannt</Nm></Dbtr></RltdPties>
                        </TxDtls></NtryDtls></Ntry>
                    <Ntry><Amt Ccy="EUR">50.00</Amt><CdtDbtInd>DBIT</CdtDbtInd><Sts>BOOK</Sts>
                      <BookgDt><Dt>%s</Dt></BookgDt><AcctSvcrRef>R-%s-3</AcctSvcrRef>
                      <NtryDtls><TxDtls><RltdPties><Cdtr><Nm>Stadtwerke</Nm></Cdtr></RltdPties>
                        </TxDtls></NtryDtls></Ntry>
                  </Stmt></BkToCstmrStmt>
                </Document>
                """.formatted(comment, ACCOUNT_IBAN, day, tenant, TENANT_IBAN, reference, day, tenant, day, tenant);
    }

    private MvcTestResult importFile(String xml) {
        return mvc.post().uri("/api/v1/bank-accounts/" + accountId + "/imports")
                .header(HttpHeaders.AUTHORIZATION, bearer(accountant)).multipart()
                .file(new MockMultipartFile("file", "auszug.xml", "text/xml", xml.getBytes(StandardCharsets.UTF_8)))
                .exchange();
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

    private MvcTestResult delete(TestUser user, String uri) {
        return mvc.delete().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user)).exchange();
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
