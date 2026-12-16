package org.opentenancy.shared.bulk;

import static org.opentenancy.jooq.Tables.APP_USER;
import static org.opentenancy.jooq.Tables.BULK_RUN;
import static org.opentenancy.jooq.Tables.BULK_RUN_ITEM;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.JSONB;
import org.jooq.Record;
import org.jooq.Record1;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/** Bulk runs and their items (requirement 026). */
@Repository
class BulkRunRepository {

    private static final TypeReference<Map<String, String>> MAP = new TypeReference<>() {
    };

    enum RunStatus {
        PREVIEW,
        QUEUED,
        RUNNING,
        DONE,
        STOPPED,
        FAILED
    }

    enum ItemStatus {
        PENDING,
        DONE,
        SKIPPED,
        FAILED
    }

    record Counts(int total, int pending, int done, int skipped, int failed) {
    }

    /** Letters written by the done items, per language (requirement 217, L55). */
    record Letters(int de, int en) {
    }

    record Run(long id, BulkKind kind, Map<String, String> parameters, RunStatus status, Long startedBy,
            String startedByName, Instant startedAt, Instant finishedAt, Instant createdAt, Counts counts,
            Letters letters, int version) {

        @Override
        public String toString() {
            return "Run[id=" + id + ", kind=" + kind + ", status=" + status + "]";
        }
    }

    record Item(long id, long runId, int position, BulkTarget targetType, long targetId, String label,
            ItemStatus status, String resultCode, Long resultId, Map<String, String> details, int version) {
    }

    record NewItem(BulkTarget targetType, long targetId, String label, ItemStatus status, String resultCode,
            Map<String, String> details) {
    }

    private static final Field<Integer> TOTAL = count(null).as("total");
    private static final Field<Integer> PENDING = count(ItemStatus.PENDING).as("pending");
    private static final Field<Integer> DONE = count(ItemStatus.DONE).as("done");
    private static final Field<Integer> SKIPPED = count(ItemStatus.SKIPPED).as("skipped");
    private static final Field<Integer> FAILED = count(ItemStatus.FAILED).as("failed");
    private static final Field<Integer> LETTERS_DE = letters(BulkOutcome.LETTERS_DE).as("letters_de");
    private static final Field<Integer> LETTERS_EN = letters(BulkOutcome.LETTERS_EN).as("letters_en");

    private final DSLContext dsl;
    private final ObjectMapper json;

    BulkRunRepository(DSLContext dsl, ObjectMapper json) {
        this.dsl = dsl;
        this.json = json;
    }

    long insertRun(BulkKind kind, Map<String, String> parameters, List<NewItem> items) {
        long id = dsl.insertInto(BULK_RUN)
                .set(BULK_RUN.KIND, kind.name())
                .set(BULK_RUN.PARAMETERS, jsonb(parameters))
                .returning(BULK_RUN.ID).fetchSingle(BULK_RUN.ID);
        var insert = dsl.insertInto(BULK_RUN_ITEM, BULK_RUN_ITEM.RUN_ID, BULK_RUN_ITEM.POSITION,
                BULK_RUN_ITEM.TARGET_TYPE, BULK_RUN_ITEM.TARGET_ID, BULK_RUN_ITEM.LABEL, BULK_RUN_ITEM.STATUS,
                BULK_RUN_ITEM.RESULT_CODE, BULK_RUN_ITEM.DETAILS);
        int position = 0;
        for (NewItem item : items) {
            insert = insert.values(id, position++, item.targetType().name(), item.targetId(), item.label(),
                    item.status().name(), item.resultCode(), jsonb(item.details()));
        }
        if (!items.isEmpty()) {
            insert.execute();
        }
        return id;
    }

    Optional<Run> find(long id) {
        return select().where(BULK_RUN.ID.eq(id)).fetchOptional(this::toRun);
    }

    /** Locks the run against concurrent changes of its status. */
    Optional<RunStatus> lock(long id) {
        return dsl.select(BULK_RUN.STATUS).from(BULK_RUN).where(BULK_RUN.ID.eq(id)).forUpdate()
                .fetchOptional(r -> RunStatus.valueOf(r.value1()));
    }

