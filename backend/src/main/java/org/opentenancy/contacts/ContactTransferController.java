package org.opentenancy.contacts;

import org.opentenancy.shared.importing.ImportTable;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import org.opentenancy.contacts.ContactExportService.ExportFile;
import org.opentenancy.contacts.ContactExportService.Format;
import org.opentenancy.contacts.ContactImportService.Check;
import org.opentenancy.contacts.ContactImportService.Columns;
import org.opentenancy.contacts.ContactImportService.Result;
import org.opentenancy.organization.UserAuthentication;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.security.Permission;
import org.opentenancy.shared.security.Permissions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springdoc.core.annotations.ParameterObject;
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

/** Import of contacts from CSV or Excel and export of the contact list (requirement 045, decisions 134-135). */
@RestController
@RequestMapping(ApiPaths.BASE + "/contacts")
@Tag(name = "Contacts")
class ContactTransferController {

    /** Larger files are rejected before they are read. */
    static final long MAX_FILE_SIZE = 10L * 1024 * 1024;

    private final ContactImportService imports;
    private final ContactExportService exports;

    ContactTransferController(ContactImportService imports, ContactExportService exports) {
        this.imports = imports;
        this.exports = exports;
    }

    /** The file of an import, with the mapping "FIELD:column" (column numbers from 0). */
    @Schema(name = "ContactImportForm")
    record ImportForm(
            @Schema(requiredMode = RequiredMode.REQUIRED, type = "string", format = "binary")
            @NotNull MultipartFile file,
            @Schema(description = "Mapping of fields to columns, e.g. LAST_NAME:0 (column numbers from 0)")
            @Size(max = 30) List<String> mapping,
            @Schema(description = "Row numbers of duplicates to import anyway (import only)")
            @Size(max = 5000) List<Integer> importDuplicates) {

        @Override
        public String toString() {
            return "ImportForm[redacted]";
        }
    }

    @PostMapping(path = "/import/columns", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(Permissions.CONTACT_IMPORT)
    @Operation(operationId = "readContactImportColumns",
            summary = "Columns of a CSV or Excel file and the proposed mapping by their titles")
    Columns columns(@Valid @ModelAttribute ImportForm form) {
        return imports.columns(content(form));
    }

    @PostMapping(path = "/import/check", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(Permissions.CONTACT_IMPORT)
    @Operation(operationId = "checkContactImport",
            summary = "Check every row of a file: valid, invalid with reasons, or a possible duplicate")
    Check check(@Valid @ModelAttribute ImportForm form) {
        return imports.check(content(form), mapping(form.mapping()));
    }

    @PostMapping(path = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(Permissions.CONTACT_IMPORT)
    @Operation(operationId = "importContacts",
            summary = "Create the valid rows of a file and the chosen duplicates; invalid rows are not imported")
    Result importContacts(@Valid @ModelAttribute ImportForm form) {
        return imports.importContacts(content(form), mapping(form.mapping()),
                form.importDuplicates() == null ? List.of() : form.importDuplicates());
    }

    @GetMapping(path = "/export", produces = MediaType.APPLICATION_OCTET_STREAM_VALUE)
    @PreAuthorize(Permissions.CONTACT_EXPORT)
    @Operation(operationId = "exportContacts",
            summary = "The contact list (with its search and filters) as CSV or Excel; recorded in the audit log",
            description = "Sensitive fields (date of birth, nationality) only with `sensitive=true` and access to "
                    + "personal data. No bank accounts.")
    ResponseEntity<byte[]> export(@Valid @ParameterObject PageQuery query,
            @RequestParam(required = false) ContactKind kind,
            @RequestParam(required = false) List<ContactType> types,
            @Parameter(description = "Only service providers with this trade (requirement 221)")
            @RequestParam(required = false) String trade,
            @RequestParam(defaultValue = "CSV") Format format,
            @Parameter(description = "Include date of birth and nationality")
            @RequestParam(defaultValue = "false") boolean sensitive,
            @Parameter(description = "Language of the column titles: en or de")
            @RequestParam(defaultValue = "en") String language,
            UserAuthentication authentication) {
        if (sensitive && !authentication.user().has(Permission.PERSONAL_DATA_READ)) {
            throw new FieldValidationException("sensitive", "PersonalDataNotAllowed");
        }
        ExportFile file = exports.export(kind, types == null ? List.of() : types, trade, query, format, sensitive,
                ImportTable.language(language));
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(file.fileName()).build().toString())
                .contentType(MediaType.parseMediaType(file.mediaType()))
                .body(file.content());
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

    /** "LAST_NAME:0" → LAST_NAME at column 0; unknown fields or numbers are rejected. */
    private static Map<ImportField, Integer> mapping(List<String> entries) {
        Map<ImportField, Integer> mapping = new EnumMap<>(ImportField.class);
        for (String entry : entries == null ? List.<String>of() : entries) {
            String[] parts = entry.split(":", 2);
            try {
                mapping.put(ImportField.valueOf(parts[0]), Integer.parseInt(parts[1]));
            } catch (IllegalArgumentException | ArrayIndexOutOfBoundsException _) {
                throw new FieldValidationException("mapping", "UnknownColumn");
            }
        }
        return mapping;
    }
}
