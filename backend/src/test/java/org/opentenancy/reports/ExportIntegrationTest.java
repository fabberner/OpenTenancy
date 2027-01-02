package org.opentenancy.reports;

import static org.opentenancy.jooq.Tables.REPORT_EXPORT;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UnsupportedEncodingException;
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
import org.dhatim.fastexcel.reader.ReadableWorkbook;
import org.dhatim.fastexcel.reader.Row;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Exports of reports and lists (requirement 069): same rows as the screen, permission, audit entry. */
@IntegrationTest
class ExportIntegrationTest {

    // Per test, not static: a run across midnight would compare with the date of yesterday.
    private final LocalDate today = LocalDate.now(ZoneId.of("Europe/Berlin"));
    private final LocalDate start = YearMonth.from(today).minusMonths(3).atDay(1);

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
    private long propertyId;

    @BeforeEach
    void createLeases() {
        tenant = database.createOrganization("Exports " + UUID.randomUUID());
        manager = database.createUser(tenant, "MANAGER");
        accountant = database.createUser(tenant, "ACCOUNTANT");
        clerk = database.createUser(tenant, "CLERK");
        propertyId = id(post(manager, "/api/v1/properties", """
                {"name": "Lindenhof", "address": {"street": "Lindenstraße", "houseNumber": "12",
                 "zipCode": "10969", "city": "Berlin"}}
                """));
        long building = ((Number) JsonPath.read(body(get(manager, "/api/v1/properties/" + propertyId)),
                "$.buildings[0].id")).longValue();
        for (String name : List.of("A", "B")) {
            long unit = id(post(manager, "/api/v1/properties/" + propertyId + "/units", """
                    {"type": "APARTMENT", "name": "%s", "buildingId": %d, "areaSqm": 60}
                    """.formatted(name, building)));
            long contact = id(post(manager, "/api/v1/contacts",
                    "{\"kind\": \"PERSON\", \"firstName\": \"Anna\", \"lastName\": \"Mieter" + name + "\"}"));
            id(post(manager, "/api/v1/leases", """
                    {"propertyId": %d, "unitIds": [%d], "usage": "RESIDENTIAL", "startDate": "%s",
                     "rentType": "STANDARD", "parties": [{"contactId": %d, "role": "TENANT"}],
                     "rentComponents": [{"type": "BASE_RENT", "amount": 700.00}], "activate": true}
                    """.formatted(propertyId, unit, start, contact)));
        }
    }

    @Test
    void rentRollExcelHasTheRowsOfTheScreenAndIsLogged() throws IOException {
        MvcTestResult result = get(accountant, "/api/v1/reports/export?kind=RENT_ROLL&format=XLSX&language=de"
                + "&propertyId=" + propertyId);

        assertThat(result).hasStatusOk();
        assertThat(result.getResponse().getHeader(HttpHeaders.CONTENT_DISPOSITION))
                .contains("rent-roll_" + today + ".xlsx");
        try (ReadableWorkbook workbook = new ReadableWorkbook(new ByteArrayInputStream(
                result.getResponse().getContentAsByteArray()));
                var stream = workbook.getFirstSheet().openStream()) {
            List<Row> rows = stream.toList();
            assertThat(rows.getFirst().getCell(0).getText()).isEqualTo("Mietenliste");
            assertThat(rows.get(1).getCell(0).getText()).isEqualTo("Liegenschaft: Lindenhof");
            List<Row> data = rows.subList(rows.size() - 2, rows.size());
            assertThat(data).allSatisfy(r -> assertThat(r.getCell(5).asNumber()).isEqualByComparingTo("700.00"));
            assertThat(data.getFirst().getCell(3).getText()).startsWith("MieterA");
        }
        assertThat(database.asOwner().fetchCount(REPORT_EXPORT, REPORT_EXPORT.TENANT_ID.eq(tenant),
                REPORT_EXPORT.KIND.eq("REPORT_RENT_ROLL"), REPORT_EXPORT.ROW_COUNT.eq(2))).isEqualTo(1);
    }

    @Test
    void listsAsCsvInTheLanguageOfTheUser() {
        String leases = csv(get(manager, "/api/v1/leases/export?format=CSV&language=en&propertyId=" + propertyId));
        assertThat(leases).startsWith("﻿Lease;Property;Units;Tenants;Start;End;Status;Total rent")
                .contains("MieterA, Anna");
        assertThat(leases.lines().count()).isEqualTo(3);

        assertThat(get(accountant, "/api/v1/open-items/export?format=CSV&language=de")).hasStatusOk();
        // A description that looks like a formula is neutralized in CSV (OWASP CSV injection).
        List<Number> types = JsonPath.read(body(get(manager, "/api/v1/cost-types")), "$[?(@.code == 'MAINTENANCE')].id");
        id(post(accountant, "/api/v1/bills", """
                {"propertyId": %d, "costTypeId": %d, "invoiceDate": "%s", "grossAmount": 80.00,
                 "apportionableAmount": 0.00, "description": "=SUMME(A1)"}
                """.formatted(propertyId, types.getFirst().longValue(), today)));
        assertThat(csv(get(accountant, "/api/v1/bills/export?format=CSV"))).contains("'=SUMME(A1)");
        assertThat(get(accountant, "/api/v1/payments/export?format=CSV")).hasStatusOk();
        assertThat(database.asOwner().fetchCount(REPORT_EXPORT, REPORT_EXPORT.TENANT_ID.eq(tenant))).isEqualTo(4);
    }

    @Test
    void clerksCannotExport() {
        assertThat(get(clerk, "/api/v1/reports/export?kind=VACANCY")).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(get(clerk, "/api/v1/leases/export")).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(get(clerk, "/api/v1/bills/export")).hasStatus(HttpStatus.FORBIDDEN);
    }

    private String csv(MvcTestResult result) {
        assertThat(result).hasStatusOk();
        return new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
    }

    private MvcTestResult get(TestUser user, String uri) {
        return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user)).exchange();
    }

    private MvcTestResult post(TestUser user, String uri, String json) {
        return mvc.post().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user))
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
