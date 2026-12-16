package org.opentenancy.organization;

import static org.opentenancy.jooq.Tables.APP_USER;
import static org.opentenancy.jooq.Tables.USER_PICTURE;

import java.util.List;
import java.util.Optional;

import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;

/**
 * Profile pictures of staff users (requirement 112); row-level security keeps them in the organization. Audit fields
 * and version are maintained by the database trigger (ADR-013).
 */
@Repository
class UserPictureRepository {

    /** A user with a picture; the version changes with every new picture (for caching). */
    record PictureVersion(long userId, int version) {
    }

    private final DSLContext dsl;

    UserPictureRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    /** Stores or replaces the picture; returns its version. */
    int save(long userId, byte[] content) {
        return dsl.insertInto(USER_PICTURE)
                .set(USER_PICTURE.USER_ID, userId)
                .set(USER_PICTURE.CONTENT, content)
                .onConflict(USER_PICTURE.USER_ID).doUpdate()
                .set(USER_PICTURE.CONTENT, content)
                .returning(USER_PICTURE.VERSION)
                .fetchOne(USER_PICTURE.VERSION);
    }

    boolean delete(long userId) {
        return dsl.deleteFrom(USER_PICTURE).where(USER_PICTURE.USER_ID.eq(userId)).execute() > 0;
    }

    Optional<Picture> find(long userId) {
        return dsl.select(USER_PICTURE.CONTENT, USER_PICTURE.VERSION).from(USER_PICTURE)
                .where(USER_PICTURE.USER_ID.eq(userId))
                .fetchOptional(r -> new Picture(r.value1(), r.value2()));
    }

    /** The users of the organization that have a picture. */
    List<PictureVersion> versions() {
        return dsl.select(USER_PICTURE.USER_ID, USER_PICTURE.VERSION).from(USER_PICTURE)
                .orderBy(USER_PICTURE.USER_ID)
                .fetch(r -> new PictureVersion(r.value1(), r.value2()));
    }

    boolean userExists(long userId) {
        return dsl.fetchExists(APP_USER, APP_USER.ID.eq(userId));
    }

    /** The JPEG and its version. */
    record Picture(byte[] content, int version) {

        @Override
        public String toString() {
            return "Picture[version=" + version + ", " + content.length + " bytes]";
        }
    }
}
