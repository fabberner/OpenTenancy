package org.opentenancy.tickets;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.UnsupportedEncodingException;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.opentenancy.shared.time.BusinessDays;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** The inspection and maintenance plan via the REST API (requirement 175, decisions 467–471). */
@IntegrationTest
class InspectionIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private final LocalDate today = BusinessDays.today();
    private TestUser manager;
    private TestUser clerk;
    private TestUser reader;
    private long propertyId;
    private long building;
    private long provider;

    @BeforeEach
    void createProperty() {
        long tenant = database.createOrganization("Inspections " + UUID.randomUUID());
        manager = database.createUser(tenant, "MANAGER");
        clerk = database.createUser(tenant, "CLERK");
        reader = database.createUser(tenant, "READONLY");
        propertyId = id(post(manager, "/api/v1/properties", """
                {"name": "Lindenhof", "address": {"street": "Lindenstraße", "houseNumber": "12",
                 "zipCode": "10969", "city": "Berlin"}}
                """));
        building = ((Number) JsonPath.read(body(get(manager, "/api/v1/properties/" + propertyId)),
                "$.buildings[0].id")).longValue();
        provider = id(post(manager, "/api/v1/contacts", """
                {"kind": "COMPANY", "companyName": "Spielplatzprüfung Nord", "serviceProvider": true}
                """));
    }

    @Test
    void theCatalogueSuggestsIntervalsAndLegalBases() {
        assertThat(get(reader, "/api/v1/inspections/catalogue")).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$[?(@.key == 'SMOKE_ALARMS')].intervalMonths").asArray()
                    .containsExactly(12);
            json.assertThat().extractingPath("$[?(@.key == 'SMOKE_ALARMS')].legalBasis").asArray()
                    .containsExactly("DIN 14676");
            json.assertThat().extractingPath("$[?(@.key == 'LEGIONELLA')].intervalMonths").asArray()
                    .containsExactly(36);
        });
    }

    @Test
    void statusByDueDateAndCompletionWithDefectsCreatesATicket() {
        long overdue = id(post(manager, "/api/v1/inspections", """
                {"propertyId": %d, "kind": "PLAYGROUND_MAIN", "name": "Spielplatz Hauptinspektion",
                 "intervalMonths": 12, "legalBasis": "DIN EN 1176-7", "lastDate": "%s",
                 "responsibleContactId": %d}
                """.formatted(propertyId, today.minusMonths(13), provider)));
        long planned = id(post(manager, "/api/v1/inspections", """
                {"propertyId": %d, "buildingId": %d, "kind": "ROOF_GUTTER", "name": "Dachrinne",
                 "intervalMonths": 12, "lastDate": "%s"}
                """.formatted(propertyId, building, today.minusMonths(1))));

        assertThat(get(reader, "/api/v1/inspections?propertyId=" + propertyId)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.items[0].id").isEqualTo((int) overdue);
            json.assertThat().extractingPath("$.items[0].status").isEqualTo("OVERDUE");
            json.assertThat().extractingPath("$.items[0].contractorName").isEqualTo("Spielplatzprüfung Nord");
            json.assertThat().extractingPath("$.items[1].status").isEqualTo("PLANNED");
            json.assertThat().extractingPath("$.items[1].place").isEqualTo(
                    JsonPath.read(body(get(manager, "/api/v1/properties/" + propertyId)), "$.buildings[0].name"));
        });
        assertThat(get(reader, "/api/v1/inspections?status=OVERDUE&propertyId=" + propertyId)).bodyJson()
                .extractingPath("$.totalItems").isEqualTo(1);

        // A clerk completes it with defects and a ticket; without proof it is marked so.
        assertThat(post(clerk, "/api/v1/inspections/" + overdue + "/completion", """
                {"date": "%s", "result": "DEFECTS", "note": "Schaukelkette verschlissen", "createTicket": true}
                """.formatted(today))).hasStatusOk().bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.ticketId").isNotNull();
                    json.assertThat().extractingPath("$.inspection.status").isEqualTo("PLANNED");
                    json.assertThat().extractingPath("$.inspection.dueDate")
                            .isEqualTo(today.plusMonths(12).toString());
                    json.assertThat().extractingPath("$.inspection.withoutProof").isEqualTo(true);
                    json.assertThat().extractingPath("$.inspection.lastResult").isEqualTo("DEFECTS");
                });
        assertThat(get(reader, "/api/v1/tickets?propertyId=" + propertyId)).bodyJson()
                .extractingPath("$.items[0].title").isEqualTo("Defect: Spielplatz Hauptinspektion");
        assertThat(get(reader, "/api/v1/inspections?status=WITHOUT_PROOF&propertyId=" + propertyId)).bodyJson()
                .extractingPath("$.totalItems").isEqualTo(1);
        assertThat(get(reader, "/api/v1/inspections/" + overdue + "/events")).bodyJson()
                .extractingPath("$[0].note").isEqualTo("Schaukelkette verschlissen");

        assertThat(post(clerk, "/api/v1/inspections/" + planned + "/completion", """
                {"date": "%s", "result": "OK"}
                """.formatted(today.plusDays(2)))).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void orderingCreatesATicketForTheServiceProvider() {
        long inspection = id(post(manager, "/api/v1/inspections", """
                {"propertyId": %d, "kind": "PLAYGROUND_MAIN", "name": "Spielplatz", "intervalMonths": 12,
                 "responsibleContactId": %d}
                """.formatted(propertyId, provider)));
        long ticket = ((Number) JsonPath.read(body(post(clerk, "/api/v1/inspections/" + inspection + "/order",
                "{}")), "$.ticketId")).longValue();
        assertThat(get(reader, "/api/v1/tickets/" + ticket)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.vendorContactId").isEqualTo((int) provider);
            json.assertThat().extractingPath("$.title").isEqualTo("Inspection: Spielplatz");
        });
        assertThat(get(reader, "/api/v1/inspections/" + inspection + "/events")).bodyJson()
                .extractingPath("$[0].kind").isEqualTo("ORDERED");

        long withoutProvider = id(post(manager, "/api/v1/inspections", """
                {"propertyId": %d, "name": "Bäume", "intervalMonths": 12}
                """.formatted(propertyId)));
        assertThat(post(clerk, "/api/v1/inspections/" + withoutProvider + "/order", "{}"))
                .hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void thePlanAsPdfAndThePermissions() {
        id(post(manager, "/api/v1/inspections", """
                {"propertyId": %d, "name": "Blitzschutz", "intervalMonths": 48}
                """.formatted(propertyId)));
        MvcTestResult pdf = get(reader, "/api/v1/properties/" + propertyId + "/inspection-plan.pdf?language=de");
        assertThat(pdf).hasStatusOk().hasContentType(MediaType.APPLICATION_PDF);
        assertThat(pdf.getResponse().getContentAsByteArray()).startsWith("%PDF".getBytes());

        assertThat(post(reader, "/api/v1/inspections", """
                {"propertyId": %d, "name": "x", "intervalMonths": 12}
                """.formatted(propertyId))).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(post(manager, "/api/v1/inspections", """
                {"propertyId": %d, "name": "x", "intervalMonths": 12, "responsibleContactId": %d,
                 "responsibleUserId": 1}
                """.formatted(propertyId, provider))).hasStatus(HttpStatus.BAD_REQUEST);
        long person = id(post(manager, "/api/v1/contacts", "{\"kind\": \"PERSON\", \"lastName\": \"Keiner\"}"));
        assertThat(post(manager, "/api/v1/inspections", """
                {"propertyId": %d, "name": "x", "intervalMonths": 12, "responsibleContactId": %d}
                """.formatted(propertyId, person))).hasStatus(HttpStatus.BAD_REQUEST).bodyJson()
                .extractingPath("$.errors[0].code").isEqualTo("ServiceProvider");
    }

    @Test
    void thePlanFiltersByKindOwnInspectionsAndResponsibleUser() {
        long smoke = id(post(manager, "/api/v1/inspections", """
                {"propertyId": %d, "kind": "SMOKE_ALARMS", "name": "Rauchwarnmelder", "intervalMonths": 12,
                 "responsibleUserId": %d}
                """.formatted(propertyId, clerk.userId())));
        long own = id(post(manager, "/api/v1/inspections", """
                {"propertyId": %d, "name": "Blitzschutz", "intervalMonths": 48}
                """.formatted(propertyId)));
        long gutter = id(post(manager, "/api/v1/inspections", """
                {"propertyId": %d, "kind": "ROOF_GUTTER", "name": "Dachrinne", "intervalMonths": 12,
                 "responsibleUserId": %d}
                """.formatted(propertyId, manager.userId())));

        String list = "/api/v1/inspections?propertyId=" + propertyId;
        assertThat(inspectionIds(list + "&kind=SMOKE_ALARMS")).containsExactly((int) smoke);
        assertThat(inspectionIds(list + "&kind=OWN")).containsExactly((int) own);
        assertThat(inspectionIds(list + "&responsibleUserId=" + clerk.userId())).containsExactly((int) smoke);
        assertThat(inspectionIds(list + "&responsibleUserId=" + manager.userId())).containsExactly((int) gutter);
        assertThat(inspectionIds(list + "&kind=OWN&responsibleUserId=" + clerk.userId())).isEmpty();
    }

    private List<Integer> inspectionIds(String uri) {
        return JsonPath.read(body(get(reader, uri)), "$.items[*].id");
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
