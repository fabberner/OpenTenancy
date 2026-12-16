package org.opentenancy.portal;

import static org.opentenancy.jooq.Tables.APP_USER;
import static org.opentenancy.jooq.Tables.PORTAL_ACCOUNT;
import static org.opentenancy.jooq.Tables.PORTAL_PICTURE;
import static org.opentenancy.jooq.Tables.USER_PICTURE;
import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import javax.imageio.ImageIO;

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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Profile pictures of staff and portal users (requirement 112, decisions 332-335, 342). */
@IntegrationTest
class ProfilePictureIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private PortalFixture a;
    private PortalFixture b;
    private TestUser admin;
    private TestUser accountant;

    @BeforeEach
    void setUp() {
        a = new PortalFixture(mvc, database, tokens);
        b = new PortalFixture(mvc, database, tokens);
        admin = database.createUser(a.tenant, "ADMIN");
        accountant = database.createUser(a.tenant, "ACCOUNTANT");
    }

    @Test
    void staffSetAPictureThatEveryColleagueSeesAsSquareJpeg() throws IOException {
        // A wide PNG; the square is cut at x = 100, side 200 and scaled to 256 x 256.
        MvcTestResult set = upload(a.manager.subject(), "/api/v1/me/picture?x=100&y=0&side=200", png(400, 200));
        assertThat(set).hasStatusOk().bodyJson().extractingPath("$.userId").isEqualTo((int) a.manager.userId());

        // The accountant has no PERSONAL_DATA_READ and sees the picture all the same (decision 332).
        assertThat(get(accountant.subject(), "/api/v1/users/pictures")).hasStatusOk().bodyJson()
                .extractingPath("$[0].userId").isEqualTo((int) a.manager.userId());
        MvcTestResult picture = get(accountant.subject(), "/api/v1/users/" + a.manager.userId() + "/picture");
        assertThat(picture).hasStatusOk().hasContentType("image/jpeg");
        assertThat(picture.getResponse().getHeader(HttpHeaders.CACHE_CONTROL)).contains("private");
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(
                picture.getResponse().getContentAsByteArray()));
        assertThat(image.getWidth()).isEqualTo(256);
        assertThat(image.getHeight()).isEqualTo(256);

        // Other organizations see nothing (row-level security).
        assertThat(get(b.manager.subject(), "/api/v1/users/pictures")).bodyJson().extractingPath("$").asArray()
                .isEmpty();
        assertThat(get(b.manager.subject(), "/api/v1/users/" + a.manager.userId() + "/picture"))
                .hasStatus(HttpStatus.NOT_FOUND);

        // The user removes their own picture.
        assertThat(delete(a.manager.subject(), "/api/v1/me/picture")).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(get(accountant.subject(), "/api/v1/users/" + a.manager.userId() + "/picture"))
                .hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void onlyAnAdminRemovesAnotherUsersPicture() {
        upload(a.manager.subject(), "/api/v1/me/picture", png(50, 50));

        assertThat(delete(accountant.subject(), "/api/v1/users/" + a.manager.userId() + "/picture"))
                .hasStatus(HttpStatus.FORBIDDEN);
        assertThat(delete(admin.subject(), "/api/v1/users/" + a.manager.userId() + "/picture"))
                .hasStatus(HttpStatus.NO_CONTENT);
        assertThat(database.asOwner().fetchCount(USER_PICTURE, USER_PICTURE.USER_ID.eq(a.manager.userId())))
                .isZero();
    }

    @Test
    void anythingButAnImageAndTooLargeFilesAreRejected() {
        assertThat(upload(a.manager.subject(), "/api/v1/me/picture", "%PDF-1.7".getBytes()))
                .hasStatus(HttpStatus.BAD_REQUEST).bodyJson().extractingPath("$.errors[0].code").isEqualTo("FileType");
        assertThat(upload(a.manager.subject(), "/api/v1/me/picture", new byte[5 * 1024 * 1024 + 1]))
                .hasStatus(HttpStatus.BAD_REQUEST).bodyJson().extractingPath("$.errors[0].code").isEqualTo("FileSize");
    }

    @Test
    void portalUsersSetTheirPictureAndStaffSeeItAtTheContact() {
        String jonas = a.portalLogin(a.jonas);
        assertThat(get(jonas, "/api/v1/portal/me/picture/version")).bodyJson().extractingPath("$.version").isNull();

        assertThat(upload(jonas, "/api/v1/portal/me/picture", png(120, 160))).hasStatusOk();
        assertThat(get(jonas, "/api/v1/portal/me/picture")).hasStatusOk().hasContentType("image/jpeg");
        assertThat(get(a.manager.subject(), "/api/v1/portal-pictures")).bodyJson()
                .extractingPath("$[0].contactId").isEqualTo((int) a.jonas);
        assertThat(get(accountant.subject(), "/api/v1/contacts/" + a.jonas + "/portal-picture")).hasStatusOk();
        assertThat(get(b.manager.subject(), "/api/v1/contacts/" + a.jonas + "/portal-picture"))
                .hasStatus(HttpStatus.NOT_FOUND);

        // Portal users see no staff pictures (decision 342), staff use no portal endpoints.
        assertThat(get(jonas, "/api/v1/users/pictures")).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(get(a.manager.subject(), "/api/v1/portal/me/picture")).hasStatus(HttpStatus.FORBIDDEN);

        // Deactivating the portal account deletes the picture (decision 334).
        database.asOwner().update(PORTAL_ACCOUNT).set(PORTAL_ACCOUNT.STATUS, "DEACTIVATED")
                .set(PORTAL_ACCOUNT.DEACTIVATED_AT, DSL.field("now()", PORTAL_ACCOUNT.DEACTIVATED_AT.getDataType()))
                .set(PORTAL_ACCOUNT.DEACTIVATION, "STAFF")
                .where(PORTAL_ACCOUNT.CONTACT_ID.eq(a.jonas)).execute();
        assertThat(database.asOwner().fetchCount(PORTAL_PICTURE)).isZero();
    }

    @Test
    void deactivatingAUserDeletesTheirPicture() {
        upload(a.manager.subject(), "/api/v1/me/picture", png(50, 50));

        database.asOwner().update(APP_USER).set(APP_USER.STATUS, "DEACTIVATED")
                .where(APP_USER.ID.eq(a.manager.userId())).execute();

        assertThat(database.asOwner().fetchCount(USER_PICTURE, USER_PICTURE.USER_ID.eq(a.manager.userId())))
                .isZero();
    }

    private MvcTestResult upload(String subject, String uri, byte[] content) {
        return mvc.put().uri(uri).header(HttpHeaders.AUTHORIZATION, a.bearer(subject)).multipart()
                .file(new MockMultipartFile("file", "picture.png", "image/png", content)).exchange();
    }

    private MvcTestResult get(String subject, String uri) {
        return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, a.bearer(subject)).exchange();
    }

    private MvcTestResult delete(String subject, String uri) {
        return mvc.delete().uri(uri).header(HttpHeaders.AUTHORIZATION, a.bearer(subject))
                .exchange();
    }

    private static byte[] png(int width, int height) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "png", out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
