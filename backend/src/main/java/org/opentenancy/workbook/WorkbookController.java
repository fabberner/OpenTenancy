package org.opentenancy.workbook;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.SequencedMap;

import org.opentenancy.organization.UserAuthentication;
import org.opentenancy.property.PropertyWorkbook;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.importing.ImportTable;
import org.opentenancy.shared.security.Permission;
import org.opentenancy.shared.security.Permissions;
import org.opentenancy.workbook.WorkbookService.Outcome;
import org.opentenancy.workbook.WorkbookService.Problem;
import org.opentenancy.workbook.WorkbookService.Reuse;
import org.opentenancy.workbook.WorkbookSheet.Column;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * The property workbook (requirement 156): the empty template with example rows and instructions, the check (a dry
 * run) and the import. Needs MASTER_DATA_WRITE, as the property import.
 */
@RestController
@RequestMapping(ApiPaths.BASE + "/properties/import/workbook")
@Tag(name = "Properties")
@PreAuthorize(Permissions.MASTER_DATA_WRITE)
class WorkbookController {

    private static final long MAX_FILE_SIZE = 10L * 1024 * 1024;

    record WorkbookForm(
            @Schema(requiredMode = RequiredMode.REQUIRED, type = "string", format = "binary")
            @NotNull MultipartFile file) {
    }

