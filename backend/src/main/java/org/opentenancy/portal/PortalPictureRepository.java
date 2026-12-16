package org.opentenancy.portal;

import static org.opentenancy.jooq.Tables.PORTAL_ACCOUNT;
import static org.opentenancy.jooq.Tables.PORTAL_PICTURE;

import java.util.List;
import java.util.Optional;

import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;

/** Profile pictures of portal accounts (requirement 112); row-level security keeps them in the organization. */
@Repository
class PortalPictureRepository {

    /** The contact of a portal account with a picture; the version changes with every new picture. */
    record PictureVersion(long contactId, int version) {
    }

    /** The JPEG and its version. */
    record Picture(byte[] content, int version) {

        @Override
        public String toString() {
            return "Picture[version=" + version + ", " + content.length + " bytes]";
        }
    }

    private final DSLContext dsl;

    PortalPictureRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    int save(long portalAccountId, byte[] content) {
        return dsl.insertInto(PORTAL_PICTURE)
                .set(PORTAL_PICTURE.PORTAL_ACCOUNT_ID, portalAccountId)
                .set(PORTAL_PICTURE.CONTENT, content)
                .onConflict(PORTAL_PICTURE.PORTAL_ACCOUNT_ID).doUpdate()
                .set(PORTAL_PICTURE.CONTENT, content)
                .returning(PORTAL_PICTURE.VERSION)
                .fetchOne(PORTAL_PICTURE.VERSION);
    }

    void delete(long portalAccountId) {
        dsl.deleteFrom(PORTAL_PICTURE).where(PORTAL_PICTURE.PORTAL_ACCOUNT_ID.eq(portalAccountId)).execute();
    }

    Optional<Picture> ofAccount(long portalAccountId) {
        return dsl.select(PORTAL_PICTURE.CONTENT, PORTAL_PICTURE.VERSION).from(PORTAL_PICTURE)
                .where(PORTAL_PICTURE.PORTAL_ACCOUNT_ID.eq(portalAccountId))
                .fetchOptional(r -> new Picture(r.value1(), r.value2()));
    }

    /** The picture of the portal account of a contact (one account per contact and organization). */
    Optional<Picture> ofContact(long contactId) {
        return dsl.select(PORTAL_PICTURE.CONTENT, PORTAL_PICTURE.VERSION).from(PORTAL_PICTURE)
                .join(PORTAL_ACCOUNT).on(PORTAL_ACCOUNT.ID.eq(PORTAL_PICTURE.PORTAL_ACCOUNT_ID))
                .where(PORTAL_ACCOUNT.CONTACT_ID.eq(contactId))
                .fetchOptional(r -> new Picture(r.value1(), r.value2()));
    }

    /** The contacts whose portal account has a picture. */
    List<PictureVersion> versions() {
        return dsl.select(PORTAL_ACCOUNT.CONTACT_ID, PORTAL_PICTURE.VERSION).from(PORTAL_PICTURE)
                .join(PORTAL_ACCOUNT).on(PORTAL_ACCOUNT.ID.eq(PORTAL_PICTURE.PORTAL_ACCOUNT_ID))
                .orderBy(PORTAL_ACCOUNT.CONTACT_ID)
                .fetch(r -> new PictureVersion(r.value1(), r.value2()));
    }
}
