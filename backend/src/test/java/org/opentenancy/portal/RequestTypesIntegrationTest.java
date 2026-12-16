package org.opentenancy.portal;

import static org.opentenancy.portal.PortalFixture.body;
import static org.opentenancy.portal.PortalFixture.id;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.opentenancy.templates.DocumentType;
import org.opentenancy.templates.GoldenText;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * The request types of requirement 061: change of contact data, co-resident, sublease permission and landlord
 * confirmation, from the portal of Jonas (tenant of WE 01) to the decision of the management.
 */
@IntegrationTest
class RequestTypesIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private PortalFixture a;
    private String jonas;
    private TestUser clerk;

    @BeforeEach
    void setUp() {
        a = new PortalFixture(mvc, database, tokens);
        jonas = a.portalLogin(a.jonas);
        clerk = database.createUser(a.tenant, "CLERK");
    }

    private long submit(String type, String payload) {
        return id(a.post(jonas, "/api/v1/portal/requests", """
                {"type": "%s", "leaseId": %d, "payload": %s}
                """.formatted(type, a.leaseJonas, payload)));
    }

    private String decide(TestUser user, long request, boolean approve, String extra) {
        int version = JsonPath.read(body(a.get(a.manager, "/api/v1/requests/" + request)), "$.version");
        return body(a.post(user, "/api/v1/requests/" + request + "/decision",
                "{\"approve\": %s, \"version\": %d%s}".formatted(approve, version, extra)));
    }

    private static String text(MvcTestResult pdf) throws IOException {
        assertThat(pdf).hasStatusOk();
        try (PDDocument document = Loader.loadPDF(pdf.getResponse().getContentAsByteArray())) {
            return new PDFTextStripper().getText(document)
                    .replaceAll("[\\s\\u00A0\\u202F]+", " ");
        }
    }

    private List<String> leaseDocumentCategories() {
        return JsonPath.read(body(a.get(a.manager, "/api/v1/leases/" + a.leaseJonas + "/documents")),
                "$.items[*].category");
    }

    @Test
    void contactDataChangesAreAppliedOnApproval() {
        assertThat(JsonPath.<List<String>>read(body(a.get(jonas, "/api/v1/portal/request-types")), "$"))
                .contains("CONTACT_CHANGE", "CO_RESIDENT", "SUBLEASE", "LANDLORD_CONFIRMATION");
        // A tenant gives a forwarding address, not a new current address.
        assertThat(a.post(jonas, "/api/v1/portal/requests", """
                {"type": "CONTACT_CHANGE", "payload": {"address": {"type": "CURRENT", "street": "Neue Straße",
                 "houseNumber": "1", "zipCode": "10115", "city": "Berlin"}}}
                """)).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(a.post(jonas, "/api/v1/portal/requests", """
                {"type": "CONTACT_CHANGE", "payload": {"bankAccount": {"iban": "DE00 0000"}}}
                """)).hasStatus(HttpStatus.BAD_REQUEST);
        long request = submit("CONTACT_CHANGE", """
                {"name": {"firstName": "Jonas", "lastName": "Schulz-Weber"},
                 "address": {"type": "FORWARDING", "street": "Neue Straße", "houseNumber": "1",
                  "zipCode": "10115", "city": "Berlin", "validFrom": "%s"},
                 "bankAccount": {"iban": "DE89 3704 0044 0532 0130 00", "accountHolder": "Jonas Schulz-Weber"}}
                """.formatted(a.start.plusMonths(2)));

        assertThat(JsonPath.<String>read(decide(clerk, request, true, ""), "$.resultType")).isEqualTo("CONTACT");
        String contact = body(a.get(a.manager, "/api/v1/contacts/" + a.jonas));
        assertThat(JsonPath.<String>read(contact, "$.displayName")).isEqualTo("Schulz-Weber, Jonas");
        assertThat(JsonPath.<List<String>>read(contact, "$.addresses[*].type")).contains("FORWARDING");
        assertThat(JsonPath.<List<String>>read(contact, "$.bankAccounts[*].iban"))
                .contains("DE89370400440532013000");
    }

    @Test
    void aPartnerMovesInAndOutWithAPermissionLetter() {
        long moveIn = submit("CO_RESIDENT", """
                {"event": "MOVE_IN", "firstName": "Lea", "lastName": "Berg", "relationship": "PARTNER",
                 "date": "%s"}
                """.formatted(a.start.plusDays(10)));
        assertThat(JsonPath.<Boolean>read(body(a.get(a.manager, "/api/v1/requests/" + moveIn)),
                "$.payload.needsPermission")).isTrue();
        decide(clerk, moveIn, true, "");

        String lease = body(a.get(a.manager, "/api/v1/leases/" + a.leaseJonas));
        assertThat(JsonPath.<List<Integer>>read(lease, "$.occupancy[*].numberOfPersons")).containsExactly(1, 2);
        String occupants = body(a.get(a.manager, "/api/v1/leases/" + a.leaseJonas + "/occupants"));
        assertThat(JsonPath.<List<String>>read(occupants, "$.occupants[*].lastName")).containsExactly("Berg");
        assertThat(JsonPath.<List<String>>read(occupants, "$.permissions[*].kind")).containsExactly("CO_RESIDENT");
        assertThat(leaseDocumentCategories()).contains("LETTER");
        long occupant = ((Number) JsonPath.read(occupants, "$.occupants[0].id")).longValue();
        assertThat(JsonPath.<List<String>>read(body(a.get(jonas, "/api/v1/portal/leases/" + a.leaseJonas
                + "/occupants")), "$[*].lastName")).containsExactly("Berg");
        assertThat(a.get(a.portalLogin(a.mia), "/api/v1/portal/leases/" + a.leaseJonas + "/occupants"))
                .hasStatus(HttpStatus.NOT_FOUND);
        assertThat(JsonPath.<List<String>>read(body(a.get(jonas, "/api/v1/portal/leases/" + a.leaseJonas
                + "/confirmation-persons?date=" + a.start.plusDays(20))), "$"))
                .containsExactly("Jonas Schulz", "Lea Berg");

        long moveOut = submit("CO_RESIDENT", """
                {"event": "MOVE_OUT", "occupantId": %d, "date": "%s"}
                """.formatted(occupant, a.start.plusDays(40)));
        decide(clerk, moveOut, true, "");
        assertThat(JsonPath.<List<Integer>>read(body(a.get(a.manager, "/api/v1/leases/" + a.leaseJonas)),
                "$.occupancy[*].numberOfPersons")).containsExactly(1, 2, 1);
    }

    @Test
    void onlyManagersDecideASubleaseAndARefusalNeedsAReason() {
        long refused = submit("SUBLEASE", """
                {"scope": "PART", "persons": "Ana Lima", "from": "%s", "reason": "Auslandssemester",
                 "furnished": true}
                """.formatted(a.start.plusMonths(1)));
        int version = JsonPath.read(body(a.get(a.manager, "/api/v1/requests/" + refused)), "$.version");
        assertThat(a.post(clerk, "/api/v1/requests/" + refused + "/decision",
                "{\"approve\": true, \"version\": %d}".formatted(version))).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(a.post(a.manager, "/api/v1/requests/" + refused + "/decision",
                "{\"approve\": false, \"version\": %d}".formatted(version))).hasStatus(HttpStatus.BAD_REQUEST);
        decide(a.manager, refused, false, ", \"answer\": \"Die Wohnung ist für drei Personen zu klein.\"");

        long granted = submit("SUBLEASE", """
                {"scope": "PART", "persons": "Ana Lima", "from": "%s", "to": "%s", "reason": "Auslandssemester"}
                """.formatted(a.start.plusMonths(2), a.start.plusMonths(8)));
        String decided = decide(a.manager, granted, true,
                ", \"decision\": {\"conditions\": \"Nur das Zimmer zum Hof.\"}");
        assertThat(JsonPath.<String>read(decided, "$.resultType")).isEqualTo("PERMISSION");
        assertThat(JsonPath.<List<String>>read(body(a.get(a.manager, "/api/v1/leases/" + a.leaseJonas
                + "/occupants")), "$.permissions[*].decision")).containsExactlyInAnyOrder("GRANTED", "REFUSED");
    }

    /** Requirement 220 (L31, decision 630): the surcharge note is stored with the permission and printed. */
    @Test
    void aSubleasePermissionCarriesItsSurchargeNote() throws IOException {
        long tooLong = submit("SUBLEASE", """
                {"scope": "PART", "persons": "Ana Lima", "from": "%s", "reason": "Auslandssemester", "rent": "350.00"}
                """.formatted(a.start.plusMonths(1)));
        int version = JsonPath.read(body(a.get(a.manager, "/api/v1/requests/" + tooLong)), "$.version");
        assertThat(a.post(a.manager, "/api/v1/requests/" + tooLong + "/decision",
                "{\"approve\": true, \"version\": %d, \"decision\": {\"surchargeNote\": \"%s\"}}"
                        .formatted(version, "x".repeat(501)))).hasStatus(HttpStatus.BAD_REQUEST);

        String note = "Untermietzuschlag von 50,00 € monatlich ab dem 01.09.2027 (§ 553 Abs. 2 BGB)";
        decide(a.manager, tooLong, true, ", \"decision\": {\"conditions\": \"Nur das Zimmer zum Hof.\", "
                + "\"surchargeNote\": \"" + note + "\"}");
        long withoutNote = submit("SUBLEASE", """
                {"scope": "WHOLE", "persons": "Ben Ruiz", "from": "%s", "to": "%s", "reason": "Auslandssemester"}
                """.formatted(a.start.plusMonths(12), a.start.plusMonths(14)));
        decide(a.manager, withoutNote, true, "");

        String occupants = body(a.get(a.manager, "/api/v1/leases/" + a.leaseJonas + "/occupants"));
        assertThat(JsonPath.<List<String>>read(occupants, "$.permissions[?(@.persons == 'Ana Lima')].surchargeNote"))
                .containsExactly(note);
        assertThat(JsonPath.<List<Object>>read(occupants, "$.permissions[?(@.persons == 'Ben Ruiz')].surchargeNote"))
                .containsExactly((Object) null);
        long letter = ((Number) JsonPath.<List<Object>>read(occupants,
                "$.permissions[?(@.persons == 'Ana Lima')].documentId").getFirst()).longValue();
        assertThat(text(a.get(a.manager, "/api/v1/documents/" + letter + "/content")))
                .contains("Nur das Zimmer zum Hof. Untermietzuschlag: " + note);
    }

    @Test
    void theLandlordConfirmationNamesTheOwnerAndIsShared() throws IOException {
        long owner = id(a.post(a.manager, "/api/v1/contacts", """
                {"kind": "PERSON", "firstName": "Olga", "lastName": "Owner"}
                """));
        id(a.post(a.manager, "/api/v1/properties/" + a.propertyId + "/ownerships", """
                {"ownerContactId": %d, "unitId": %d, "shareNumerator": 1, "shareDenominator": 1}
                """.formatted(owner, a.flat1)));
        assertThat(a.post(jonas, "/api/v1/portal/requests", """
                {"type": "LANDLORD_CONFIRMATION", "leaseId": %d,
                 "payload": {"event": "MOVE_IN", "date": "%s", "persons": ["Somebody Else"]}}
                """.formatted(a.leaseJonas, a.start))).hasStatus(HttpStatus.BAD_REQUEST);
        long request = submit("LANDLORD_CONFIRMATION", """
                {"event": "MOVE_IN", "date": "%s", "persons": ["Jonas Schulz"]}
                """.formatted(a.start));

        String decided = decide(clerk, request, true, "");
        assertThat(JsonPath.<String>read(decided, "$.resultType")).isEqualTo("DOCUMENT");
        assertThat(leaseDocumentCategories()).contains("CONFIRMATION");
        long document = ((Number) JsonPath.read(decided, "$.resultId")).longValue();
        MvcTestResult confirmation = a.get(a.manager, "/api/v1/documents/" + document + "/content");
        String pdf = text(confirmation);
        // Requirement 217, L38: the text of the confirmation stays as it is.
        GoldenText.assertMatches(DocumentType.LANDLORD_CONFIRMATION, "de",
                confirmation.getResponse().getContentAsByteArray(),
                GoldenText.values(Map.of("organization", a.organization), GoldenText.dates("moveIn", a.start),
                        GoldenText.dates("today", LocalDate.now(ZoneId.of("Europe/Berlin")))));
        // § 19 (3) BMG: landlord (the owner, represented by the management), event and date, address, persons.
        assertThat(pdf).contains("Wohnungsgeberbestätigung", "Olga Owner", "vertreten durch", "Einzug",
                "Lindenstraße 12, 10969 Berlin", "WE 01", "Jonas Schulz", "§ 19 Abs. 6 BMG");
        assertThat(body(a.get(jonas, "/api/v1/portal/documents"))).contains("CONFIRMATION");

        // Mia's dwelling has no owner: the confirmation cannot name the landlord.
        assertThat(a.post(a.manager, "/api/v1/leases/" + a.leaseMia + "/landlord-confirmation", """
                {"event": "MOVE_IN", "date": "%s", "persons": ["Mia Wagner"]}
                """.formatted(a.start))).hasStatus(HttpStatus.CONFLICT);
    }
}