    /** All runs except unconfirmed previews, newest first. */
    PageResponse<Run> list(BulkKind kind, PageQuery query) {
        List<Condition> where = new ArrayList<>();
        where.add(BULK_RUN.STATUS.ne(RunStatus.PREVIEW.name()));
        if (kind != null) {
            where.add(BULK_RUN.KIND.eq(kind.name()));
        }
        List<Run> items = select().where(where).orderBy(BULK_RUN.ID.desc())
                .limit(query.size()).offset(query.offset()).fetch(this::toRun);
        return PageResponse.of(items, query, dsl.fetchCount(BULK_RUN, where));
    }

    PageResponse<Item> items(long runId, ItemStatus status, PageQuery query) {
        List<Condition> where = new ArrayList<>();
        where.add(BULK_RUN_ITEM.RUN_ID.eq(runId));
        if (status != null) {
            where.add(BULK_RUN_ITEM.STATUS.eq(status.name()));
        }
        List<Item> items = dsl.selectFrom(BULK_RUN_ITEM).where(where).orderBy(BULK_RUN_ITEM.POSITION)
                .limit(query.size()).offset(query.offset()).fetch(this::toItem);
        return PageResponse.of(items, query, dsl.fetchCount(BULK_RUN_ITEM, where));
    }

    Optional<Item> item(long runId, long itemId) {
        return dsl.selectFrom(BULK_RUN_ITEM).where(BULK_RUN_ITEM.RUN_ID.eq(runId), BULK_RUN_ITEM.ID.eq(itemId))
                .fetchOptional(this::toItem);
    }

    /**
     * Claims the next pending item of the run while it is running: the row stays locked until the transaction ends,
     * and other workers skip it.
     */
    Optional<Item> claimNext(long runId) {
        return dsl.selectFrom(BULK_RUN_ITEM)
                .where(BULK_RUN_ITEM.RUN_ID.eq(runId), BULK_RUN_ITEM.STATUS.eq(ItemStatus.PENDING.name()),
                        DSL.exists(DSL.selectOne().from(BULK_RUN).where(BULK_RUN.ID.eq(runId),
                                BULK_RUN.STATUS.eq(RunStatus.RUNNING.name()))))
                .orderBy(BULK_RUN_ITEM.POSITION).limit(1).forUpdate().skipLocked().fetchOptional(this::toItem);
    }

    /** Pending items, including those another worker is processing right now. */
    boolean hasPending(long runId) {
        return dsl.fetchExists(BULK_RUN_ITEM, BULK_RUN_ITEM.RUN_ID.eq(runId),
                BULK_RUN_ITEM.STATUS.eq(ItemStatus.PENDING.name()));
    }

    /** Result IDs of the done items in their order, e.g. the written letters. */
    List<Long> resultIds(long runId) {
        return dsl.select(BULK_RUN_ITEM.RESULT_ID).from(BULK_RUN_ITEM)
                .where(BULK_RUN_ITEM.RUN_ID.eq(runId), BULK_RUN_ITEM.STATUS.eq(ItemStatus.DONE.name()),
                        BULK_RUN_ITEM.RESULT_ID.isNotNull())
                .orderBy(BULK_RUN_ITEM.POSITION).fetch(BULK_RUN_ITEM.RESULT_ID);
    }

    /** All organizations; a SECURITY DEFINER function, since the job has no tenant yet. */
    List<Long> organizationIds() {
        return dsl.select(DSL.field("organization_ids", Long.class))
                .from(DSL.table("organization_ids()")).fetch(Record1::value1);
    }

    /** Queued and running runs of the current organization, oldest first. */
    List<Long> runnable() {
        return dsl.select(BULK_RUN.ID).from(BULK_RUN)
                .where(BULK_RUN.STATUS.in(RunStatus.QUEUED.name(), RunStatus.RUNNING.name()))
                .orderBy(BULK_RUN.ID).fetch(BULK_RUN.ID);
    }

