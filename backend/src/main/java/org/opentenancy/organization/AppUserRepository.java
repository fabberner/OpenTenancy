package org.opentenancy.organization;

import static org.opentenancy.jooq.Tables.APP_USER;
import static org.opentenancy.jooq.Tables.ORGANIZATION;
import static org.opentenancy.jooq.Tables.RESOLVE_APP_USER;
import static org.opentenancy.jooq.Tables.USER_ROLE;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.tour.TourState;
import org.jooq.DSLContext;
import org.jooq.Record1;
import org.jooq.Record2;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

@Repository
class AppUserRepository {

    /** Application user ID and tenant for a Keycloak subject. */
    record UserTenant(long userId, long tenantId) {
    }

    /** Status of a login in its organization (decision 73). */
    enum UserStatus {
        ACTIVE,
        DEACTIVATED
    }

    private final DSLContext dsl;

    AppUserRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    /** Works without tenant context (SECURITY DEFINER function, see changeset 0003). */
    Optional<UserTenant> resolve(String subject) {
        return dsl.selectFrom(RESOLVE_APP_USER(subject))
                .fetchOptional(r -> new UserTenant(r.getUserId(), r.getTenantId()));
    }

    /** Roles of an active user; none for a deactivated one. Requires the user's tenant to be bound. */
    Set<Role> findActiveRoles(long userId) {
        Set<Role> roles = EnumSet.noneOf(Role.class);
        dsl.select(USER_ROLE.ROLE)
                .from(USER_ROLE)
                .join(APP_USER).on(APP_USER.ID.eq(USER_ROLE.USER_ID))
                .where(USER_ROLE.USER_ID.eq(userId), APP_USER.STATUS.eq(UserStatus.ACTIVE.name()))
                .fetch(USER_ROLE.ROLE)
                .forEach(role -> roles.add(Role.valueOf(role)));
        return roles;
    }

    /** A user of the organization with the name from the identity provider (personal data). */
    record UserName(long userId, String displayName, boolean active) {

        @Override
        public String toString() {
            return "UserName[userId=" + userId + ", redacted]";
        }
    }

    /** The UI language the user chose (requirement 087); null: the language of the organization. */
    String language(long userId) {
        return dsl.select(APP_USER.LANGUAGE).from(APP_USER).where(APP_USER.ID.eq(userId))
                .fetchOptional(Record1::value1).orElse(null);
    }

    /** Stores the UI language of the user; the audit fields are kept by the trigger. */
    void setLanguage(long userId, String language) {
        dsl.update(APP_USER).set(APP_USER.LANGUAGE, language).where(APP_USER.ID.eq(userId)).execute();
    }

    /** The state of the interactive tour (requirement 052). */
    TourState tour(long userId) {
        return dsl.select(APP_USER.TOUR_SEEN_AT, APP_USER.TOUR_POSTPONED).from(APP_USER)
                .where(APP_USER.ID.eq(userId)).fetchOptional()
                .map(r -> TourState.of(r.value1() == null ? null : r.value1().toInstant(), r.value2()))
                .orElse(TourState.NEW);
    }

    /** Where the user ended the tour, to continue there (requirement 140); empty when finished or not started. */
    String tourProgress(long userId) {
        return dsl.select(APP_USER.TOUR_PROGRESS).from(APP_USER).where(APP_USER.ID.eq(userId))
                .fetchOptional(APP_USER.TOUR_PROGRESS).orElse(null);
    }

    void setTour(long userId, TourState state, String progress, Instant now) {
        dsl.update(APP_USER)
                .set(APP_USER.TOUR_SEEN_AT, state == TourState.SEEN ? now.atOffset(ZoneOffset.UTC) : null)
                .set(APP_USER.TOUR_POSTPONED, state == TourState.POSTPONED)
                .set(APP_USER.TOUR_PROGRESS, progress)
                .where(APP_USER.ID.eq(userId))
                .execute();
    }

    /**
     * Takes over name and email from the identity provider and records the login; writes only if something changed or
     * the last login is older than an hour, so opening the app does not create a new version every time.
     */
    void recordLogin(long userId, String displayName, String email, Instant now) {
        OffsetDateTime at = now.atOffset(ZoneOffset.UTC);
        dsl.update(APP_USER)
                .set(APP_USER.DISPLAY_NAME, DSL.coalesce(DSL.val(displayName), APP_USER.DISPLAY_NAME))
                .set(APP_USER.EMAIL, DSL.coalesce(DSL.val(email), APP_USER.EMAIL))
                .set(APP_USER.LAST_LOGIN_AT, at)
                .where(APP_USER.ID.eq(userId))
                .and(DSL.val(displayName).isNotNull().and(APP_USER.DISPLAY_NAME.isDistinctFrom(displayName))
                        .or(DSL.val(email).isNotNull().and(APP_USER.EMAIL.isDistinctFrom(email)))
                        .or(APP_USER.LAST_LOGIN_AT.isNull())
                        .or(APP_USER.LAST_LOGIN_AT.lt(at.minusHours(1))))
                .execute();
    }

