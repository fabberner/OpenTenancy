package org.opentenancy.transfer;

import static org.opentenancy.jooq.Tables.DOCUMENT;
import static org.opentenancy.jooq.Tables.PROPERTY;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.opentenancy.documents.DocumentFiles;
import org.opentenancy.shared.jobs.OperatingProblem;
import org.opentenancy.shared.jobs.OperatingProblems;
import org.opentenancy.transfer.TransferTables.TransferTable;
import org.jooq.CSVFormat;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.JSONFormat;
import org.jooq.Record;
import org.jooq.Record4;
import org.jooq.Result;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Writes the ZIP of the full export (requirement 155, ADR-048) for the bound organization: the manifest, one CSV and
 * one JSON file per table, and the document files with their previews. Row-level security limits every query to the
 * organization.
 */
@Component
class TransferExporter {

    /** The format of the ZIP; an import refuses a newer one. */
    static final int FORMAT = 1;
    private static final byte[] BOM = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};
    private static final CSVFormat CSV = CSVFormat.DEFAULT.delimiter(';').nullString("").emptyString("");
    private static final JSONFormat JSON = JSONFormat.DEFAULT_FOR_RECORDS.recordFormat(JSONFormat.RecordFormat.OBJECT)
            .header(false);

    private final DSLContext dsl;
    private final TransferTables tables;
    private final DocumentFiles files;
    private final OperatingProblems problems;
    private final ObjectMapper mapper;

    TransferExporter(DSLContext dsl, TransferTables tables, DocumentFiles files, OperatingProblems problems,
            ObjectMapper mapper) {
        this.dsl = dsl;
        this.tables = tables;
        this.files = files;
        this.problems = problems;
        this.mapper = mapper;
    }

    /** Key in the counts of an export: documents whose file is missing in the storage (requirement 210). */
    static final String MISSING_COUNT = "document.missing";
    static final String MISSING_FILE = "missing-documents.csv";

    /**
     * Writes the export to the stream and returns the number of rows per table; without the files of the documents it
     * has only their entries, which an import leaves out. Documents whose file is missing are counted and listed in
     * {@link #MISSING_FILE}.
     */
    Map<String, Integer> write(OutputStream target, String organization, Instant at, boolean includeDocuments) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        Map<String, String> documents = new LinkedHashMap<>();
        try (ZipOutputStream zip = new ZipOutputStream(target, StandardCharsets.UTF_8)) {
            for (TransferTable table : tables.exported()) {
                Result<? extends Record> rows = dsl.selectFrom(table.table())
                        .orderBy(table.table().field("id")).fetch();
                counts.put(table.name(), rows.size());
                entry(zip, "csv/" + table.name() + ".csv", out -> {
                    out.write(BOM);
                    out.write(rows.formatCSV(CSV).getBytes(StandardCharsets.UTF_8));
                });
                entry(zip, "data/" + table.name() + ".json",
                        out -> out.write(rows.formatJSON(JSON).getBytes(StandardCharsets.UTF_8)));
            }
            if (includeDocuments) {
                int missing = writeDocuments(zip, documents);
                if (missing > 0) {
                    counts.put(MISSING_COUNT, missing);
                    problems.report(OperatingProblem.DOCUMENT_FILES, missing, null);
                } else {
                    problems.solve(OperatingProblem.DOCUMENT_FILES);
                }
            }
            ObjectNode manifest = mapper.createObjectNode();
            manifest.put("format", FORMAT);
            manifest.put("application", "OpenTenancy");
            manifest.put("organization", organization);
            manifest.put("exportedAt", at.toString());
            manifest.put("documentsIncluded", includeDocuments);
            manifest.set("tables", mapper.valueToTree(rowsOf(counts)));
            manifest.set("documents", mapper.valueToTree(documents));
            entry(zip, "manifest.json", out -> out.write(mapper.writerWithDefaultPrettyPrinter()
                    .writeValueAsBytes(manifest)));
            entry(zip, "README.txt", out -> out.write(README.getBytes(StandardCharsets.UTF_8)));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return counts;
    }

    /** The numbers of rows, without the remarks (keys with a dot). */
    static Map<String, Integer> rowsOf(Map<String, Integer> counts) {
        Map<String, Integer> rows = new LinkedHashMap<>(counts);
        rows.keySet().removeIf(key -> key.contains("."));
        return rows;
    }

    /**
     * The files of all documents, in folders by property and category; the manifest names the path per id. Returns how
     * many files are missing.
     */
    private int writeDocuments(ZipOutputStream zip, Map<String, String> paths) throws IOException {
        Map<Long, String> properties = new HashMap<>();
        dsl.select(PROPERTY.ID, PROPERTY.NAME).from(PROPERTY).forEach(r -> properties.put(r.value1(), r.value2()));
        var rows = dsl.select(DOCUMENT.ID, DOCUMENT.PROPERTY_ID, DOCUMENT.CATEGORY, DOCUMENT.FILE_NAME,
                DOCUMENT.STORAGE_KEY).from(DOCUMENT).orderBy(DOCUMENT.ID).fetch();
        Field<String> folderName = DSL.field(DSL.name("property"), String.class);
        Result<Record4<Long, String, String, String>> missing = dsl.newResult(DOCUMENT.ID, folderName,
                DOCUMENT.CATEGORY, DOCUMENT.FILE_NAME);
        for (var row : rows) {
            String folder = row.value2() == null ? "-" : safe(properties.getOrDefault(row.value2(), "-"));
            String path = "documents/" + folder + "/" + safe(row.value3()) + "/" + row.value1() + "-"
                    + safe(row.value4());
            Optional<InputStream> content = files.open(row.value5());
            if (content.isEmpty()) {
                missing.add(dsl.newRecord(DOCUMENT.ID, folderName, DOCUMENT.CATEGORY, DOCUMENT.FILE_NAME)
                        .values(row.value1(), properties.get(row.value2()), row.value3(), row.value4()));
                continue;
            }
            try (InputStream in = content.get()) {
                entry(zip, path, in::transferTo);
            }
            paths.put(String.valueOf(row.value1()), path);
            Optional<InputStream> thumbnail = files.open(row.value5() + DocumentFiles.THUMBNAIL_SUFFIX);
            if (thumbnail.isPresent()) {
                try (InputStream in = thumbnail.get()) {
                    entry(zip, "thumbnails/" + row.value1() + ".jpg", in::transferTo);
                }
            }
        }
        if (!missing.isEmpty()) {
            entry(zip, MISSING_FILE, out -> {
                out.write(BOM);
                out.write(missing.formatCSV(CSV).getBytes(StandardCharsets.UTF_8));
            });
        }
        return missing.size();
    }

    /** Folder and file names without separators or control characters. */
    static String safe(String name) {
        String cleaned = name == null ? "-" : name.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").strip();
        return cleaned.isEmpty() || cleaned.startsWith(".") ? "_" + cleaned : cleaned;
    }

    private interface Writer {
        void write(OutputStream out) throws IOException;
    }

    private static void entry(ZipOutputStream zip, String name, Writer writer) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        writer.write(zip);
        zip.closeEntry();
    }

    private static final String README = """
            OpenTenancy – full export of an organization (format 1)

            csv/        one file per table, semicolon separated, UTF-8; opens in Excel and LibreOffice
            data/       the same rows as JSON, for an import into another OpenTenancy installation
            documents/  all document files, by property and category; the file name starts with the document id
                        (missing if the automatic export is set to leave the documents out)
            thumbnails/ previews of pictures
            missing-documents.csv  only if files were missing in the storage: the documents without their file
            manifest.json  format, time of the export, number of rows per table, the path of each document

            The users and portal logins are listed in csv/ but not imported; people are invited again.
            The export contains personal data (tenants, owners, bank details): keep it safe and delete it when it
            is no longer needed.

            OpenTenancy – vollständiger Export einer Organisation (Format 1)

            csv/        eine Datei je Tabelle, durch Semikolon getrennt, UTF-8; öffnet in Excel und LibreOffice
            data/       dieselben Zeilen als JSON, für den Import in eine andere OpenTenancy-Installation
            documents/  alle Dokumentdateien nach Liegenschaft und Kategorie; der Dateiname beginnt mit der Nummer
                        (fehlt, wenn der automatische Export ohne Dokumente eingestellt ist)
            thumbnails/ Vorschauen von Bildern
            missing-documents.csv  nur wenn Dateien im Speicher fehlten: die Dokumente ohne ihre Datei
            manifest.json  Format, Zeitpunkt, Zahl der Zeilen je Tabelle, Pfad jedes Dokuments

            Benutzer und Portalzugänge stehen in csv/, werden aber nicht importiert; sie werden neu eingeladen.
            Der Export enthält personenbezogene Daten (Mieter, Eigentümer, Bankverbindungen): sicher aufbewahren und
            löschen, wenn er nicht mehr gebraucht wird.
            """;
}
