package org.opentenancy.property;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.opentenancy.property.PropertyImportService.Check;
import org.opentenancy.property.PropertyImportService.Columns;
import org.opentenancy.property.PropertyImportService.Result;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.importing.ImportTable;
import org.opentenancy.shared.security.Permissions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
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
 * Import of properties, buildings and units from CSV or Excel (requirement 096): columns, check, import and the
 * template. Needs MASTER_DATA_WRITE (decision 283).
 */
@RestController
@RequestMapping(ApiPaths.BASE + "/properties/import")
@Tag(name = "Properties")
class PropertyImportController {

    /** Larger files are rejected before they are read. */
    static final long MAX_FILE_SIZE = 10L * 1024 * 1024;

    private final PropertyImportService imports;

    PropertyImportController(PropertyImportService imports) {
        this.imports = imports;
    }

    enum TemplateFormat {
        XLSX,
        CSV
    }

    /** The file of an import, with the mapping "FIELD:column" (column numbers from 0). */
    @Schema(name = "PropertyImportForm")
    record ImportForm(
            @Schema(requiredMode = RequiredMode.REQUIRED, type = "string", format = "binary")
            @NotNull MultipartFile file,
            @Schema(description = "Mapping of fields to columns, e.g. PROPERTY_NAME:0 (column numbers from 0)")
            @Size(max = 40) List<String> mapping) {

        @Override
        public String toString() {
            return "ImportForm[redacted]";
        }
    }

    @PostMapping(path = "/columns", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "readPropertyImportColumns",
            summary = "Columns of a CSV or Excel file and the proposed mapping by their titles")
    Columns columns(@Valid @ModelAttribute ImportForm form) {
        return imports.columns(content(form));
    }

    @PostMapping(path = "/check", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "checkPropertyImport",
            summary = "Check every row: new, existing (skipped) or invalid with reasons; nothing is stored")
    Check check(@Valid @ModelAttribute ImportForm form) {
        return imports.check(content(form), mapping(form.mapping()));
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "importProperties",
            summary = "Create the new properties, buildings and units of a file in one transaction")
    Result importProperties(@Valid @ModelAttribute ImportForm form) {
        return imports.importProperties(content(form), mapping(form.mapping()));
    }