    /** Users of the bound organization, by name. */
    List<UserName> findAll() {
        return dsl.select(APP_USER.ID, APP_USER.DISPLAY_NAME, APP_USER.STATUS).from(APP_USER)
                .orderBy(DSL.lower(APP_USER.DISPLAY_NAME).asc().nullsLast(), APP_USER.ID)
                .fetch(r -> new UserName(r.value1(), r.value2(), UserStatus.ACTIVE.name().equals(r.value3())));
    }

    /** A user with everything the administrator sees (personal data: name and email). */
    record UserAccount(long id, String displayName, String email, UserStatus status, Set<Role> roles,
            Instant lastLoginAt, String language, int version) {

        @Override
        public String toString() {
            return "UserAccount[id=" + id + ", status=" + status + ", roles=" + roles + ", redacted]";
        }
    }

    List<UserAccount> findAccounts() {
        Map<Long, Set<Role>> roles = rolesByUser(null);
        return dsl.selectFrom(APP_USER)
                .orderBy(DSL.lower(APP_USER.DISPLAY_NAME).asc().nullsLast(), APP_USER.ID)
                .fetch(r -> new UserAccount(r.getId(), r.getDisplayName(), r.getEmail(),
                        UserStatus.valueOf(r.getStatus()), roles.getOrDefault(r.getId(), Set.of()),
                        r.getLastLoginAt() == null ? null : r.getLastLoginAt().toInstant(), r.getLanguage(),
                        r.getVersion()));
    }

    Optional<UserAccount> findAccount(long userId) {
        Map<Long, Set<Role>> roles = rolesByUser(userId);
        return dsl.selectFrom(APP_USER).where(APP_USER.ID.eq(userId))
                .fetchOptional(r -> new UserAccount(r.getId(), r.getDisplayName(), r.getEmail(),
                        UserStatus.valueOf(r.getStatus()), roles.getOrDefault(r.getId(), Set.of()),
                        r.getLastLoginAt() == null ? null : r.getLastLoginAt().toInstant(), r.getLanguage(),
                        r.getVersion()));
    }

    private Map<Long, Set<Role>> rolesByUser(Long userId) {
        return dsl.select(USER_ROLE.USER_ID, USER_ROLE.ROLE).from(USER_ROLE)
                .where(userId == null ? DSL.noCondition() : USER_ROLE.USER_ID.eq(userId))
                .fetch()
                .stream()
                .collect(Collectors.groupingBy(Record2::value1,
                        Collectors.mapping(r -> Role.valueOf(r.value2()),
                                Collectors.toCollection(() -> EnumSet.noneOf(Role.class)))));
    }

    /** Whether a user of the bound organization has this email address (case-insensitive). */
    boolean existsWithEmail(String email) {
        return dsl.fetchExists(APP_USER, DSL.lower(APP_USER.EMAIL).eq(email.toLowerCase()));
    }

    /**
     * Serializes changes of roles and status within the organization, so two administrators cannot remove each
     * other's administrator role at the same time.
     */
    void lockOrganization() {
        dsl.select(ORGANIZATION.ID).from(ORGANIZATION).forNoKeyUpdate().fetch();
    }

    /** Active administrators other than {@code userId}. */
    int countOtherActiveAdmins(long userId) {
        return dsl.fetchCount(DSL.selectOne().from(USER_ROLE).join(APP_USER).on(APP_USER.ID.eq(USER_ROLE.USER_ID))
                .where(USER_ROLE.ROLE.eq(Role.ADMIN.name()), APP_USER.STATUS.eq(UserStatus.ACTIVE.name()),
                        APP_USER.ID.ne(userId)));
    }

    /** Checks the version and marks the user as changed; throws if someone else changed it in between. */
    void touch(long userId, int version) {
        int updated = dsl.update(APP_USER).set(APP_USER.STATUS, APP_USER.STATUS)
                .where(APP_USER.ID.eq(userId), APP_USER.VERSION.eq(version)).execute();
        if (updated == 0) {
            throw new ConcurrentModificationException();
        }
    }

    void replaceRoles(long userId, Collection<Role> roles) {
        Set<String> wanted = roles.stream().map(Role::name).collect(Collectors.toSet());
        dsl.deleteFrom(USER_ROLE).where(USER_ROLE.USER_ID.eq(userId), USER_ROLE.ROLE.notIn(wanted)).execute();
        for (String role : wanted) {
            dsl.insertInto(USER_ROLE).set(USER_ROLE.USER_ID, userId).set(USER_ROLE.ROLE, role)
                    .onConflictDoNothing().execute();
        }
    }

    void setStatus(long userId, UserStatus status, int version) {
        int updated = dsl.update(APP_USER).set(APP_USER.STATUS, status.name())
                .where(APP_USER.ID.eq(userId), APP_USER.VERSION.eq(version)).execute();
        if (updated == 0) {
            throw new ConcurrentModificationException();
        }
    }

    /** Creates a user of the bound organization; returns its ID. */
    long insert(String subject, String displayName, String email) {
        return dsl.insertInto(APP_USER)
                .set(APP_USER.SUBJECT, subject)
                .set(APP_USER.DISPLAY_NAME, displayName)
                .set(APP_USER.EMAIL, email)
                .returning(APP_USER.ID)
                .fetchSingle(APP_USER.ID);
    }
}
