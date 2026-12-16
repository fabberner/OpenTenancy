package org.opentenancy.portal;

import static org.opentenancy.jooq.Tables.APP_USER;
import static org.opentenancy.jooq.Tables.CONTACT;
import static org.opentenancy.jooq.Tables.ORGANIZATION;
import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;

import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * The UI language per staff user and per portal login (requirement 087, decision 261): stored in the backend, the
 * organization's language as default, the correspondence language of the contact as portal language. Which language
 * applies without a choice is decided by the frontend (the last one of the browser, otherwise the organization's).
 */
@IntegrationTest
class LanguageIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private PortalFixture f;

    @BeforeEach
    void createOrganization() {
        f = new PortalFixture(mvc, database, tokens);
    }

    @Test
    void staffUsersStoreTheirLanguageAndKnowTheOrganizationLanguage() {
        TestUser clerk = database.createUser(f.tenant, "CLERK");
        database.asOwner().update(ORGANIZATION).set(ORGANIZATION.LANGUAGE, "de")
                .where(ORGANIZATION.ID.eq(f.tenant)).execute();
        assertThat(f.get(f.manager, "/api/v1/me")).bodyJson().extractingPath("$.language").isNull();
        assertThat(f.get(f.manager, "/api/v1/me")).bodyJson().extractingPath("$.organizationLanguage")
                .isEqualTo("de");

        assertThat(put(f.manager.subject(), "/api/v1/me/language", "en")).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(f.get(f.manager, "/api/v1/me")).bodyJson().extractingPath("$.language").isEqualTo("en");
        assertThat(database.asOwner().select(APP_USER.LANGUAGE).from(APP_USER)
                .where(APP_USER.ID.eq(f.manager.userId())).fetchOne(APP_USER.LANGUAGE)).isEqualTo("en");
        // Other users have no choice of their own and follow the organization, also when it changes.
        assertThat(f.get(clerk, "/api/v1/me")).bodyJson().extractingPath("$.language").isNull();
        database.asOwner().update(ORGANIZATION).set(ORGANIZATION.LANGUAGE, "en")
                .where(ORGANIZATION.ID.eq(f.tenant)).execute();
        assertThat(f.get(clerk, "/api/v1/me")).bodyJson().extractingPath("$.organizationLanguage").isEqualTo("en");
    }

    @Test
    void administratorsSeeTheLanguageOfEachUser() {
        TestUser admin = database.createUser(f.tenant, "ADMIN");
        assertThat(put(f.manager.subject(), "/api/v1/me/language", "en")).hasStatus(HttpStatus.NO_CONTENT);

        assertThat(f.get(admin, "/api/v1/user-accounts")).bodyJson()
                .extractingPath("$[?(@.id == " + f.manager.userId() + ")].language").asArray().containsExactly("en");
        assertThat(f.get(admin, "/api/v1/user-accounts")).bodyJson()
                .extractingPath("$[?(@.id == " + admin.userId() + ")].language").asArray().containsExactly((Object) null);
    }

    @Test
    void onlyGermanAndEnglishAreAccepted() {
        assertThat(put(f.manager.subject(), "/api/v1/me/language", "fr")).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(f.put(f.manager, "/api/v1/me/language", "{}")).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(put(f.portalLogin(f.jonas), "/api/v1/portal/me/language", "it"))
                .hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void thePortalLanguageIsTheCorrespondenceLanguageOfTheContact() {
        String jonas = f.portalLogin(f.jonas);
        String mia = f.portalLogin(f.mia);
        database.asOwner().update(ORGANIZATION).set(ORGANIZATION.LANGUAGE, "de")
                .where(ORGANIZATION.ID.eq(f.tenant)).execute();
        assertThat(f.get(jonas, "/api/v1/portal/me")).bodyJson().extractingPath("$.language").isNull();
        assertThat(f.get(jonas, "/api/v1/portal/me")).bodyJson().extractingPath("$.organizationLanguage")
                .isEqualTo("de");

        assertThat(put(jonas, "/api/v1/portal/me/language", "en")).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(f.get(jonas, "/api/v1/portal/me")).bodyJson().extractingPath("$.language").isEqualTo("en");
        // The next letters and emails to Jonas are in English (requirement 057).
        assertThat(database.asOwner().select(CONTACT.CORRESPONDENCE_LANGUAGE).from(CONTACT)
                .where(CONTACT.ID.eq(f.jonas)).fetchOne(CONTACT.CORRESPONDENCE_LANGUAGE)).isEqualTo("en");
        // Isolation: Mia has no choice of her own; staff cannot use the portal endpoint.
        assertThat(f.get(mia, "/api/v1/portal/me")).bodyJson().extractingPath("$.language").isNull();
        assertThat(put(f.manager.subject(), "/api/v1/portal/me/language", "en")).hasStatus(HttpStatus.FORBIDDEN);
    }

    private MvcTestResult put(String subject, String uri, String language) {
        return mvc.put().uri(uri).header("Authorization", f.bearer(subject))
                .contentType(MediaType.APPLICATION_JSON)
                .content(("{\"language\": \"" + language + "\"}").getBytes(StandardCharsets.UTF_8)).exchange();
    }
}