    void updateItem(long itemId, ItemStatus status, String resultCode, Long resultId, Map<String, String> details) {
        dsl.update(BULK_RUN_ITEM)
                .set(BULK_RUN_ITEM.STATUS, status.name())
                .set(BULK_RUN_ITEM.RESULT_CODE, resultCode)
                .set(BULK_RUN_ITEM.RESULT_ID, resultId)
                .set(BULK_RUN_ITEM.DETAILS, jsonb(details))
                .where(BULK_RUN_ITEM.ID.eq(itemId)).execute();
    }

    /** Marks a pending item failed (after its transaction was rolled back). */
    void fail(long itemId, String resultCode, Map<String, String> details) {
        dsl.update(BULK_RUN_ITEM)
                .set(BULK_RUN_ITEM.STATUS, ItemStatus.FAILED.name())
                .set(BULK_RUN_ITEM.RESULT_CODE, resultCode)
                .set(BULK_RUN_ITEM.DETAILS, jsonb(details))
                .where(BULK_RUN_ITEM.ID.eq(itemId), BULK_RUN_ITEM.STATUS.eq(ItemStatus.PENDING.name()))
                .execute();
    }

    /** Marks all pending items of the run failed, e.g. when a broken template stops the run (requirement 217). */
    void failPending(long runId, String resultCode) {
        dsl.update(BULK_RUN_ITEM)
                .set(BULK_RUN_ITEM.STATUS, ItemStatus.FAILED.name())
                .set(BULK_RUN_ITEM.RESULT_CODE, resultCode)
                .where(BULK_RUN_ITEM.RUN_ID.eq(runId), BULK_RUN_ITEM.STATUS.eq(ItemStatus.PENDING.name()))
                .execute();
    }

    /** Sets the item back to pending for a retry; false if it did not fail. */
    boolean resetFailed(long itemId) {
        return dsl.update(BULK_RUN_ITEM)
                .set(BULK_RUN_ITEM.STATUS, ItemStatus.PENDING.name())
                .set(BULK_RUN_ITEM.RESULT_CODE, (String) null)
                .where(BULK_RUN_ITEM.ID.eq(itemId), BULK_RUN_ITEM.STATUS.eq(ItemStatus.FAILED.name()))
                .execute() == 1;
    }

    /** Queues the run; the first start records the user and the time. */
    boolean queue(long id, int version, Collection<RunStatus> from, long userId, Instant now) {
        return dsl.update(BULK_RUN)
                .set(BULK_RUN.STATUS, RunStatus.QUEUED.name())
                .set(BULK_RUN.STARTED_BY, DSL.coalesce(BULK_RUN.STARTED_BY, DSL.val(userId)))
                .set(BULK_RUN.STARTED_AT, DSL.coalesce(BULK_RUN.STARTED_AT, DSL.val(utc(now))))
                .setNull(BULK_RUN.FINISHED_AT)
                .where(BULK_RUN.ID.eq(id), BULK_RUN.VERSION.eq(version),
                        BULK_RUN.STATUS.in(from.stream().map(Enum::name).toList()))
                .execute() == 1;
    }

    boolean setStatus(long id, Collection<RunStatus> from, RunStatus to, Instant finishedAt) {
        return dsl.update(BULK_RUN)
                .set(BULK_RUN.STATUS, to.name())
                .set(BULK_RUN.FINISHED_AT, finishedAt == null ? null : utc(finishedAt))
                .where(BULK_RUN.ID.eq(id), BULK_RUN.STATUS.in(from.stream().map(Enum::name).toList()))
                .execute() == 1;
    }

    /** Previews that were never started are removed after a while. */
    int deletePreviewsBefore(Instant before) {
        return dsl.deleteFrom(BULK_RUN)
                .where(BULK_RUN.STATUS.eq(RunStatus.PREVIEW.name()), BULK_RUN.CREATED_AT.lt(utc(before)))
                .execute();
    }