    @GetMapping(path = "/template", produces = MediaType.APPLICATION_OCTET_STREAM_VALUE)
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "downloadPropertyImportTemplate",
            summary = "The template with all columns, example rows and (Excel) a sheet explaining the columns",
            responses = @ApiResponse(responseCode = "200", content = @Content(
                    mediaType = MediaType.APPLICATION_OCTET_STREAM_VALUE,
                    schema = @Schema(type = "string", format = "binary"))))
    ResponseEntity<byte[]> template(@RequestParam(defaultValue = "XLSX") TemplateFormat format,
            @Parameter(description = "Language of the column titles: en or de")
            @RequestParam(defaultValue = "en") String language) {
        Locale locale = ImportTable.language(language);
        boolean german = Locale.GERMAN.equals(locale);
        List<String> headers = Arrays.stream(PropertyImportField.values()).map(f -> f.header(locale)).toList();
        ImportTable table = new ImportTable(headers, List.of(
                example(german, "WE 01", german ? "Wohnung" : "Apartment", german ? "EG links" : "Ground floor left",
                        german ? "72,5" : "72.5", german ? "2,5" : "2.5"),
                example(german, "WE 02", german ? "Wohnung" : "Apartment", german ? "1. OG" : "1st floor",
                        "64", "2"),
                example(german, "TG 01", german ? "Stellplatz" : "Parking space", null, null, null)));
        String base = german ? "Vorlage-Liegenschaften" : "property-template";
        byte[] content;
        String fileName;
        if (format == TemplateFormat.CSV) {
            content = table.toCsv();
            fileName = base + ".csv";
        } else {
            content = table.toExcel(german ? "Liegenschaften" : "Properties", german ? "Hilfe" : "Help",
                    help(german, locale));
            fileName = base + ".xlsx";
        }
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(fileName).build().toString())
                .contentType(format == TemplateFormat.CSV ? MediaType.parseMediaType("text/csv")
                        : MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(content);
    }

    /** One example row: property, building and a unit; the other values of the property repeat. */
    private static List<String> example(boolean german, String unit, String type, String floor, String area,
            String rooms) {
        Map<PropertyImportField, String> values = new EnumMap<>(PropertyImportField.class);
        values.put(PropertyImportField.PROPERTY_NAME, german ? "Musterhaus" : "Sample house");
        values.put(PropertyImportField.STREET, german ? "Musterstraße" : "Sample street");
        values.put(PropertyImportField.HOUSE_NUMBER, "1");
        values.put(PropertyImportField.ZIP_CODE, "10115");
        values.put(PropertyImportField.CITY, "Berlin");
        values.put(PropertyImportField.COUNTRY, "DE");
        values.put(PropertyImportField.BUILDING_NAME, german ? "Haus A" : "House A");
        values.put(PropertyImportField.YEAR_OF_CONSTRUCTION, "1998");
        values.put(PropertyImportField.UNIT_NAME, unit);
        values.put(PropertyImportField.UNIT_TYPE, type);
        values.put(PropertyImportField.FLOOR, floor);
        values.put(PropertyImportField.AREA, area);
        values.put(PropertyImportField.ROOMS, rooms);
        List<String> row = new ArrayList<>();
        for (PropertyImportField field : PropertyImportField.values()) {
            row.add(values.getOrDefault(field, ""));
        }
        return row;
    }

    /** The help sheet: every column with whether it is required and its values. */
    private static List<List<String>> help(boolean german, Locale locale) {
        List<List<String>> rows = new ArrayList<>();
        rows.add(german ? List.of("Spalte", "Pflicht", "Werte") : List.of("Column", "Required", "Values"));
        for (PropertyImportField field : PropertyImportField.values()) {
            rows.add(List.of(field.header(locale), required(field, german), values(field, german)));
        }
        return rows;
    }

    private static String required(PropertyImportField field, boolean german) {
        return switch (field) {
            case PROPERTY_NAME, UNIT_NAME, UNIT_TYPE -> german ? "ja" : "yes";
            case STREET, HOUSE_NUMBER, ZIP_CODE, CITY -> german ? "für neue Liegenschaften" : "for new properties";
            case AREA -> german ? "für Wohnungen und Gewerbe" : "for apartments and commercial units";
            default -> german ? "nein" : "no";
        };
    }

    private static String values(PropertyImportField field, boolean german) {
        return switch (field) {
            case UNIT_TYPE -> german ? "Wohnung, Gewerbe, Stellplatz, Garage, Keller, Sonstiges"
                    : "Apartment, Commercial, Parking space, Garage, Cellar, Other";
            case COUNTRY -> german ? "DE (Standard), AT, CH oder Name des Landes" : "DE (default), AT, CH or the name";
            case BUILDING_NAME -> german ? "leer: das erste Gebäude, benannt wie die Liegenschaft"
                    : "empty: the first building, named like the property";
            case AREA, HEATED_AREA, RESIDENTIAL_AREA, COMMERCIAL_AREA -> german ? "m², z. B. 72,5" : "m², e.g. 72.5";
            case ROOMS -> german ? "in halben Schritten, z. B. 2,5" : "in half steps, e.g. 2.5";
            case HISTORIC_PRESERVATION, GARDEN, KITCHEN_ROOM, BUILT_IN_KITCHEN, SUBSIDIZED_HOUSING ->
                    german ? "ja / nein" : "yes / no";
            case SUBSIDY_BINDING_UNTIL -> german ? "Datum, z. B. 31.12.2031" : "date, e.g. 2031-12-31";
            case YEAR_OF_CONSTRUCTION, YEAR_OF_LAST_RENOVATION -> german ? "Jahr, z. B. 1998" : "year, e.g. 1998";
            default -> "";
        };
    }

    private static Map<PropertyImportField, Integer> mapping(List<String> entries) {
        Map<PropertyImportField, Integer> mapping = new EnumMap<>(PropertyImportField.class);
        if (entries == null) {
            return mapping;
        }
        for (String entry : entries) {
            String[] parts = entry.split(":", 2);
            try {
                mapping.put(PropertyImportField.valueOf(parts[0].strip()), Integer.parseInt(parts[1].strip()));
            } catch (IllegalArgumentException | ArrayIndexOutOfBoundsException _) {
                throw new FieldValidationException("mapping", "UnknownColumn");
            }
        }
        return mapping;
    }

    private static byte[] content(ImportForm form) {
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
