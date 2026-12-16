package org.opentenancy.accounting;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.net.URI;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashSet;
import java.util.List;

import org.opentenancy.accounting.ManagedBankAccountRepository.ManagedBankAccount;
import org.opentenancy.accounting.PaymentRepository.ImportResult;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.ProblemCodes;
import org.opentenancy.shared.banking.Iban;
import org.opentenancy.shared.banking.ValidIban;
import org.opentenancy.shared.security.Permissions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

/** Bank accounts of the organization and bank statement imports (requirement 008). */
@RestController
@RequestMapping(ApiPaths.BASE + "/bank-accounts")
@Tag(name = "Bank accounts")
class BankAccountController {

    /** Maximum size of a statement file. */
    private static final long MAX_STATEMENT_BYTES = 10L * 1024 * 1024;
    /** Rows shown by the preview of a CSV mapping (requirement 214, L19). */
    private static final int PREVIEW_ROWS = 5;

    private final ManagedBankAccountRepository accounts;
    private final PaymentRepository payments;
    private final PaymentService service;

    BankAccountController(ManagedBankAccountRepository accounts, PaymentRepository payments, PaymentService service) {
        this.accounts = accounts;
        this.payments = payments;
        this.service = service;
    }

    record CsvMappingRequest(
            @NotBlank @Size(max = 1) String delimiter,
            @NotBlank @Pattern(regexp = "UTF-8|ISO-8859-1|windows-1252") String encoding,
            @NotBlank @Size(max = 20) String dateFormat,
            @NotBlank @Pattern(regexp = "[.,]") String decimalSeparator,
            @NotBlank @Size(max = 100) String bookingDateColumn,
            @Size(max = 100) String valueDateColumn,
            @NotBlank @Size(max = 100) String amountColumn,
            @Size(max = 100) String counterpartyNameColumn,
            @Size(max = 100) String counterpartyIbanColumn,
            @Size(max = 100) String purposeColumn,
            @Size(max = 100) String referenceColumn) {

        CsvMapping toMapping() {
            return new CsvMapping(delimiter, encoding, dateFormat, decimalSeparator, bookingDateColumn,
                    valueDateColumn, amountColumn, counterpartyNameColumn, counterpartyIbanColumn, purposeColumn,
                    referenceColumn);
        }

        static CsvMappingRequest of(CsvMapping m) {
            return m == null ? null : new CsvMappingRequest(m.delimiter(), m.encoding(), m.dateFormat(),
                    m.decimalSeparator(), m.bookingDateColumn(), m.valueDateColumn(), m.amountColumn(),
                    m.counterpartyNameColumn(), m.counterpartyIbanColumn(), m.purposeColumn(), m.referenceColumn());
        }
    }

    record ManagedBankAccountRequest(
            @NotBlank @Size(max = 100) String name,
            @NotBlank @ValidIban String iban,
            @Pattern(regexp = "[A-Z0-9]{8}([A-Z0-9]{3})?") String bic,
            @Valid CsvMappingRequest csvMapping,
            List<@NotNull Long> propertyIds,
            @Schema(description = "Required for updates") Integer version) {
    }

