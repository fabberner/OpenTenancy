package org.opentenancy.accounting;

import static org.opentenancy.jooq.Tables.CHARGE;
import static org.opentenancy.jooq.Tables.PAYMENT;
import static org.opentenancy.jooq.Tables.PAYMENT_ALLOCATION;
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
import org.opentenancy.accounting.DatevPostings.PaymentFact;
import org.opentenancy.shared.tenant.TenantContext;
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

/**
 * Splitting one payment across several leases (requirement 214, L20, decisions 605, 606) with the hand-calculated
 * example: a tenant with the flat lease (open: base rent 750.00 and prepayment 200.00) and the garage lease (open:
 * 60.00) transfers 1,010.00.
 *
 * <ul>
 *   <li>Split 950.00 / 60.00: the flat's base rent 750.00 and prepayment 200.00 and the garage's 60.00 are paid; both
 *       parts ALLOCATED, the original SPLIT. The bank counts 1,010.00 once; DATEV books 950.00 and 60.00, not
 *       1,010.00.</li>
 *   <li>Split 900.00 / 110.00: base rent 750.00 and prepayment 150.00 paid (50.00 open); the garage's 60.00 paid
 *       and 50.00 credit.</li>
 * </ul>
 */
@IntegrationTest
class PaymentSplitIntegrationTest {

    // Per test, not static: a run across midnight would compare with the date of yesterday.
    private final LocalDate today = LocalDate.now(ZoneId.of("Europe/Berlin"));
    private final LocalDate start = YearMonth.from(today).atDay(1);
    private static final String ACCOUNT_IBAN = "DE02120300000000202051";
    private static final String TENANT_IBAN = "DE89370400440532013000";

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    @Autowired
    private DatevRepository datev;

    @Autowired
    private OwnerStatementRepository ownerStatements;

    @Autowired
    private CommunityAccounting community;

    private long tenant;
    private TestUser manager;
    private TestUser accountant;
    private long propertyId;
    private long building;
    private long contact;
    private long flat;
    private long garage;
    private long accountId;

    @BeforeEach
    void tenantWithFlatAndGarage() {
        tenant = database.createOrganization("Split " + UUID.randomUUID());
        manager = database.createUser(tenant, "MANAGER");
        accountant = database.createUser(tenant, "ACCOUNTANT");
        propertyId = id(post(manager, "/api/v1/properties", """
                {"name": "Lindenhof", "address": {"street": "Lindenstraße", "houseNumber": "12",
                 "zipCode": "10969", "city": "Berlin"}}
                """));
        building = ((Number) JsonPath.read(body(get(manager, "/api/v1/properties/" + propertyId)),
                "$.buildings[0].id")).longValue();
        contact = id(post(manager, "/api/v1/contacts",
                "{\"kind\": \"PERSON\", \"firstName\": \"Jonas\", \"lastName\": \"Schulz\"}"));
        assertThat(post(manager, "/api/v1/contacts/" + contact + "/bank-accounts",
                "{\"iban\": \"" + TENANT_IBAN + "\"}")).hasStatus(HttpStatus.CREATED);
        flat = lease(propertyId, building, "APARTMENT", """
                [{"type": "BASE_RENT", "amount": 750.00}, {"type": "UTILITY_PREPAYMENT", "amount": 200.00}]""");
        garage = lease(propertyId, building, "GARAGE", "[{\"type\": \"BASE_RENT\", \"amount\": 60.00}]");
        accountId = id(post(accountant, "/api/v1/bank-accounts",
                "{\"name\": \"Mietkonto\", \"iban\": \"" + ACCOUNT_IBAN + "\"}"));
    }

