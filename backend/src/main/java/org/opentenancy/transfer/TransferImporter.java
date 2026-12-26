package org.opentenancy.transfer;

import static org.opentenancy.jooq.Tables.CONTACT;
import static org.opentenancy.jooq.Tables.PROPERTY;

import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import org.opentenancy.documents.DocumentFiles;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.ProblemCodes;
import org.opentenancy.transfer.TransferTables.Reference;
import org.opentenancy.transfer.TransferTables.TransferTable;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.JSONB;
import org.jooq.Record;
import org.jooq.Table;
import org.jooq.UniqueKey;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Loads the ZIP of a full export into the bound, empty organization (requirement 155, ADR-048): table by table in the
 * order of their foreign keys, every row with a new id and its references mapped through the old ids. Runs in the
 * caller's transaction; each row in a savepoint, so a row that collides with a default of the organization (a cost
 * type) is mapped onto the existing one instead.
 */
@Component
class TransferImporter {

    /**
     * Rows imported per table; rows that could not be imported, per table, without those left out on purpose (what
     * belongs to a user or portal login, decision 593); documents whose content is none of the
     * allowed file types and that are therefore kept as download only (decision 545).
     */
    record Imported(Map<String, Integer> rows, Map<String, Integer> skipped, int downloadOnly) {
    }

    /** A stored file with the type determined from its content. */
    private record StoredFile(String key, String mimeType) {
    }

    /** What became of a row: its new id, left out on purpose, or not possible. */
    private record Inserted(Long id, boolean onPurpose) {

        static final Inserted LEFT_OUT = new Inserted(null, true);
        static final Inserted FAILED = new Inserted(null, false);
    }

    /**
     * The new ids by table and old id, the old ids of the rows left out on purpose, and the ids of rows the
     * organization had already.
     */
    private record Progress(Map<String, Map<Long, Long>> ids, Map<String, Set<Long>> leftOut,
            Map<String, Set<Long>> matched) {

        Long id(String table, long old) {
            return ids.getOrDefault(table, Map.of()).get(old);
        }

        boolean created(String table, long id) {
            return !matched.getOrDefault(table, Set.of()).contains(id);
        }

        boolean leftOut(String table, long old) {
            return TransferTables.LOGINS.contains(table) || leftOut.getOrDefault(table, Set.of()).contains(old);
        }
    }

    private final DSLContext dsl;
    private final TransferTables tables;
    private final PlainReferences plain;
    private final DocumentFiles files;
    private final ObjectMapper json;
    private final TransactionTemplate savepoint;

    TransferImporter(DSLContext dsl, TransferTables tables, PlainReferences plain, DocumentFiles files,
            ObjectMapper json,
            org.springframework.transaction.PlatformTransactionManager transactions) {
        this.dsl = dsl;
        this.tables = tables;
        this.plain = plain;
        this.files = files;
        this.json = json;
        this.savepoint = new TransactionTemplate(transactions);
        this.savepoint.setPropagationBehavior(TransactionDefinition.PROPAGATION_NESTED);
    }

    /** Whether the organization has no data yet (decision 408: imports go into an empty organization only). */
    boolean empty() {
        return !dsl.fetchExists(PROPERTY) && !dsl.fetchExists(CONTACT);
    }

    /** The counts of the manifest, after checking the format. */
    Map<String, Integer> preview(ZipFile zip) {
        JsonNode manifest = manifest(zip);
        Map<String, Integer> counts = new LinkedHashMap<>();
        manifest.path("tables").properties().forEach(e -> counts.put(e.getKey(), e.getValue().asInt()));
        return counts;
    }

    Imported load(ZipFile zip) {
        if (!empty()) {
            throw new ConflictException(ProblemCodes.TRANSFER_NOT_EMPTY,
                    "The organization has data already; an export can only be imported into an empty organization.");
        }
        JsonNode manifest = manifest(zip);
        Progress progress = new Progress(new HashMap<>(), new HashMap<>(), new HashMap<>());
        Map<String, Integer> rows = new LinkedHashMap<>();
        Map<String, Integer> skipped = new LinkedHashMap<>();
        List<Runnable> afterwards = new ArrayList<>();
        int[] downloadOnly = {0};
        for (TransferTable table : tables.imported()) {
            ZipEntry entry = zip.getEntry("data/" + table.name() + ".json");
            if (entry == null) {
                continue;
            }
            Map<Long, Long> mapped = progress.ids().computeIfAbsent(table.name(), _ -> new HashMap<>());
            for (JsonNode row : read(zip, entry)) {
                long old = row.path("id").asLong();
                Inserted inserted = insert(zip, manifest, table, row, progress, afterwards, downloadOnly);
                if (inserted.id() != null) {
                    mapped.put(old, inserted.id());
                    rows.merge(table.name(), 1, Integer::sum);
                } else if (inserted.onPurpose()) {
                    progress.leftOut().computeIfAbsent(table.name(), _ -> new HashSet<>()).add(old);
                } else {
                    skipped.merge(table.name(), 1, Integer::sum);
                }
            }
        }
        afterwards.forEach(Runnable::run);
        return new Imported(rows, skipped, downloadOnly[0]);
    }