    record ManagedBankAccountResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = RequiredMode.REQUIRED) String iban,
            String bic,
            CsvMappingRequest csvMapping,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<Long> propertyIds,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static ManagedBankAccountResponse of(ManagedBankAccount a) {
            return new ManagedBankAccountResponse(a.id(), a.name(), a.iban(), a.bic(), CsvMappingRequest.of(a.csvMapping()),
                    a.propertyIds(), a.version());
        }
    }

    record ImportResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) String format,
            @Schema(requiredMode = RequiredMode.REQUIRED) String fileName,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Transactions in the file") int read,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Already imported before") int skipped,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Allocated automatically") int allocated,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Incoming payments to be checked") int open,
            @Schema(requiredMode = RequiredMode.REQUIRED) Instant importedAt) {

        static ImportResponse of(ImportResult r) {
            return new ImportResponse(r.id(), r.format(), r.fileName(), r.read(), r.skipped(), r.allocated(), r.open(),
                    r.importedAt());
        }

        @Override
        public String toString() {
            return "ImportResponse[id=" + id + ", redacted]";
        }
    }

    @GetMapping
    @Operation(operationId = "listManagedBankAccounts", summary = "Bank accounts of the organization")
    @Transactional(readOnly = true)
    List<ManagedBankAccountResponse> list() {
        return accounts.findAll().stream().map(ManagedBankAccountResponse::of).toList();
    }

    @PostMapping
    @PreAuthorize(Permissions.ACCOUNTING_SETTINGS)
    @Operation(operationId = "createManagedBankAccount", summary = "Record a bank account of the organization")
    @Transactional
    ResponseEntity<ManagedBankAccountResponse> create(@Valid @RequestBody ManagedBankAccountRequest request) {
        long id;
        try {
            id = accounts.insert(request.name().strip(), Iban.normalize(request.iban()), blankToNull(request.bic()),
                    request.csvMapping() == null ? null : request.csvMapping().toMapping());
        } catch (DuplicateKeyException _) {
            throw new FieldValidationException("iban", "Unique");
        }
        replaceProperties(id, request.propertyIds());
        return ResponseEntity.created(URI.create(ApiPaths.BASE + "/bank-accounts/" + id))
                .body(ManagedBankAccountResponse.of(accounts.find(id).orElseThrow()));
    }

    @PutMapping("/{id}")
    @PreAuthorize(Permissions.ACCOUNTING_SETTINGS)
    @Operation(operationId = "updateManagedBankAccount", summary = "Change a bank account and its CSV mapping")
    @Transactional
    ManagedBankAccountResponse update(@PathVariable long id, @Valid @RequestBody ManagedBankAccountRequest request) {
        accounts.find(id).orElseThrow(BankAccountController::notFound);
        if (request.version() == null) {
            throw new FieldValidationException("version", "NotNull");
        }
        boolean updated;
        try {
            updated = accounts.update(id, request.version(), request.name().strip(), Iban.normalize(request.iban()),
                    blankToNull(request.bic()), request.csvMapping() == null ? null : request.csvMapping().toMapping());
        } catch (DuplicateKeyException _) {
            throw new FieldValidationException("iban", "Unique");
        }
        if (!updated) {
            throw new ConcurrentModificationException();
        }
        replaceProperties(id, request.propertyIds());
        return ManagedBankAccountResponse.of(accounts.find(id).orElseThrow());
    }

    @DeleteMapping("/{id}")
    @PreAuthorize(Permissions.ACCOUNTING_SETTINGS)
    @Operation(operationId = "deleteManagedBankAccount", summary = "Delete a bank account without imported payments")
    @Transactional
    ResponseEntity<Void> delete(@PathVariable long id, @RequestParam int version) {
        accounts.find(id).orElseThrow(BankAccountController::notFound);
        if (payments.accountHasPayments(id)) {
            throw new ConflictException(ProblemCodes.BANK_ACCOUNT_IN_USE,
                    "The account has imported payments and cannot be deleted.");
        }
        boolean deleted;
        try {
            deleted = accounts.delete(id, version);
        } catch (DataIntegrityViolationException _) {
            throw new ConflictException(ProblemCodes.BANK_ACCOUNT_IN_USE,
                    "The account has imported payments and cannot be deleted.");
        }
        if (!deleted) {
            throw new ConcurrentModificationException();
        }
        return ResponseEntity.noContent().build();
    }

    @PostMapping(path = "/{id}/imports", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(Permissions.ACCOUNTING_WRITE)
    @Operation(operationId = "importBankStatement",
            summary = "Import a CAMT.053 (XML or ZIP) or CSV bank statement of the account")
    ImportResponse importStatement(@PathVariable long id, @RequestPart("file") MultipartFile file) {
        if (file.isEmpty() || file.getSize() > MAX_STATEMENT_BYTES) {
            throw new FieldValidationException("file", "FileSize");
        }
        try {
            return ImportResponse.of(service.importStatement(id, file.getOriginalFilename(), file.getBytes()));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    record CsvPreviewRowResponse(@Schema(requiredMode = RequiredMode.REQUIRED,
            description = "Record of the file; the header is 1") int line,
            LocalDate bookingDate, LocalDate valueDate, BigDecimal amount, PaymentDirection direction,
            String counterpartyName, String counterpartyIban, String purpose, String reference,
            @Schema(allowableValues = {"InvalidDate", "InvalidAmount"}) String error) {

        @Override
        public String toString() {
            return "CsvPreviewRowResponse[line=" + line + ", error=" + error + ", redacted]";
        }
    }

    record CsvPreviewResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Header names found") List<String> columns,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Mapped names not in the header")
            List<String> missingColumns,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "The first 5 transactions")
            List<CsvPreviewRowResponse> rows,
            @Schema(allowableValues = {"Encoding", "Empty"}) String error) {

        static CsvPreviewResponse of(CsvStatementParser.CsvPreview p) {
            return new CsvPreviewResponse(p.columns(), p.missingColumns(), p.rows().stream()
                    .map(r -> new CsvPreviewRowResponse(r.line(), r.bookingDate(), r.valueDate(), r.amount(),
                            r.direction(), r.counterpartyName(), r.counterpartyIban(), r.purpose(), r.reference(),
                            r.error())).toList(), p.error());
        }

        @Override
        public String toString() {
            return "CsvPreviewResponse[rows=" + rows.size() + ", redacted]";
        }
    }

    @PostMapping(path = "/csv-preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(Permissions.ACCOUNTING_SETTINGS)
    @Operation(operationId = "previewCsvStatement",
            summary = "The first rows of a CSV statement read with a mapping; nothing is stored")
    CsvPreviewResponse previewCsv(@RequestPart("file") MultipartFile file,
            @Valid @RequestPart("mapping") CsvMappingRequest mapping) {
        if (file.isEmpty() || file.getSize() > MAX_STATEMENT_BYTES) {
            throw new FieldValidationException("file", "FileSize");
        }
        try {
            return CsvPreviewResponse.of(CsvStatementParser.preview(file.getBytes(), mapping.toMapping(),
                    PREVIEW_ROWS));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void replaceProperties(long accountId, List<Long> propertyIds) {
        List<Long> ids = propertyIds == null ? List.of() : List.copyOf(new LinkedHashSet<>(propertyIds));
        if (!ids.isEmpty() && !accounts.propertiesExist(ids)) {
            throw new FieldValidationException("propertyIds", "PropertyExists");
        }
        accounts.replaceProperties(accountId, ids);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