    @Test
    void splitPaysEachLeaseCountsOnceAtTheBankAndCanBeUndone() {
        assertThat(importFile(statement("", false))).hasStatusOk().bodyJson()
                .extractingPath("$.open").isEqualTo(1);
        long payment = openPayment();

        // Validation: the parts add up exactly, 2-10 parts, one debtor each.
        assertThat(split(payment, 0, part("leaseId", flat, "950.00"), part("leaseId", garage, "50.00")))
                .hasStatus(HttpStatus.BAD_REQUEST).bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.errors[0].field").isEqualTo("parts");
                    json.assertThat().extractingPath("$.errors[0].code").isEqualTo("SumEqualsAmount");
                });
        assertThat(split(payment, 0, part("leaseId", flat, "1010.00"))).hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().extractingPath("$.errors[0].code").isEqualTo("TwoToTen");
        assertThat(split(payment, 0, part("leaseId", flat, "950.00"),
                "{\"amount\": 60.00}")).hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().extractingPath("$.errors[0].code").isEqualTo("OneDebtor");
        assertThat(split(payment, 3, part("leaseId", flat, "950.00"), part("leaseId", garage, "60.00")))
                .hasStatus(HttpStatus.CONFLICT);

        // 950.00 / 60.00.
        assertThat(split(payment, 0, part("leaseId", flat, "950.00"), part("leaseId", garage, "60.00")))
                .hasStatusOk().bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.status").isEqualTo("SPLIT");
                    json.assertThat().extractingPath("$.leaseId").isNull();
                    json.assertThat().extractingPath("$.parts[*].amount").asArray().containsExactly(950.0, 60.0);
                    json.assertThat().extractingPath("$.parts[0].leaseId").isEqualTo((int) flat);
                    json.assertThat().extractingPath("$.parts[0].names[0]").isEqualTo("Schulz, Jonas");
                });
        assertThat(paid(flat, "BASE_RENT")).isEqualByComparingTo("750.00");
        assertThat(paid(flat, "UTILITY_PREPAYMENT")).isEqualByComparingTo("200.00");
        assertThat(paid(garage, "BASE_RENT")).isEqualByComparingTo("60.00");
        // The lease accounts list the parts; "All payments" lists the bank transaction once.
        assertThat(get(accountant, "/api/v1/leases/" + flat + "/payments")).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.items[*].amount").asArray().containsExactly(950.0);
            json.assertThat().extractingPath("$.items[0].status").isEqualTo("ALLOCATED");
            json.assertThat().extractingPath("$.items[0].source").isEqualTo("SPLIT");
            json.assertThat().extractingPath("$.items[0].splitFromPaymentId").isEqualTo((int) payment);
            json.assertThat().extractingPath("$.items[0].splitFromAmount").isEqualTo(1010.0);
        });
        assertThat(get(accountant, "/api/v1/payments?direction=IN")).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.totalItems").isEqualTo(1);
            json.assertThat().extractingPath("$.items[0].status").isEqualTo("SPLIT");
        });
        assertThat(get(accountant, "/api/v1/payments?direction=IN&propertyId=" + propertyId)).bodyJson()
                .extractingPath("$.items[*].id").asArray().containsExactly((int) payment);
        assertThat(get(accountant, "/api/v1/payments?status=SPLIT")).bodyJson()
                .extractingPath("$.totalItems").isEqualTo(1);

        // Debtors see the parts: the owner statement income and DATEV book 950.00 and 60.00, not 1,010.00.
        LocalDate from = today.minusDays(1);
        LocalDate to = today.plusDays(1);
        assertThat(asTenant(() -> ownerStatements.payments(propertyId, from, to)).stream()
                .map(p -> p.total().toPlainString())).containsExactly("950.00", "60.00");
        assertThat(asTenant(() -> datev.leasePayments(List.of(propertyId), from, to)).stream()
                .map(PaymentFact::amount).map(BigDecimal::toPlainString)).containsExactly("950.00", "60.00");
        assertThat(asTenant(() -> datev.unassignedPayments(List.of(accountId), false, from, to))).isEmpty();
        // The bank sees the original: 1,010.00 once.
        assertThat(asTenant(() -> community.movements(List.of(accountId), from, to)).get(accountId).receipts())
                .isEqualByComparingTo("1010.00");
        assertThat(asTenant(() -> community.transactions(List.of(accountId), from, to)).stream()
                .filter(CommunityAccounting.Transaction::incoming).map(CommunityAccounting.Transaction::amount))
                .containsExactly(new BigDecimal("1010.00"));

        // Reimport: the transaction itself is a duplicate; a new transfer of 950.00 with the same purpose on the same
        // day is not compared with the part and is read.
        assertThat(importFile(statement("<!-- second download -->", true))).hasStatusOk().bodyJson()
                .satisfies(json -> {
                    json.assertThat().extractingPath("$.read").isEqualTo(2);
                    json.assertThat().extractingPath("$.skipped").isEqualTo(1);
                });

        // A part is not undone on its own; the split is.
        long part = JsonPath.<List<Number>>read(body(get(accountant, "/api/v1/leases/" + flat + "/payments")),
                "$.items[?(@.source == 'SPLIT')].id").getFirst().longValue();
        assertThat(delete(accountant, "/api/v1/payments/" + part + "/allocation?version=0"))
                .hasStatus(HttpStatus.CONFLICT);
        assertThat(split(payment, 1, part("leaseId", flat, "950.00"), part("leaseId", garage, "60.00")))
                .hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code").isEqualTo("PAYMENT_NOT_OPEN");
        assertThat(delete(accountant, "/api/v1/payments/" + payment + "/split?version=0"))
                .hasStatus(HttpStatus.CONFLICT);
        assertThat(delete(accountant, "/api/v1/payments/" + payment + "/split?version=1")).hasStatusOk().bodyJson()
                .satisfies(json -> {
                    json.assertThat().extractingPath("$.status").isEqualTo("OPEN");
                    json.assertThat().extractingPath("$.parts").isNull();
                });
        assertThat(paid(flat, "BASE_RENT")).isEqualByComparingTo("0.00");
        assertThat(paid(garage, "BASE_RENT")).isEqualByComparingTo("0.00");
        assertThat(database.asOwner().fetchCount(PAYMENT, PAYMENT.SPLIT_FROM_PAYMENT_ID.eq(payment))).isZero();
        assertThat(delete(accountant, "/api/v1/payments/" + payment + "/split?version=2"))
                .hasStatus(HttpStatus.CONFLICT);

        // 900.00 / 110.00: 50.00 of the flat's prepayment stays open, the garage keeps 50.00 credit.
        assertThat(split(payment, 2, part("leaseId", flat, "900.00"), part("leaseId", garage, "110.00")))
                .hasStatusOk();
        assertThat(paid(flat, "BASE_RENT")).isEqualByComparingTo("750.00");
        assertThat(paid(flat, "UTILITY_PREPAYMENT")).isEqualByComparingTo("150.00");
        assertThat(paid(garage, "BASE_RENT")).isEqualByComparingTo("60.00");
        assertThat(get(accountant, "/api/v1/leases/" + garage + "/payments")).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.items[0].status").isEqualTo("PARTIALLY_ALLOCATED");
            json.assertThat().extractingPath("$.items[0].credit").isEqualTo(50.0);
        });
    }

    @Test
    void debtorsMustBelongToTheAccountsPropertiesAndOthersCannotSplit() {
        long otherProperty = id(post(manager, "/api/v1/properties", """
                {"name": "Gartenstraße", "address": {"street": "Gartenstraße", "houseNumber": "3",
                 "zipCode": "10115", "city": "Berlin"}}
                """));
        long otherBuilding = ((Number) JsonPath.read(body(get(manager, "/api/v1/properties/" + otherProperty)),
                "$.buildings[0].id")).longValue();
        long elsewhere = lease(otherProperty, otherBuilding, "GARAGE", "[{\"type\": \"BASE_RENT\", \"amount\": 60.00}]");
        assertThat(put(accountant, "/api/v1/bank-accounts/" + accountId, """
                {"name": "Mietkonto", "iban": "%s", "propertyIds": [%d], "version": 0}
                """.formatted(ACCOUNT_IBAN, propertyId))).hasStatusOk();
        importFile(statement("", false));
        long payment = openPayment();

        // Requirement 115: a debtor of another property is refused, as for a single allocation; nothing is split.
        assertThat(split(payment, 0, part("leaseId", flat, "950.00"), part("leaseId", elsewhere, "60.00")))
                .hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code")
                .isEqualTo("PAYMENT_PROPERTY_MISMATCH");
        assertThat(database.asOwner().select(PAYMENT.STATUS).from(PAYMENT).where(PAYMENT.ID.eq(payment))
                .fetchSingle(PAYMENT.STATUS)).isEqualTo("OPEN");
        assertThat(database.asOwner().fetchCount(PAYMENT, PAYMENT.SPLIT_FROM_PAYMENT_ID.eq(payment))).isZero();

        // Readers may not split; other organizations do not see the payment.
        TestUser reader = database.createUser(tenant, "READONLY");
        TestUser stranger = database.createUser(database.createOrganization("Other " + UUID.randomUUID()), "ADMIN");
        assertThat(mvc.post().uri("/api/v1/payments/" + payment + "/split")
                .header(HttpHeaders.AUTHORIZATION, bearer(reader)).contentType(MediaType.APPLICATION_JSON)
                .content(splitBody(0, part("leaseId", flat, "950.00"), part("leaseId", garage, "60.00")))
                .exchange()).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(mvc.post().uri("/api/v1/payments/" + payment + "/split")
                .header(HttpHeaders.AUTHORIZATION, bearer(stranger)).contentType(MediaType.APPLICATION_JSON)
                .content(splitBody(0, part("leaseId", flat, "950.00"), part("leaseId", garage, "60.00")))
                .exchange()).hasStatus(HttpStatus.NOT_FOUND);
        // An outgoing payment cannot be split.
        long out = database.asOwner().select(PAYMENT.ID).from(PAYMENT)
                .where(PAYMENT.TENANT_ID.eq(tenant), PAYMENT.DIRECTION.eq("OUT")).fetchSingle(PAYMENT.ID);
        assertThat(split(out, 0, part("leaseId", flat, "25.00"), part("leaseId", garage, "25.00")))
                .hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code").isEqualTo("PAYMENT_NOT_OPEN");
    }

    private long lease(long property, long inBuilding, String type, String components) {
        long unit = id(post(manager, "/api/v1/properties/" + property + "/units", """
                {"type": "%s", "name": "%s", "buildingId": %d, "areaSqm": 20}
                """.formatted(type, UUID.randomUUID().toString().substring(0, 8), inBuilding)));
        return id(post(manager, "/api/v1/leases", """
                {"propertyId": %d, "unitIds": [%d], "usage": "RESIDENTIAL", "startDate": "%s",
                 "rentType": "STANDARD", "parties": [{"contactId": %d, "role": "TENANT"}],
                 "rentComponents": %s, "activate": true}
                """.formatted(property, unit, start, contact, components)));
    }

    private long openPayment() {
        List<Number> ids = JsonPath.read(body(get(accountant, "/api/v1/payments?status=OPEN&direction=IN")),
                "$.items[*].id");
        assertThat(ids).hasSize(1);
        return ids.getFirst().longValue();
    }

    private BigDecimal paid(long lease, String component) {
        return database.asOwner().select(DSL.coalesce(DSL.sum(PAYMENT_ALLOCATION.AMOUNT), BigDecimal.ZERO))
                .from(PAYMENT_ALLOCATION).join(CHARGE).on(CHARGE.ID.eq(PAYMENT_ALLOCATION.CHARGE_ID))
                .where(CHARGE.LEASE_ID.eq(lease), CHARGE.RENT_COMPONENT_TYPE.eq(component))
                .fetchSingle().value1();
    }

    private <T> T asTenant(ScopedValue.CallableOp<T, RuntimeException> query) {
        return TenantContext.callWithTenant(tenant, query);
    }

    private static String part(String debtor, long id, String amount) {
        return "{\"%s\": %d, \"amount\": %s}".formatted(debtor, id, amount);
    }

    private static String splitBody(int version, String... parts) {
        return "{\"version\": %d, \"parts\": [%s]}".formatted(version, String.join(", ", parts));
    }

    private MvcTestResult split(long payment, int version, String... parts) {
        return post(accountant, "/api/v1/payments/" + payment + "/split", splitBody(version, parts));
    }

    /**
     * The transfer of 1,010.00 for flat and garage (no bank reference, so the duplicate check compares the data) and
     * an outgoing payment; with {@code second} also a new transfer of 950.00 with the same data.
     */
    private String statement(String comment, boolean second) {
        String day = today.toString();
        String entry = """
                    <Ntry><Amt Ccy="EUR">%s</Amt><CdtDbtInd>CRDT</CdtDbtInd><Sts>BOOK</Sts>
                      <BookgDt><Dt>%s</Dt></BookgDt>
                      <NtryDtls><TxDtls><RltdPties><Dbtr><Nm>Jonas Schulz</Nm></Dbtr>
                        <DbtrAcct><Id><IBAN>%s</IBAN></Id></DbtrAcct></RltdPties>
                        <RmtInf><Ustrd>Miete Wohnung und Garage</Ustrd></RmtInf></TxDtls></NtryDtls></Ntry>
                """;
        String entries = entry.formatted("1010.00", day, TENANT_IBAN)
                + (second ? entry.formatted("950.00", day, TENANT_IBAN) : """
                    <Ntry><Amt Ccy="EUR">50.00</Amt><CdtDbtInd>DBIT</CdtDbtInd><Sts>BOOK</Sts>
                      <BookgDt><Dt>%s</Dt></BookgDt><AcctSvcrRef>OUT-%s</AcctSvcrRef>
                      <NtryDtls><TxDtls><RltdPties><Cdtr><Nm>Stadtwerke</Nm></Cdtr></RltdPties>
                        </TxDtls></NtryDtls></Ntry>
                """.formatted(day, tenant));
        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <Document xmlns="urn:iso:std:iso:20022:tech:xsd:camt.053.001.02">%s
                  <BkToCstmrStmt><Stmt><Acct><Id><IBAN>%s</IBAN></Id></Acct>
                %s  </Stmt></BkToCstmrStmt>
                </Document>
                """.formatted(comment, ACCOUNT_IBAN, entries);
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