    /** Inserts one row; returns its new id or the id of an existing equal row, or why it was not imported. */
    private Inserted insert(ZipFile zip, JsonNode manifest, TransferTable table, JsonNode row, Progress progress,
            List<Runnable> afterwards, int[] downloadOnly) {
        Table<?> target = table.table();
        Map<Field<?>, Object> values = new LinkedHashMap<>();
        Map<String, Reference> references = new HashMap<>();
        table.references().forEach(r -> references.put(r.field().getName(), r));
        for (Field<?> field : target.fields()) {
            String name = field.getName();
            if (TransferTables.MANAGED_COLUMNS.contains(name) || tables.generated(table.name(), name)
                    || !row.has(name)) {
                continue;
            }
            JsonNode value = row.get(name);
            Reference reference = references.get(name);
            if (reference != null && !value.isNull()) {
                Long old = value.asLong();
                if (TransferTables.LOGINS.contains(reference.target())) {
                    if (!reference.nullable()) {
                        return Inserted.LEFT_OUT;
                    }
                    values.put(field, null);
                    continue;
                }
                if (tables.deferred(table, reference)) {
                    if (!reference.nullable()) {
                        return Inserted.FAILED;
                    }
                    values.put(field, null);
                    Reference ref = reference;
                    afterwards.add(() -> setLater(target, ref, row.path("id").asLong(), old, table.name(),
                            progress));
                    continue;
                }
                Long mapped = progress.id(reference.target(), old);
                if (mapped == null) {
                    if (!reference.nullable()) {
                        return progress.leftOut(reference.target(), old) ? Inserted.LEFT_OUT : Inserted.FAILED;
                    }
                    values.put(field, null);
                } else {
                    values.put(field, mapped);
                }
                continue;
            }
            values.put(field, plain(table, field, convert(field, value), row, progress, afterwards));
        }
        if (table.name().equals("listing")) {
            withdrawFromPublic(target, values);
        }
        boolean downloadOnlyFile = false;
        if (table.name().equals("document")) {
            StoredFile file = storeFile(zip, manifest, row.path("id").asLong(),
                    (String) values.get(target.field("mime_type")));
            if (file == null) {
                return Inserted.FAILED;
            }
            values.put(target.field("storage_key"), file.key());
            // Decision 545: the type comes from the content, never from the export.
            values.put(target.field("mime_type"), file.mimeType());
            downloadOnlyFile = DocumentFiles.DOWNLOAD_ONLY.equals(file.mimeType());
        }
        try {
            Long id = savepoint.execute(_ -> dsl.insertInto(target).set(values)
                    .returning(target.field("id", Long.class)).fetchOne(target.field("id", Long.class)));
            if (id != null && downloadOnlyFile) {
                downloadOnly[0]++;
            }
            return new Inserted(id, false);
        } catch (DataIntegrityViolationException _) {
            Long existing = existing(table, values);
            if (existing != null) {
                progress.matched().computeIfAbsent(table.name(), _ -> new HashSet<>()).add(existing);
            }
            return new Inserted(existing, false);
        }
    }

    /**
     * The value of a column without foreign key: ids of other rows wait until all rows exist (see
     * {@link PlainReferences}).
     */
    private Object plain(TransferTable table, Field<?> field, Object value, JsonNode row, Progress progress,
            List<Runnable> afterwards) {
        if (value == null || !PlainReferences.declared(table.name(), field)) {
            return value;
        }
        Object provisional = PlainReferences.provisional(field, value);
        afterwards.add(() -> {
            Long id = progress.id(table.name(), row.path("id").asLong());
            Object mapped = plain.mapped(table.table(), field, value, row, progress::id);
            // Only rows this import created, not a default row of the organization it was matched with.
            if (id != null && progress.created(table.name(), id) && !Objects.deepEquals(mapped, provisional)) {
                @SuppressWarnings("unchecked")
                Field<Object> typed = (Field<Object>) field;
                dsl.update(table.table()).set(typed, mapped)
                        .where(table.table().field("id", Long.class).eq(id)).execute();
            }
        });
        return provisional;
    }

    /** A listing is published again by the new organization: its link belongs to the installation it comes from. */
    private static void withdrawFromPublic(Table<?> listing, Map<Field<?>, Object> values) {
        values.put(listing.field("public_token_hash"), null);
        values.put(listing.field("public_token_secret"), null);
        values.computeIfPresent(listing.field("status"),
                (_, status) -> "PUBLISHED".equals(status) ? "DRAFT" : status);
    }

