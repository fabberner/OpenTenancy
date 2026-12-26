package org.opentenancy.organization;

import static org.opentenancy.jooq.Tables.INVITATION;
import static org.opentenancy.jooq.Tables.OUTGOING_EMAIL;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.UnsupportedEncodingException;
import java.time.OffsetDateTime;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** User administration, invitations and responsible users of properties (requirement 022, decisions 72-74). */
@IntegrationTest
class TeamIntegrationTest {

    private static final Pattern LINK = Pattern.compile("/invitation\\?token=([A-Za-z0-9_-]+)");

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private long tenant;
    private TestUser admin;
    private TestUser manager;

    @BeforeEach
    void organizationWithAdministrator() {
        tenant = database.createOrganization("Team " + UUID.randomUUID());
        admin = database.createUser(tenant, "ADMIN");
        manager = database.createUser(tenant, "MANAGER");
    }

    @Test
    void administratorsSeeUsersWithEmailRolesAndStatus() {
        assertThat(mvc.get().uri("/api/v1/me").header(HttpHeaders.AUTHORIZATION,
                "Bearer " + tokens.forSubject(manager.subject(), "Mia Manager", "mia@example.com")).exchange())
                .hasStatusOk().bodyJson().extractingPath("$.permissions").asArray()
                .contains("LEASE_APPROVE", "TEMPLATE_WRITE").doesNotContain("USER_ADMIN");

        assertThat(get(admin, "/api/v1/user-accounts")).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.length()").isEqualTo(2);
            json.assertThat().extractingPath("$[0].displayName").isEqualTo("Mia Manager");
            json.assertThat().extractingPath("$[0].email").isEqualTo("mia@example.com");
            json.assertThat().extractingPath("$[0].roles").asArray().containsExactly("MANAGER");
            json.assertThat().extractingPath("$[0].status").isEqualTo("ACTIVE");
            json.assertThat().extractingPath("$[0].lastLoginAt").isNotNull();
        });
        assertThat(get(manager, "/api/v1/user-accounts")).hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    void rolesChangeAndTheLastAdministratorStays() {
        assertThat(put(admin, "/api/v1/user-accounts/" + manager.userId() + "/roles",
                "{\"roles\": [\"CLERK\", \"ACCOUNTANT\"], \"version\": 0}")).hasStatusOk().bodyJson()
                .extractingPath("$.roles").asArray().containsExactlyInAnyOrder("CLERK", "ACCOUNTANT");
        // The clerk prepares but does not approve; as accountant the user may approve dunning notices.
        assertThat(get(manager, "/api/v1/me")).bodyJson().extractingPath("$.permissions").asArray()
                .contains("MASTER_DATA_WRITE", "ACCOUNTING_APPROVE").doesNotContain("LEASE_APPROVE");
        assertThat(put(admin, "/api/v1/user-accounts/" + manager.userId() + "/roles",
                "{\"roles\": [\"CLERK\"], \"version\": 0}")).hasStatus(HttpStatus.CONFLICT);
        assertThat(put(admin, "/api/v1/user-accounts/" + manager.userId() + "/roles",
                "{\"roles\": [], \"version\": 1}")).hasStatus(HttpStatus.BAD_REQUEST);

        assertThat(put(admin, "/api/v1/user-accounts/" + admin.userId() + "/roles",
                "{\"roles\": [\"MANAGER\"], \"version\": 0}")).hasStatus(HttpStatus.CONFLICT).bodyJson()
                .extractingPath("$.code").isEqualTo("LAST_ADMIN");
        assertThat(post(admin, "/api/v1/user-accounts/" + admin.userId() + "/deactivation", "{\"version\": 0}"))
                .hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code")
                .isEqualTo("CANNOT_DEACTIVATE_SELF");
    }

    @Test
    void deactivatedUsersLoseAccessAtOnceAndCanBeReactivated() {
        assertThat(get(manager, "/api/v1/properties")).hasStatusOk();

        assertThat(post(admin, "/api/v1/user-accounts/" + manager.userId() + "/deactivation", "{\"version\": 0}"))
                .hasStatusOk().bodyJson().extractingPath("$.status").isEqualTo("DEACTIVATED");
        assertThat(get(manager, "/api/v1/me")).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(get(admin, "/api/v1/users")).bodyJson().satisfies(json ->
                json.assertThat().extractingPath("$[?(@.id == %d)].active".formatted(manager.userId())).asArray()
                        .containsExactly(false));

        assertThat(post(admin, "/api/v1/user-accounts/" + manager.userId() + "/reactivation", "{\"version\": 1}"))
                .hasStatusOk();
        assertThat(get(manager, "/api/v1/me")).hasStatusOk();
    }

    @Test
    void anInvitedColleagueJoinsWithTheInvitedRoles() {
        assertThat(post(admin, "/api/v1/invitations", "{\"email\": \"clara@example.com\", \"roles\": [\"CLERK\"]}"))
                .hasStatus(HttpStatus.CREATED);
        assertThat(post(admin, "/api/v1/invitations", "{\"email\": \"Clara@Example.com\", \"roles\": [\"CLERK\"]}"))
                .hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code").isEqualTo("USER_EXISTS");
        String token = tokenOfLastInvitationEmail();
        // Invitation emails are not part of the email list of letters.
        assertThat(get(admin, "/api/v1/emails")).bodyJson().extractingPath("$.totalItems").isEqualTo(0);

        String newcomer = UUID.randomUUID().toString();
        assertThat(mvc.get().uri("/api/v1/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.forSubject(newcomer)))
                .hasStatus(HttpStatus.FORBIDDEN);
        assertThat(postAs(newcomer, "/api/v1/invitations/lookup", tokenJson(token))).hasStatusOk().bodyJson()
                .extractingPath("$.roles").asArray().containsExactly("CLERK");
        // The link alone is not enough: the login must have the invited address.
        assertThat(postAs(newcomer, "/api/v1/invitations/acceptance", tokenJson(token)))
                .hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code").isEqualTo("INVITATION_OTHER_EMAIL");
        assertThat(accept(newcomer, "somebody@example.com", token)).hasStatus(HttpStatus.CONFLICT);
        assertThat(accept(newcomer, "Clara@example.com", token)).hasStatusOk();

        var me = assertThat(mvc.get().uri("/api/v1/me")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.forSubject(newcomer))).hasStatusOk().bodyJson();
        me.extractingPath("$.organizationId").isEqualTo((int) tenant);
        me.extractingPath("$.roles").asArray().containsExactly("CLERK");
        assertThat(get(admin, "/api/v1/invitations")).bodyJson().extractingPath("$.length()").isEqualTo(0);

        // The link works once; a member of an organization cannot accept another invitation.
        assertThat(postAs(UUID.randomUUID().toString(), "/api/v1/invitations/acceptance", tokenJson(token)))
                .hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code").isEqualTo("INVITATION_INVALID");
        post(admin, "/api/v1/invitations", "{\"email\": \"other@example.com\", \"roles\": [\"READONLY\"]}");
        assertThat(postAs(manager.subject(), "/api/v1/invitations/acceptance",
                tokenJson(tokenOfLastInvitationEmail()))).hasStatus(HttpStatus.CONFLICT).bodyJson()
                .extractingPath("$.code").isEqualTo("ALREADY_MEMBER");
    }

    @Test
    void withdrawnExpiredAndResentInvitations() {
        long id = id(post(admin, "/api/v1/invitations", "{\"email\": \"a@example.com\", \"roles\": [\"READONLY\"]}"));
        String first = tokenOfLastInvitationEmail();

        assertThat(post(admin, "/api/v1/invitations/" + id + "/resending", null)).hasStatusOk();
        String second = tokenOfLastInvitationEmail();
        assertThat(second).isNotEqualTo(first);
        assertThat(postAs(UUID.randomUUID().toString(), "/api/v1/invitations/lookup", tokenJson(first)))
                .hasStatus(HttpStatus.CONFLICT);

        database.asOwner().update(INVITATION).set(INVITATION.EXPIRES_AT, OffsetDateTime.now().minusMinutes(1))
                .where(INVITATION.ID.eq(id)).execute();
        assertThat(postAs(UUID.randomUUID().toString(), "/api/v1/invitations/acceptance", tokenJson(second)))
                .hasStatus(HttpStatus.CONFLICT);

        assertThat(post(admin, "/api/v1/invitations/" + id + "/withdrawal", null)).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(get(admin, "/api/v1/invitations")).bodyJson().extractingPath("$.length()").isEqualTo(0);
        assertThat(post(admin, "/api/v1/invitations/" + id + "/resending", null)).hasStatus(HttpStatus.CONFLICT);

        // Invitations of other organizations are invisible.
        TestUser otherAdmin = database.createUser(database.createOrganization("Other " + UUID.randomUUID()), "ADMIN");
        assertThat(post(otherAdmin, "/api/v1/invitations/" + id + "/withdrawal", null))
                .hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void propertiesHaveAResponsibleUser() {
        String property = """
                {"name": "%s", "address": {"street": "Lindenstraße", "houseNumber": "12", "zipCode": "10969",
                 "city": "Berlin"}, "responsibleUserId": %d}
                """;
        long mine = id(post(admin, "/api/v1/properties", property.formatted("Mine", manager.userId())));
        id(post(admin, "/api/v1/properties", property.formatted("Theirs", admin.userId())));

        assertThat(get(manager, "/api/v1/properties?responsibleUserId=" + manager.userId())).bodyJson()
                .satisfies(json -> {
                    json.assertThat().extractingPath("$.totalItems").isEqualTo(1);
                    json.assertThat().extractingPath("$.items[0].id").isEqualTo((int) mine);
                    json.assertThat().extractingPath("$.items[0].responsibleUserId").isEqualTo((int) manager.userId());
                });

        TestUser stranger = database.createUser(database.createOrganization("Other " + UUID.randomUUID()), "ADMIN");
        assertThat(post(admin, "/api/v1/properties", property.formatted("Wrong", stranger.userId())))
                .hasStatus(HttpStatus.BAD_REQUEST);
    }

    private String tokenOfLastInvitationEmail() {
        String text = database.asOwner().select(OUTGOING_EMAIL.TEXT).from(OUTGOING_EMAIL)
                .where(OUTGOING_EMAIL.TENANT_ID.eq(tenant), OUTGOING_EMAIL.SOURCE.eq("INVITATION"))
                .orderBy(OUTGOING_EMAIL.ID.desc()).limit(1).fetchSingle(OUTGOING_EMAIL.TEXT);
        Matcher matcher = LINK.matcher(text);
        assertThat(matcher.find()).as("invitation link in the email").isTrue();
        return matcher.group(1);
    }

    private MvcTestResult accept(String subject, String email, String token) {
        return mvc.post().uri("/api/v1/invitations/acceptance")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.forSubject(subject, "New Colleague", email))
                .contentType(MediaType.APPLICATION_JSON).content(tokenJson(token)).exchange();
    }

    private static String tokenJson(String token) {
        return "{\"token\": \"" + token + "\"}";
    }

    private MvcTestResult get(TestUser user, String uri) {
        return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.forSubject(user.subject()))
                .exchange();
    }

    private MvcTestResult post(TestUser user, String uri, String json) {
        return postAs(user.subject(), uri, json);
    }

    private MvcTestResult postAs(String subject, String uri, String json) {
        var request = mvc.post().uri(uri).header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.forSubject(subject));
        if (json != null) {
            request = request.contentType(MediaType.APPLICATION_JSON).content(json);
        }
        return request.exchange();
    }

    private MvcTestResult put(TestUser user, String uri, String json) {
        return mvc.put().uri(uri).header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.forSubject(user.subject()))
                .contentType(MediaType.APPLICATION_JSON).content(json).exchange();
    }

    private static long id(MvcTestResult result) {
        assertThat(result).hasStatus(HttpStatus.CREATED);
        try {
            return ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.id")).longValue();
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }
}
