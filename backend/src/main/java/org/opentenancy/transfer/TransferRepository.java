package org.opentenancy.transfer;

import static org.opentenancy.jooq.Tables.APP_USER;
import static org.opentenancy.jooq.Tables.DATA_TRANSFER;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.jooq.DSLContext;
import org.jooq.JSONB;
import org.jooq.Record1;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.ObjectMapper;

/** Queued, running and finished exports and imports of the bound organization (requirement 155). */
@Repository
class TransferRepository {

    enum Kind {
        EXPORT,
        IMPORT,
        /** An export into the folder of the installation (requirement 206); {@code startedBy} is null for the job. */
        AUTOMATIC
    }

    enum Status {
        QUEUED,
        RUNNING,
        DONE,
        FAILED
    }

    record Transfer(long id, Kind kind, Status status, String storageKey, Long sizeBytes, Map<String, Integer> counts,
            String problem, Long startedBy, String startedByName, Instant createdAt, Instant finishedAt,
            Instant expiresAt, String fileName) {
    }

    private final DSLContext dsl;
    private final ObjectMapper json;

    TransferRepository(DSLContext dsl, ObjectMapper json) {
        this.dsl = dsl;
        this.json = json;
    }

    long insert(Kind kind, Long userId, String storageKey, Map<String, Integer> counts) {
        return dsl.insertInto(DATA_TRANSFER)
                .set(DATA_TRANSFER.KIND, kind.name())
                .set(DATA_TRANSFER.STATUS, Status.QUEUED.name())
                .set(DATA_TRANSFER.STARTED_BY, userId)
                .set(DATA_TRANSFER.STORAGE_KEY, storageKey)
                .set(DATA_TRANSFER.COUNTS, JSONB.valueOf(json.writeValueAsString(counts)))
                .returning(DATA_TRANSFER.ID).fetchSingle(DATA_TRANSFER.ID);
    }

    Optional<Transfer> find(long id) {
        return query().where(DATA_TRANSFER.ID.eq(id)).fetchOptional(this::toTransfer);
    }

    /** The newest transfers first. */
    List<Transfer> list(int limit) {
        return query().orderBy(DATA_TRANSFER.ID.desc()).limit(limit).fetch(this::toTransfer);
    }

    List<Long> queued() {
        return dsl.select(DATA_TRANSFER.ID).from(DATA_TRANSFER)
                .where(DATA_TRANSFER.STATUS.in(Status.QUEUED.name(), Status.RUNNING.name()))
                .orderBy(DATA_TRANSFER.ID).fetch(DATA_TRANSFER.ID);
    }

    /** Returns how often the transfer has been started, this time included. */
    int running(long id) {
        return dsl.update(DATA_TRANSFER).set(DATA_TRANSFER.STATUS, Status.RUNNING.name())
                .set(DATA_TRANSFER.ATTEMPTS, DATA_TRANSFER.ATTEMPTS.plus(1))
                .where(DATA_TRANSFER.ID.eq(id)).returning(DATA_TRANSFER.ATTEMPTS).fetchSingle(DATA_TRANSFER.ATTEMPTS);
    }

    void done(long id, String storageKey, Long sizeBytes, Map<String, Integer> counts, Instant at,
            Instant expiresAt) {
        dsl.update(DATA_TRANSFER).set(DATA_TRANSFER.STATUS, Status.DONE.name())
                .set(DATA_TRANSFER.STORAGE_KEY, storageKey)
                .set(DATA_TRANSFER.SIZE_BYTES, sizeBytes)
                .set(DATA_TRANSFER.COUNTS, JSONB.valueOf(json.writeValueAsString(counts)))
                .set(DATA_TRANSFER.FINISHED_AT, at.atOffset(ZoneOffset.UTC))
                .set(DATA_TRANSFER.EXPIRES_AT, expiresAt == null ? null : expiresAt.atOffset(ZoneOffset.UTC))
                .where(DATA_TRANSFER.ID.eq(id)).execute();
    }