    /** A row the organization has already (e.g. a default cost type), found by one of the table's unique keys. */
    private Long existing(TransferTable table, Map<Field<?>, Object> values) {
        for (UniqueKey<?> key : table.uniqueKeys()) {
            List<Condition> conditions = new ArrayList<>();
            boolean complete = true;
            for (Field<?> field : key.getFields()) {
                if (field.getName().equals("tenant_id")) {
                    continue;
                }
                Object value = values.get(table.table().field(field.getName()));
                if (value == null) {
                    complete = false;
                    break;
                }
                @SuppressWarnings("unchecked")
                Field<Object> typed = (Field<Object>) table.table().field(field.getName());
                conditions.add(typed.eq(value));
            }
            if (complete && !conditions.isEmpty()) {
                Record found = dsl.select(table.table().field("id")).from(table.table()).where(conditions)
                        .fetchOne();
                if (found != null) {
                    return found.get(0, Long.class);
                }
            }
        }
        return null;
    }

    /** Sets a reference to a row of a later table once all rows exist. */
    private void setLater(Table<?> target, Reference reference, long oldId, long oldTarget, String table,
            Progress progress) {
        Long id = progress.id(table, oldId);
        Long mapped = progress.id(reference.target(), oldTarget);
        if (id == null || mapped == null) {
            return;
        }
        @SuppressWarnings("unchecked")
        Field<Object> field = (Field<Object>) reference.field();
        dsl.update(target).set(field, mapped).where(target.field("id", Long.class).eq(id)).execute();
    }

    /**
     * Stores the file of an exported document (and its preview) under a new key, with the type determined from its
     * content (decision 545); null if the file is missing. A preview is kept only if it is a JPEG.
     */
    private StoredFile storeFile(ZipFile zip, JsonNode manifest, long oldId, String claimed) {
        JsonNode path = manifest.path("documents").path(String.valueOf(oldId));
        ZipEntry entry = path.isString() ? zip.getEntry(path.asString()) : null;
        if (entry == null) {
            return null;
        }
        try (InputStream in = new BufferedInputStream(zip.getInputStream(entry))) {
            in.mark(DocumentFiles.HEADER_LENGTH);
            String contentType = DocumentFiles.typeOf(in.readNBytes(DocumentFiles.HEADER_LENGTH), claimed);
            in.reset();
            String key = files.store(in, entry.getSize(), contentType);
            ZipEntry thumbnail = zip.getEntry("thumbnails/" + oldId + ".jpg");
            if (thumbnail != null) {
                byte[] bytes;
                try (InputStream preview = zip.getInputStream(thumbnail)) {
                    bytes = preview.readAllBytes();
                }
                if ("image/jpeg".equals(DocumentFiles.typeOf(java.util.Arrays.copyOf(bytes,
                        Math.min(bytes.length, DocumentFiles.HEADER_LENGTH)), null))) {
                    files.storeAt(key + DocumentFiles.THUMBNAIL_SUFFIX, new ByteArrayInputStream(bytes),
                            bytes.length, "image/jpeg");
                }
            }
            return new StoredFile(key, contentType);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The JSON value as the type of the column (dates, numbers, arrays, JSON). */
    private static Object convert(Field<?> field, JsonNode value) {
        if (value == null || value.isNull()) {
            return null;
        }
        Class<?> type = field.getType();
        if (type == JSONB.class) {
            return JSONB.valueOf(value.isString() ? value.asString() : value.toString());
        }
        if (type == byte[].class) {
            // jOOQ writes binary columns (e.g. a profile picture) as Base64.
            return java.util.Base64.getDecoder().decode(value.asString());
        }
        if (type.isArray()) {
            List<Object> items = new ArrayList<>();
            value.forEach(item -> items.add(item.isNull() ? null : item.asString()));
            // As one value: an array alone would be taken as several values, each converted to the whole array.
            Object all = items.toArray(new String[0]);
            return field.getDataType().convert(all);
        }
        Object raw = value.isNumber() ? value.decimalValue() : value.isBoolean() ? value.asBoolean()
                : value.asString();
        return field.getDataType().convert(raw);
    }

    private JsonNode manifest(ZipFile zip) {
        ZipEntry entry = zip.getEntry("manifest.json");
        if (entry == null) {
            throw new ConflictException(ProblemCodes.TRANSFER_INVALID, "The file is not an OpenTenancy export.");
        }
        JsonNode manifest;
        try (InputStream in = zip.getInputStream(entry)) {
            manifest = json.readTree(in);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        int format = manifest.path("format").asInt(0);
        if (format < 1 || format > TransferExporter.FORMAT) {
            throw new ConflictException(ProblemCodes.TRANSFER_FORMAT,
                    "The export has format " + format + "; this installation reads format " + TransferExporter.FORMAT
                            + " and older.");
        }
        return manifest;
    }

    private Iterable<JsonNode> read(ZipFile zip, ZipEntry entry) {
        try (InputStream in = zip.getInputStream(entry)) {
            return json.readTree(in);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