    record WorkbookProblemResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "UNITS, OWNERS, TENANTS, LEASES, METERS or ACCOUNTS") String sheet,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Row as numbered in Excel") int row,
            @Schema(description = "Column key, e.g. IBAN") String column,
            @Schema(requiredMode = RequiredMode.REQUIRED) String code) {
    }

    record WorkbookReuseResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "OWNERS, TENANTS or LEASES") String sheet,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Row as numbered in Excel") int row,
            @Schema(requiredMode = RequiredMode.REQUIRED) long contactId,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Display name of the contact") String name) {

        @Override
        public String toString() {
            return "WorkbookReuseResponse[sheet=" + sheet + ", row=" + row + ", contactId=" + contactId + "]";
        }
    }

    record WorkbookResultResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) int properties,
            @Schema(requiredMode = RequiredMode.REQUIRED) int buildings,
            @Schema(requiredMode = RequiredMode.REQUIRED) int units,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Rows imported per sheet")
            Map<String, Integer> created,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<WorkbookProblemResponse> problems,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "Rows that use a contact which existed before (requirement 222)")
            List<WorkbookReuseResponse> reused) {

        static WorkbookResultResponse of(Outcome o) {
            return new WorkbookResultResponse(o.properties(), o.buildings(), o.units(), o.created(),
                    o.problems().stream().map((Problem p) -> new WorkbookProblemResponse(p.sheet(), p.row(),
                            p.column(), p.code())).toList(),
                    o.reused().stream().map((Reuse r) -> new WorkbookReuseResponse(r.sheet(), r.row(),
                            r.contactId(), r.displayName())).toList());
        }
    }

    private final WorkbookService service;

    WorkbookController(WorkbookService service) {
        this.service = service;
    }

    @GetMapping(path = "/template", produces = MediaType.APPLICATION_OCTET_STREAM_VALUE)
    @Operation(operationId = "downloadPropertyWorkbookTemplate",
            summary = "The empty property workbook: units, owners, tenants, leases, meters, bank accounts, instructions",
            responses = @ApiResponse(responseCode = "200", content = @Content(
                    mediaType = MediaType.APPLICATION_OCTET_STREAM_VALUE,
                    schema = @Schema(type = "string", format = "binary"))))
    ResponseEntity<byte[]> template(
            @Parameter(description = "Language of the titles: en or de") @RequestParam(defaultValue = "en")
            String language) {
        Locale locale = ImportTable.language(language);
        boolean german = WorkbookSheet.isGerman(locale);
        SequencedMap<String, ImportTable> sheets = new LinkedHashMap<>();
        sheets.put(german ? "Einheiten" : "Units", PropertyWorkbook.unitTemplate(locale, german));
        for (WorkbookSheet sheet : WorkbookSheet.values()) {
            sheets.put(sheet.title(locale), new ImportTable(sheet.columns().stream().map(c -> c.title(locale))
                    .toList(), List.of(example(sheet, german))));
        }
        sheets.put(german ? "Anleitung" : "Instructions", instructions(locale, german));
        String fileName = german ? "Vorlage-Liegenschaft.xlsx" : "property-workbook.xlsx";
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(fileName).build().toString())
                .contentType(MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(ImportTable.toExcel(sheets));
    }

    @PostMapping(path = "/check", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(operationId = "checkPropertyWorkbook",
            summary = "Check a property workbook: what the import creates and the rows with problems; nothing is saved")
    WorkbookResultResponse check(@Valid @ModelAttribute WorkbookForm form,
            UserAuthentication authentication) {
        return WorkbookResultResponse.of(service.check(content(form), managesAccounts(authentication)));
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(operationId = "importPropertyWorkbook",
            summary = "Import a property workbook; rows with problems are left out")
    WorkbookResultResponse importWorkbook(@Valid @ModelAttribute WorkbookForm form,
            UserAuthentication authentication) {
        return WorkbookResultResponse.of(service.importWorkbook(content(form), managesAccounts(authentication)));
    }

    private static boolean managesAccounts(UserAuthentication authentication) {
        return authentication.user().has(Permission.ACCOUNTING_SETTINGS);
    }

    /** One example row per sheet, on the example property of the units sheet. */
    private static List<String> example(WorkbookSheet sheet, boolean german) {
        String property = german ? "Musterhaus" : "Sample house";
        Map<String, String> values = switch (sheet) {
            case OWNERS -> Map.of("PROPERTY", property, "SALUTATION", german ? "Frau" : "Ms", "FIRST_NAME", "Anna",
                    "LAST_NAME", "Beispiel", "EMAIL", "anna.beispiel@example.com", "STREET",
                    german ? "Lindenweg" : "Linden way", "HOUSE_NUMBER", "3", "ZIP_CODE", "10115", "CITY", "Berlin",
                    "SHARE", "1/1");
            case TENANTS -> Map.of("SALUTATION", german ? "Herr" : "Mr", "FIRST_NAME", "Max", "LAST_NAME",
                    "Mieter", "EMAIL", "max.mieter@example.com", "PHONE", "+49 30 1234567");
            case LEASES -> Map.of("PROPERTY", property, "UNITS", "WE 01", "TENANTS", "max.mieter@example.com",
                    "START", german ? "01.01.2026" : "2026-01-01", "BASE_RENT", german ? "750,00" : "750.00",
                    "UTILITIES", german ? "180,00" : "180.00", "HEATING", german ? "70,00" : "70.00", "DEPOSIT",
                    german ? "2250,00" : "2250.00", "NOTICE", "3", "PERSONS", "2");
            case METERS -> Map.of("PROPERTY", property, "UNIT", "WE 01", "NUMBER", "KW-123456", "TYPE",
                    german ? "Kaltwasser" : "Cold water", "READING", german ? "123,5" : "123.5", "READING_DATE",
                    german ? "31.12.2025" : "2025-12-31");
            case ACCOUNTS -> Map.of("PROPERTY", property, "NAME", german ? "Mietkonto Musterhaus"
                    : "Rent account sample house", "IBAN", "DE02120300000000202051");
        };
        List<String> row = new ArrayList<>();
        for (Column column : sheet.columns()) {
            row.add(values.getOrDefault(column.key(), ""));
        }
        return row;
    }

    private static ImportTable instructions(Locale locale, boolean german) {
        List<List<String>> rows = new ArrayList<>();
        rows.add(german
                ? List.of("Einheiten", "", "Wie der Liegenschaftsimport: eine Zeile je Einheit mit Liegenschaft und "
                        + "Gebäude; zuerst eingelesen. Die anderen Blätter verweisen auf die Namen von Liegenschaft "
                        + "und Einheit.")
                : List.of("Units", "", "As the property import: one row per unit with property and building; read "
                        + "first. The other sheets refer to the names of property and unit."));
        for (WorkbookSheet sheet : WorkbookSheet.values()) {
            for (Column column : sheet.columns()) {
                rows.add(List.of(sheet.title(locale), column.title(locale) + (column.required() ? " *" : ""),
                        hint(sheet, column.key(), german)));
            }
        }
        return new ImportTable(german ? List.of("Blatt", "Spalte (* Pflicht)", "Hinweis")
                : List.of("Sheet", "Column (* required)", "Note"), rows);
    }

    private static String hint(WorkbookSheet sheet, String key, boolean german) {
        return switch (key) {
            case "UNIT" -> sheet == WorkbookSheet.OWNERS
                    ? (german ? "leer: die ganze Liegenschaft" : "empty: the whole property")
                    : (german ? "leer: ein Zähler des Gebäudes" : "empty: a meter of the building");
            case "UNITS" -> german ? "Namen der Einheiten, mit Komma getrennt" : "names of the units, comma separated";
            case "TENANTS" -> sheet == WorkbookSheet.LEASES
                    ? (german ? "E-Mail oder \"Nachname, Vorname\" der Mieter, mehrere mit Semikolon getrennt"
                            : "email or \"last name, first name\" of the tenants, several separated by semicolons")
                    : "";
            case "SALUTATION" -> german ? "Herr, Frau, Divers" : "Mr, Ms, Diverse";
            case "SHARE" -> german ? "z. B. 1/2; leer: 1/1" : "e.g. 1/2; empty: 1/1";
            case "TYPE" -> german ? "Wasser, Kaltwasser, Warmwasser, Strom, Gas, Wärme, Heizkostenverteiler"
                    : "Water, Cold water, Hot water, Electricity, Gas, Heating, Heat cost allocator";
            case "START", "END", "FROM", "READING_DATE" -> german ? "Datum, z. B. 01.01.2026" : "date, e.g. 2026-01-01";
            case "BASE_RENT", "UTILITIES", "HEATING", "DEPOSIT" -> german ? "Euro je Monat (Kaution: Betrag)"
                    : "euros per month (deposit: amount)";
            case "LAST_NAME" -> german ? "Nachname oder Firma ist Pflicht" : "last name or company is required";
            case "EMAIL" -> german ? "vorhandene Kontakte werden an der E-Mail oder am Namen erkannt"
                    : "existing contacts are recognised by email or name";
            case "IBAN" -> german ? "ein bekanntes Konto dient dann auch dieser Liegenschaft"
                    : "a known account then also serves this property";
            default -> "";
        };
    }

    private static byte[] content(WorkbookForm form) {
        if (form.file().getSize() > MAX_FILE_SIZE) {
            throw new FieldValidationException("file", "FileTooLarge");
        }
        try {
            return form.file().getBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