    void failed(long id, String problem, Instant at) {
        dsl.update(DATA_TRANSFER).set(DATA_TRANSFER.STATUS, Status.FAILED.name())
                .set(DATA_TRANSFER.PROBLEM, problem)
                .set(DATA_TRANSFER.FINISHED_AT, at.atOffset(ZoneOffset.UTC))
                .where(DATA_TRANSFER.ID.eq(id)).execute();
    }

    /** An automatic export is in the folder. */
    void written(long id, String fileName, long sizeBytes, Map<String, Integer> counts, Instant at) {
        done(id, null, sizeBytes, counts, at, null);
        dsl.update(DATA_TRANSFER).set(DATA_TRANSFER.FILE_NAME, fileName).where(DATA_TRANSFER.ID.eq(id)).execute();
    }

    /** The newest automatic export, whatever became of it. */
    Optional<Transfer> lastAutomatic() {
        return query().where(DATA_TRANSFER.KIND.eq(Kind.AUTOMATIC.name())).orderBy(DATA_TRANSFER.ID.desc()).limit(1)
                .fetchOptional(this::toTransfer);
    }

    /** The automatic exports whose file is in the folder, the newest first. */
    List<Transfer> automaticFiles() {
        return query().where(DATA_TRANSFER.KIND.eq(Kind.AUTOMATIC.name()), DATA_TRANSFER.FILE_NAME.isNotNull())
                .orderBy(DATA_TRANSFER.ID.desc()).fetch(this::toTransfer);
    }

    void forgetFileName(long id) {
        dsl.update(DATA_TRANSFER).setNull(DATA_TRANSFER.FILE_NAME).where(DATA_TRANSFER.ID.eq(id)).execute();
    }

    /** Exports whose file has expired and still exists. */
    List<Transfer> expired(Instant now) {
        return query().where(DATA_TRANSFER.EXPIRES_AT.lt(now.atOffset(ZoneOffset.UTC)),
                DATA_TRANSFER.STORAGE_KEY.isNotNull()).fetch(this::toTransfer);
    }

    void forgetFile(long id) {
        dsl.update(DATA_TRANSFER).setNull(DATA_TRANSFER.STORAGE_KEY).where(DATA_TRANSFER.ID.eq(id)).execute();
    }

    /** The organizations, for the job (the narrow lookup of ADR-002). */
    List<Long> organizationIds() {
        return dsl.select(DSL.field("organization_ids", Long.class))
                .from(DSL.table("organization_ids()")).fetch(Record1::value1);
    }

    private org.jooq.SelectOnConditionStep<?> query() {
        return dsl.select(DATA_TRANSFER.asterisk(), APP_USER.DISPLAY_NAME).from(DATA_TRANSFER)
                .leftJoin(APP_USER).on(APP_USER.ID.eq(DATA_TRANSFER.STARTED_BY));
    }

    private Transfer toTransfer(org.jooq.Record r) {
        Map<String, Integer> counts = json.readValue(r.get(DATA_TRANSFER.COUNTS).data(),
                new tools.jackson.core.type.TypeReference<Map<String, Integer>>() { });
        return new Transfer(r.get(DATA_TRANSFER.ID), Kind.valueOf(r.get(DATA_TRANSFER.KIND)),
                Status.valueOf(r.get(DATA_TRANSFER.STATUS)), r.get(DATA_TRANSFER.STORAGE_KEY),
                r.get(DATA_TRANSFER.SIZE_BYTES), counts, r.get(DATA_TRANSFER.PROBLEM),
                r.get(DATA_TRANSFER.STARTED_BY), r.get(APP_USER.DISPLAY_NAME),
                instant(r.get(DATA_TRANSFER.CREATED_AT)), instant(r.get(DATA_TRANSFER.FINISHED_AT)),
                instant(r.get(DATA_TRANSFER.EXPIRES_AT)), r.get(DATA_TRANSFER.FILE_NAME));
    }

    private static Instant instant(OffsetDateTime value) {
        return value == null ? null : value.toInstant();
    }
}