    private org.jooq.SelectOnConditionStep<Record> select() {
        var counts = dsl.select(BULK_RUN_ITEM.RUN_ID, TOTAL, PENDING, DONE, SKIPPED, FAILED, LETTERS_DE, LETTERS_EN)
                .from(BULK_RUN_ITEM).groupBy(BULK_RUN_ITEM.RUN_ID).asTable("counts");
        return dsl.select(BULK_RUN.fields()).select(APP_USER.DISPLAY_NAME)
                .select(counts.field(TOTAL), counts.field(PENDING), counts.field(DONE), counts.field(SKIPPED),
                        counts.field(FAILED), counts.field(LETTERS_DE), counts.field(LETTERS_EN))
                .from(BULK_RUN)
                .leftJoin(APP_USER).on(APP_USER.ID.eq(BULK_RUN.STARTED_BY))
                .leftJoin(counts).on(counts.field(BULK_RUN_ITEM.RUN_ID).eq(BULK_RUN.ID));
    }

    /** The sum of a count in the details of the done items. */
    private static Field<Integer> letters(String key) {
        Field<Integer> value = DSL.field("({0} ->> {1})::int", Integer.class, BULK_RUN_ITEM.DETAILS, DSL.inline(key));
        return DSL.coalesce(DSL.sum(value).filterWhere(BULK_RUN_ITEM.STATUS.eq(ItemStatus.DONE.name())), DSL.zero())
                .cast(Integer.class);
    }

    private static Field<Integer> count(ItemStatus status) {
        return status == null ? DSL.count()
                : DSL.count().filterWhere(BULK_RUN_ITEM.STATUS.eq(status.name()));
    }

    private Run toRun(Record r) {
        Counts counts = new Counts(value(r, TOTAL), value(r, PENDING), value(r, DONE), value(r, SKIPPED),
                value(r, FAILED));
        return new Run(r.get(BULK_RUN.ID), BulkKind.valueOf(r.get(BULK_RUN.KIND)), map(r.get(BULK_RUN.PARAMETERS)),
                RunStatus.valueOf(r.get(BULK_RUN.STATUS)), r.get(BULK_RUN.STARTED_BY), r.get(APP_USER.DISPLAY_NAME),
                instant(r.get(BULK_RUN.STARTED_AT)), instant(r.get(BULK_RUN.FINISHED_AT)),
                instant(r.get(BULK_RUN.CREATED_AT)), counts, new Letters(value(r, LETTERS_DE), value(r, LETTERS_EN)),
                r.get(BULK_RUN.VERSION));
    }

    private static int value(Record r, Field<Integer> field) {
        Integer value = r.get(field.getName(), Integer.class);
        return value == null ? 0 : value;
    }

    private Item toItem(Record r) {
        return new Item(r.get(BULK_RUN_ITEM.ID), r.get(BULK_RUN_ITEM.RUN_ID), r.get(BULK_RUN_ITEM.POSITION),
                BulkTarget.valueOf(r.get(BULK_RUN_ITEM.TARGET_TYPE)), r.get(BULK_RUN_ITEM.TARGET_ID),
                r.get(BULK_RUN_ITEM.LABEL), ItemStatus.valueOf(r.get(BULK_RUN_ITEM.STATUS)),
                r.get(BULK_RUN_ITEM.RESULT_CODE), r.get(BULK_RUN_ITEM.RESULT_ID), map(r.get(BULK_RUN_ITEM.DETAILS)),
                r.get(BULK_RUN_ITEM.VERSION));
    }

    private JSONB jsonb(Map<String, String> values) {
        return JSONB.valueOf(json.writeValueAsString(values == null ? Map.of() : values));
    }

    private Map<String, String> map(JSONB value) {
        return value == null ? Map.of() : json.readValue(value.data(), MAP);
    }

    private static Instant instant(OffsetDateTime value) {
        return value == null ? null : value.toInstant();
    }

    private static OffsetDateTime utc(Instant value) {
        return value.atOffset(ZoneOffset.UTC);
    }
}
