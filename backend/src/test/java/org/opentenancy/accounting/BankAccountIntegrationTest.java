package org.opentenancy.accounting;

import static org.opentenancy.jooq.Tables.BANK_STATEMENT_IMPORT;
import static org.opentenancy.jooq.Tables.PAYMENT;
import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** The preview of a CSV mapping (requirement 214, L19): reads the first rows and stores nothing. */
@IntegrationTest
class BankAccountIntegrationTest {

    private static final String MAPPING = """
            {"delimiter": ";", "encoding": "ISO-8859-1", "dateFormat": "dd.MM.yy", "decimalSeparator": ",",
             "bookingDateColumn": "Buchungstag", "amountColumn": "Betrag", "valueDateColumn": "Valuta",
             "counterpartyNameColumn": "Beguenstigter/Zahlungspflichtiger",
             "counterpartyIbanColumn": "Kontonummer/IBAN", "purposeColumn": "Verwendungszweck"}
            """;
    private static final String CSV = """
            Buchungstag;Valutadatum;Betrag;Beguenstigter/Zahlungspflichtiger;Kontonummer/IBAN;Verwendungszweck
            03.11.26;03.11.26;950,00;Jonas Schulz;DE89 3704 0044 0532 0130 00;Miete November
            2026-11-04;;-89,90;Hausmeister Müller;;Rechnung 4711
            """;

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private TestUser accountant;
    private TestUser manager;
    private long accountId;
    private long tenant;

    @BeforeEach
    void createAccount() {
        tenant = database.createOrganization("Bank accounts " + UUID.randomUUID());
        accountant = database.createUser(tenant, "ACCOUNTANT");
        manager = database.createUser(tenant, "MANAGER");
        MvcTestResult created = mvc.post().uri("/api/v1/bank-accounts")
                .header(HttpHeaders.AUTHORIZATION, bearer(accountant)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\": \"Mietkonto\", \"iban\": \"DE02 1203 0000 0000 2020 51\"}").exchange();
        assertThat(created).hasStatus(HttpStatus.CREATED);
        accountId = ((Number) JsonPath.read(new String(created.getResponse().getContentAsByteArray(),
                StandardCharsets.UTF_8), "$.id")).longValue();
    }

    @Test
    void previewShowsTheFirstRowsAndMissingColumnsAndStoresNothing() {
        assertThat(preview(accountant, CSV.getBytes(StandardCharsets.ISO_8859_1))).hasStatusOk().bodyJson()
                .satisfies(json -> {
                    json.assertThat().extractingPath("$.missingColumns").asArray().containsExactly("Valuta");
                    json.assertThat().extractingPath("$.columns[1]").isEqualTo("Valutadatum");
                    json.assertThat().extractingPath("$.rows[0].amount").isEqualTo(950.0);
                    json.assertThat().extractingPath("$.rows[0].direction").isEqualTo("IN");
                    json.assertThat().extractingPath("$.rows[0].counterpartyIban")
                            .isEqualTo("DE89370400440532013000");
                    json.assertThat().extractingPath("$.rows[1].error").isEqualTo("InvalidDate");
                    json.assertThat().extractingPath("$.rows[1].counterpartyName").isEqualTo("Hausmeister Müller");
                    json.assertThat().extractingPath("$.rows[1].direction").isEqualTo("OUT");
                });

        // Neither the file nor the mapping nor a payment is stored.
        assertThat(database.asOwner().fetchCount(BANK_STATEMENT_IMPORT, BANK_STATEMENT_IMPORT.TENANT_ID.eq(tenant)))
                .isZero();
        assertThat(database.asOwner().fetchCount(PAYMENT, PAYMENT.TENANT_ID.eq(tenant))).isZero();
        assertThat(mvc.get().uri("/api/v1/bank-accounts").header(HttpHeaders.AUTHORIZATION, bearer(accountant))
                .exchange()).bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$[0].id").isEqualTo((int) accountId);
                    json.assertThat().extractingPath("$[0].csvMapping").isNull();
                });
    }

    @Test
    void onlyUsersWhoChangeBankAccountsMayPreview() {
        assertThat(preview(manager, CSV.getBytes(StandardCharsets.ISO_8859_1))).hasStatus(HttpStatus.FORBIDDEN);
    }

    private MvcTestResult preview(TestUser user, byte[] csv) {
        return mvc.post().uri("/api/v1/bank-accounts/csv-preview").header(HttpHeaders.AUTHORIZATION, bearer(user))
                .multipart()
                .file(new MockMultipartFile("file", "umsaetze.csv", "text/csv", csv))
                .file(new MockMultipartFile("mapping", "", MediaType.APPLICATION_JSON_VALUE,
                        MAPPING.getBytes(StandardCharsets.UTF_8)))
                .exchange();
    }

    private String bearer(TestUser user) {
        return "Bearer " + tokens.forSubject(user.subject());
    }
}
