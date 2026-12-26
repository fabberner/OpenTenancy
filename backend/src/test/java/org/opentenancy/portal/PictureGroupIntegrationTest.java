package org.opentenancy.portal;

import static org.opentenancy.jooq.Tables.BILL;
import static org.opentenancy.jooq.Tables.COST_TYPE;
import static org.opentenancy.portal.PortalFixture.body;
import static org.opentenancy.portal.PortalFixture.id;
import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import javax.imageio.ImageIO;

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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * Requirement 095: picture groups with period, phases, ticket and bills; one group per picture; the owner portal
 * shows groups shown to owners of their property or unit, tenants and other owners see nothing.
 */
@IntegrationTest
class PictureGroupIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private PortalFixture a;
    private PortalFixture b;
    private long before;
    private long after;
    private long flat2Picture;

    @BeforeEach
    void setUp() {
        a = new PortalFixture(mvc, database, tokens);
        b = new PortalFixture(mvc, database, tokens);
        before = picture(a, "vorher.jpg", a.flat1);
        after = picture(a, "nachher.jpg", a.flat1);
        flat2Picture = picture(a, "flur.jpg", a.flat2);
    }

    private long picture(PortalFixture f, String name, Long unitId) {
        var request = mvc.post().uri("/api/v1/properties/" + f.propertyId + "/documents")
                .header(HttpHeaders.AUTHORIZATION, f.bearer(f.manager.subject()))
                .multipart().file(new MockMultipartFile("file", name, "image/jpeg", jpeg()))
                .param("category", "PICTURE");
        if (unitId != null) {
            request = request.param("unitId", String.valueOf(unitId));
        }
        return id(request.exchange());
    }

    private long group(String json) {
        return id(a.post(a.manager, "/api/v1/properties/" + a.propertyId + "/picture-groups", json));
    }

    private long owner(long unitId, String name) {
        long contact = id(a.post(a.manager, "/api/v1/contacts",
                "{\"kind\": \"PERSON\", \"firstName\": \"%s\", \"lastName\": \"Owner\"}".formatted(name)));
        id(a.post(a.manager, "/api/v1/properties/" + a.propertyId + "/ownerships", """
                {"ownerContactId": %d, "unitId": %d, "shareNumerator": 1, "shareDenominator": 1}
                """.formatted(contact, unitId)));
        return contact;
    }

    @Test
    void aGroupHoldsPicturesWithPhasesAndOnePictureIsInOneGroupOnly() {
        long ticket = ((Number) JsonPath.read(body(a.post(a.manager, "/api/v1/tickets", """
                {"propertyId": %d, "unitId": %d, "title": "Bad undicht", "priority": "NORMAL", "reportedAt": "%s"}
                """.formatted(a.propertyId, a.flat1, BusinessDays.today()))), "$.id")).longValue();
        long bill = bill(a);
        long renovation = group("""
                {"unitId": %d, "title": "Badsanierung WE 01", "dateFrom": "2026-10-01", "dateTo": "2026-10-20",
                 "description": "Fliesen und Dusche", "ticketId": %d, "billIds": [%d]}
                """.formatted(a.flat1, ticket, bill));

        String assigned = body(a.put(a.manager, "/api/v1/picture-groups/" + renovation + "/pictures", """
                {"pictures": [{"documentId": %d, "phase": "AFTER"}, {"documentId": %d, "phase": "BEFORE"}]}
                """.formatted(after, before)));
        assertThat(JsonPath.<List<Integer>>read(assigned, "$.pictures[*].documentId"))
                .containsExactly((int) before, (int) after);
        assertThat(JsonPath.<List<String>>read(assigned, "$.pictures[*].phase")).containsExactly("BEFORE", "AFTER");
        assertThat(JsonPath.<String>read(assigned, "$.ticketReference")).startsWith("T-");
        assertThat(JsonPath.<List<Integer>>read(assigned, "$.bills[*].id")).containsExactly((int) bill);
        // A unit group takes no picture of another unit.
        assertThat(a.put(a.manager, "/api/v1/picture-groups/" + renovation + "/pictures",
                "{\"pictures\": [{\"documentId\": %d}]}".formatted(flat2Picture))).hasStatus(HttpStatus.BAD_REQUEST);

        // Moved to a property group: it leaves the first group.
        long house = group("{\"title\": \"Fassade\", \"dateFrom\": \"2026-09-01\"}");
        assertThat(a.put(a.manager, "/api/v1/picture-groups/" + house + "/pictures",
                "{\"pictures\": [{\"documentId\": %d}, {\"documentId\": %d}]}".formatted(after, flat2Picture)))
                .hasStatusOk();
        assertThat(JsonPath.<List<Integer>>read(body(a.get(a.manager, "/api/v1/properties/" + a.propertyId
                + "/picture-groups?unitId=" + a.flat1)), "$[0].pictures[*].documentId"))
                .containsExactly((int) before);
        String gallery = body(a.get(a.manager, "/api/v1/properties/" + a.propertyId + "/pictures"));
        assertThat(JsonPath.<List<Integer>>read(gallery, "$[?(@.id == %d)].groupId".formatted(after)))
                .containsExactly((int) house);

        // Ticket and bill list the group.
        assertThat(a.get(a.manager, "/api/v1/tickets/" + ticket + "/picture-groups")).bodyJson()
                .extractingPath("$[*].title").asArray().containsExactly("Badsanierung WE 01");
        assertThat(a.get(a.manager, "/api/v1/bills/" + bill + "/picture-groups")).bodyJson()
                .extractingPath("$[*].id").asArray().containsExactly((int) renovation);

        // Deleting the group keeps its pictures, without group and phase.
        assertThat(a.delete(a.manager, "/api/v1/picture-groups/" + renovation + "?version=0"))
                .hasStatus(HttpStatus.NO_CONTENT);
        String afterDelete = body(a.get(a.manager, "/api/v1/properties/" + a.propertyId + "/pictures"));
        assertThat(JsonPath.<List<Object>>read(afterDelete, "$[?(@.id == %d)].groupId".formatted(before)))
                .containsExactly((Object) null);
    }

    @Test
    void ticketsBillsAndUnitsOfAnotherPropertyAreRefused() {
        long otherTicket = ((Number) JsonPath.read(body(b.post(b.manager, "/api/v1/tickets", """
                {"propertyId": %d, "title": "Fremd", "priority": "NORMAL", "reportedAt": "%s"}
                """.formatted(b.propertyId, BusinessDays.today()))), "$.id")).longValue();
        assertThat(a.post(a.manager, "/api/v1/properties/" + a.propertyId + "/picture-groups", """
                {"title": "x", "dateFrom": "2026-01-01", "ticketId": %d}
                """.formatted(otherTicket))).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(a.post(a.manager, "/api/v1/properties/" + a.propertyId + "/picture-groups", """
                {"title": "x", "dateFrom": "2026-01-01", "unitId": %d}
                """.formatted(b.flat1))).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(a.post(a.manager, "/api/v1/properties/" + a.propertyId + "/picture-groups", """
                {"title": "x", "dateFrom": "2026-02-01", "dateTo": "2026-01-01"}
                """)).hasStatus(HttpStatus.BAD_REQUEST);
        long group = group("{\"title\": \"Haus\", \"dateFrom\": \"2026-01-01\"}");
        long foreignPicture = picture(b, "fremd.jpg", null);
        assertThat(a.put(a.manager, "/api/v1/picture-groups/" + group + "/pictures",
                "{\"pictures\": [{\"documentId\": %d}]}".formatted(foreignPicture))).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(b.get(b.manager, "/api/v1/properties/" + a.propertyId + "/picture-groups"))
                .hasStatus(HttpStatus.NOT_FOUND);
        TestUser reader = database.createUser(a.tenant, "READONLY");
        assertThat(a.get(reader, "/api/v1/properties/" + a.propertyId + "/picture-groups")).hasStatusOk();
        assertThat(a.post(reader, "/api/v1/properties/" + a.propertyId + "/picture-groups",
                "{\"title\": \"x\", \"dateFrom\": \"2026-01-01\"}")).hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    void ownersSeeGroupsShownToThemTenantsAndOtherOwnersSeeNothing() {
        String olga = a.portalLogin(owner(a.flat1, "Olga"));
        String otto = a.portalLogin(owner(a.flat2, "Otto"));
        String jonas = a.portalLogin(a.jonas);
        long unitGroup = group("""
                {"unitId": %d, "title": "Bad WE 01", "dateFrom": "2026-10-01", "portalVisible": true}
                """.formatted(a.flat1));
        long houseGroup = group("{\"title\": \"Dach\", \"dateFrom\": \"2026-08-01\", \"portalVisible\": true}");
        group("{\"title\": \"Intern\", \"dateFrom\": \"2026-07-01\"}");
        a.put(a.manager, "/api/v1/picture-groups/" + unitGroup + "/pictures",
                "{\"pictures\": [{\"documentId\": %d, \"phase\": \"BEFORE\"}]}".formatted(before));
        a.put(a.manager, "/api/v1/picture-groups/" + houseGroup + "/pictures",
                "{\"pictures\": [{\"documentId\": %d}]}".formatted(flat2Picture));

        assertThat(a.get(olga, "/api/v1/portal/picture-groups")).bodyJson().extractingPath("$[*].title").asArray()
                .containsExactly("Bad WE 01", "Dach");
        assertThat(a.get(otto, "/api/v1/portal/picture-groups")).bodyJson().extractingPath("$[*].title").asArray()
                .containsExactly("Dach");
        assertThat(a.get(jonas, "/api/v1/portal/picture-groups")).bodyJson().extractingPath("$.length()")
                .isEqualTo(0);

        String uri = "/api/v1/portal/picture-groups/" + unitGroup + "/pictures/" + before;
        MvcTestResult thumbnail = a.get(olga, uri + "/thumbnail");
        assertThat(thumbnail).hasStatusOk();
        assertThat(a.get(olga, uri + "/content")).hasStatusOk();
        assertThat(a.get(otto, uri + "/thumbnail")).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(a.get(jonas, uri + "/content")).hasStatus(HttpStatus.NOT_FOUND);
        // A picture of the property that is not in the group is not reachable through it.
        assertThat(a.get(olga, "/api/v1/portal/picture-groups/" + unitGroup + "/pictures/" + after + "/content"))
                .hasStatus(HttpStatus.NOT_FOUND);
        String other = b.portalLogin(b.jonas);
        assertThat(b.get(other, uri + "/content")).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void groupsOfAnArchivedPropertyAreReadOnly() {
        long group = group("{\"title\": \"Fassade\", \"dateFrom\": \"2026-09-01\"}");
        a.put(a.manager, "/api/v1/picture-groups/" + group + "/pictures",
                "{\"pictures\": [{\"documentId\": %d}]}".formatted(before));
        String groups = "/api/v1/properties/" + a.propertyId + "/picture-groups";
        archive(true);

        assertArchived(a.post(a.manager, groups, "{\"title\": \"Neu\", \"dateFrom\": \"2026-09-01\"}"));
        assertArchived(a.put(a.manager, "/api/v1/picture-groups/" + group,
                "{\"title\": \"Fassade Nord\", \"dateFrom\": \"2026-09-01\", \"version\": 0}"));
        assertArchived(a.put(a.manager, "/api/v1/picture-groups/" + group + "/pictures",
                "{\"pictures\": [{\"documentId\": %d}]}".formatted(after)));
        assertArchived(a.delete(a.manager, "/api/v1/pictures/" + before + "/group"));
        assertArchived(a.delete(a.manager, "/api/v1/picture-groups/" + group + "?version=0"));
        // Reading stays possible.
        assertThat(a.get(a.manager, groups)).bodyJson().extractingPath("$[0].pictures[*].documentId").asArray()
                .containsExactly((int) before);

        archive(false);
        assertThat(a.delete(a.manager, "/api/v1/pictures/" + before + "/group")).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(a.delete(a.manager, "/api/v1/picture-groups/" + group + "?version=0"))
                .hasStatus(HttpStatus.NO_CONTENT);
    }

    @Test
    void aGroupLinkedToATicketShowsTheTicketPhotos() {
        long ticket = ((Number) JsonPath.read(body(a.post(a.manager, "/api/v1/tickets", """
                {"propertyId": %d, "unitId": %d, "title": "Wasserfleck", "priority": "NORMAL", "reportedAt": "%s"}
                """.formatted(a.propertyId, a.flat1, BusinessDays.today()))), "$.id")).longValue();
        long first = ticketDocument(ticket, "fleck-1.jpg", "image/jpeg", jpeg(), "PICTURE");
        long second = ticketDocument(ticket, "fleck-2.jpg", "image/jpeg", jpeg(), "PICTURE");
        ticketDocument(ticket, "angebot.pdf", "application/pdf", "%PDF-1.4 angebot".getBytes(), "OTHER");
        long group = id(a.post(a.manager, "/api/v1/properties/" + a.propertyId + "/picture-groups", """
                {"unitId": %d, "title": "Wasserschaden", "dateFrom": "2026-10-01", "ticketId": %d}
                """.formatted(a.flat1, ticket)));
        String assigned = body(a.put(a.manager, "/api/v1/picture-groups/" + group + "/pictures",
                "{\"pictures\": [{\"documentId\": %d, \"phase\": \"BEFORE\"}]}".formatted(before)));
        assertThat(JsonPath.<List<Integer>>read(assigned, "$.ticketPictures[*].documentId"))
                .containsExactly((int) first, (int) second);

        String listed = body(a.get(a.manager, "/api/v1/properties/" + a.propertyId + "/picture-groups"));
        assertThat(JsonPath.<List<Integer>>read(listed, "$[0].ticketPictures[*].documentId"))
                .containsExactly((int) first, (int) second);
        assertThat(JsonPath.<List<Object>>read(listed, "$[0].ticketPictures[*].phase")).containsOnlyNulls();
        assertThat(JsonPath.<List<Integer>>read(listed, "$[0].pictures[*].documentId")).containsExactly((int) before);
        assertThat(JsonPath.<Integer>read(listed, "$[0].pictureCount")).isEqualTo(1);
        // Lists of tickets leave the pictures out, as their own pictures.
        assertThat(a.get(a.manager, "/api/v1/tickets/" + ticket + "/picture-groups")).bodyJson()
                .extractingPath("$[0].ticketPictures").asArray().isEmpty();
    }

    private long ticketDocument(long ticket, String name, String type, byte[] content, String category) {
        return id(mvc.post().uri("/api/v1/tickets/" + ticket + "/documents")
                .header(HttpHeaders.AUTHORIZATION, a.bearer(a.manager.subject()))
                .multipart().file(new MockMultipartFile("file", name, type, content))
                .param("category", category).exchange());
    }

    private void archive(boolean archive) {
        int version = JsonPath.read(body(a.get(a.manager, "/api/v1/properties/" + a.propertyId)), "$.version");
        assertThat(a.post(a.manager, "/api/v1/properties/" + a.propertyId + (archive ? "/archive" : "/restore"),
                "{\"version\": %d}".formatted(version))).hasStatusOk();
    }

    private static void assertArchived(MvcTestResult result) {
        assertThat(result).hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code")
                .isEqualTo("PROPERTY_ARCHIVED");
    }

    private long bill(PortalFixture f) {
        var owner = database.asOwner();
        long costType = owner.select(COST_TYPE.ID).from(COST_TYPE).where(COST_TYPE.TENANT_ID.eq(f.tenant))
                .limit(1).fetchSingle(COST_TYPE.ID);
        return owner.insertInto(BILL)
                .set(BILL.TENANT_ID, f.tenant)
                .set(BILL.PROPERTY_ID, f.propertyId)
                .set(BILL.COST_TYPE_ID, costType)
                .set(BILL.INVOICE_NUMBER, "R-1")
                .set(BILL.INVOICE_DATE, LocalDate.of(2026, 10, 21))
                .set(BILL.GROSS_AMOUNT, new BigDecimal("2480.00"))
                .set(BILL.APPORTIONABLE_AMOUNT, BigDecimal.ZERO)
                .returning(BILL.ID).fetchSingle(BILL.ID);
    }

    private static byte[] jpeg() {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(new BufferedImage(40, 30, BufferedImage.TYPE_INT_RGB), "jpeg", out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
