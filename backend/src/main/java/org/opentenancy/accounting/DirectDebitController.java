package org.opentenancy.accounting;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.net.URI;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import org.opentenancy.accounting.DirectDebitRepository.Line;
import org.opentenancy.accounting.DirectDebitRepository.LineStatus;
import org.opentenancy.accounting.DirectDebitRepository.Mandate;
import org.opentenancy.accounting.DirectDebitRepository.MandateData;
import org.opentenancy.accounting.DirectDebitRepository.MandateStatus;
import org.opentenancy.accounting.DirectDebitRepository.Run;
import org.opentenancy.accounting.DirectDebitRepository.RunStatus;
import org.opentenancy.organization.UserAuthentication;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.security.Permission;
import org.opentenancy.shared.security.Permissions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * SEPA direct debit (requirement 181): creditor identifiers, mandates of leases and unit accounts, monthly runs and
 * the pain.008 file. Changes with ACCOUNTING_WRITE (decision 515); full IBANs only with PERSONAL_DATA_READ or
 * ACCOUNTING_WRITE.
 */
@RestController
@Tag(name = "Direct debit")
class DirectDebitController {

    private static final String MANDATES = ApiPaths.BASE + "/sepa-mandates";
    private static final String RUNS = ApiPaths.BASE + "/direct-debit-runs";

    private final DirectDebitService service;

    DirectDebitController(DirectDebitService service) {
        this.service = service;
    }

    record CreditorIdRequest(@Size(max = 35) String creditorId) {
    }

    record CreditorIdResponse(String creditorId,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "The managed bank accounts with a creditor identifier of their own, if any")
            List<AccountCreditorId> accounts) {
    }

    record AccountCreditorId(@Schema(requiredMode = RequiredMode.REQUIRED) long bankAccountId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String name, String creditorId) {
    }

    record SepaMandateRequest(
            @Schema(description = "Exactly one of leaseId and unitAccountId (creation only)") Long leaseId,
            Long unitAccountId,
            @NotBlank @Size(max = 70) String debtorName,
            @NotBlank @Size(max = 42) String iban,
            @Size(max = 11) String bic,
            @Schema(description = "Empty: the mandate waits for the signed form") LocalDate signedOn,
            @Schema(description = "Required for updates") Integer version) {

        MandateData data() {
            return new MandateData(debtorName, iban, bic, signedOn);
        }

        @Override
        public String toString() {
            return "SepaMandateRequest[redacted]";
        }
    }

    record SepaMandateResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            Long leaseId, Long unitAccountId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String debtorName,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "Full IBAN only with PERSONAL_DATA_READ, else the last four digits") String iban,
            String bic,
            @Schema(requiredMode = RequiredMode.REQUIRED) String reference,
            LocalDate signedOn,
            @Schema(requiredMode = RequiredMode.REQUIRED) MandateStatus status,
            LocalDate revokedOn, LocalDate lastUsedOn, String lastReturnReason,
            @Schema(description = "The signed form") Long documentId,
            BigDecimal notifiedAmount, LocalDate notifiedOn,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static SepaMandateResponse of(Mandate m, boolean personal) {
            String iban = personal ? m.data().iban() : "…" + m.data().iban().substring(m.data().iban().length() - 4);
            return new SepaMandateResponse(m.id(), m.debtor().leaseId(), m.debtor().unitAccountId(),
                    m.data().debtorName(), iban, personal ? m.data().bic() : null, m.reference(), m.data().signedOn(),
                    m.status(), m.revokedOn(), m.lastUsedOn(), m.lastReturnReason(), m.documentId(),
                    m.notifiedAmount(), m.notifiedOn(), m.version());
        }

        @Override
        public String toString() {
            return "SepaMandateResponse[id=" + id + ", redacted]";
        }
    }

    record SepaRevokeRequest(@NotNull Integer version, LocalDate revokedOn) {
    }

    record SepaVersionRequest(@NotNull Integer version) {
    }

    record DirectDebitRunRequest(
            @NotNull Long bankAccountId,
            @Schema(description = "The month, e.g. 2027-01") @NotNull @Pattern(regexp = "\\d{4}-\\d{2}") String month,
            @Schema(description = "At least two bank working days ahead") @NotNull LocalDate collectionDate,
            @Schema(description = "Also collect additional payments from statements") Boolean withStatements) {
    }

    record DirectDebitLineResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) long mandateId,
            Long leaseId, Long unitAccountId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String debtorName,
            @Schema(requiredMode = RequiredMode.REQUIRED) String mandateReference,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal amount,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean included,
            @Schema(requiredMode = RequiredMode.REQUIRED) String sequenceType,
            @Schema(requiredMode = RequiredMode.REQUIRED) LineStatus status,
            String returnReason,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "The amount was not announced 14 days before the collection") boolean notifyNeeded,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static DirectDebitLineResponse of(Line l, boolean notifyNeeded) {
            return new DirectDebitLineResponse(l.id(), l.mandateId(), l.debtor().leaseId(), l.debtor().unitAccountId(),
                    l.debtorName(), l.mandateReference(), l.amount(), l.included(), l.sequenceType(), l.status(),
                    l.returnReason(), notifyNeeded, l.version());
        }

        @Override
        public String toString() {
            return "DirectDebitLineResponse[id=" + id + ", redacted]";
        }
    }

    record DirectDebitRunResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) long bankAccountId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String bankAccountName,
            @Schema(requiredMode = RequiredMode.REQUIRED) String month,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate collectionDate,
            @Schema(requiredMode = RequiredMode.REQUIRED) RunStatus status,
            Instant fileCreatedAt,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal total,
            @Schema(requiredMode = RequiredMode.REQUIRED) int lineCount,
            @Schema(requiredMode = RequiredMode.REQUIRED) int returned,
            @Schema(description = "Only in the detail") List<DirectDebitLineResponse> lines,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static DirectDebitRunResponse of(Run r, List<DirectDebitLineResponse> lines) {
            return new DirectDebitRunResponse(r.id(), r.bankAccountId(), r.bankAccountName(),
                    YearMonth.from(r.month()).toString(), r.collectionDate(), r.status(), r.fileCreatedAt(), r.total(),
                    r.lines(), r.returned(), lines, r.version());
        }
    }

    record DirectDebitLineRequest(@NotNull Boolean included, @NotNull Integer version) {
    }

    record PreNotificationResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Lines whose debtors have no email address")
            List<Long> withoutEmail) {
    }

    // Creditor identifiers

    @GetMapping(ApiPaths.BASE + "/direct-debit/creditor-id")
    @Operation(operationId = "getCreditorId", summary = "The creditor identifier of the organization")
    CreditorIdResponse creditorId() {
        return new CreditorIdResponse(service.organizationCreditorId(), service.accounts().stream()
                .map(a -> new AccountCreditorId(a.id(), a.name(), a.creditorId())).toList());
    }

    @PutMapping(ApiPaths.BASE + "/direct-debit/creditor-id")
    @PreAuthorize(Permissions.ACCOUNTING_SETTINGS)
    @Operation(operationId = "setCreditorId", summary = "Set the creditor identifier of the organization")
    CreditorIdResponse setCreditorId(@Valid @RequestBody CreditorIdRequest request) {
        service.setOrganizationCreditorId(request.creditorId());
        return creditorId();
    }

    @PutMapping(ApiPaths.BASE + "/bank-accounts/{id}/creditor-id")
    @PreAuthorize(Permissions.ACCOUNTING_SETTINGS)
    @Operation(operationId = "setBankAccountCreditorId",
            summary = "A creditor identifier of its own for the account (e.g. of a WEG); empty: the organization's")
    ResponseEntity<Void> setAccountCreditorId(@PathVariable long id, @Valid @RequestBody CreditorIdRequest request) {
        service.setAccountCreditorId(id, request.creditorId());
        return ResponseEntity.noContent().build();
    }

    // Mandates

    @GetMapping(ApiPaths.BASE + "/leases/{leaseId}/sepa-mandates")
    @Operation(operationId = "listLeaseMandates", summary = "SEPA mandates of a lease, newest first")
    List<SepaMandateResponse> leaseMandates(@PathVariable long leaseId, UserAuthentication authentication) {
        return service.mandates(Debtor.lease(leaseId)).stream().map(m -> SepaMandateResponse.of(m,
                personal(authentication))).toList();
    }

    @GetMapping(ApiPaths.BASE + "/unit-accounts/{unitAccountId}/sepa-mandates")
    @Operation(operationId = "listUnitAccountMandates", summary = "SEPA mandates of a unit account, newest first")
    List<SepaMandateResponse> unitAccountMandates(@PathVariable long unitAccountId, UserAuthentication authentication) {
        return service.mandates(Debtor.unitAccount(unitAccountId)).stream().map(m -> SepaMandateResponse.of(m,
                personal(authentication))).toList();
    }

    @PostMapping(MANDATES)
    @PreAuthorize(Permissions.ACCOUNTING_WRITE)
    @Operation(operationId = "createMandate", summary = "Record a SEPA mandate for a lease or unit account")
    ResponseEntity<SepaMandateResponse> createMandate(@Valid @RequestBody SepaMandateRequest request,
            UserAuthentication authentication) {
        if ((request.leaseId() == null) == (request.unitAccountId() == null)) {
            throw new FieldValidationException("leaseId", "OneDebtor");
        }
        Debtor debtor = request.leaseId() != null ? Debtor.lease(request.leaseId())
                : Debtor.unitAccount(request.unitAccountId());
        long id = service.createMandate(debtor, request.data());
        return ResponseEntity.created(URI.create(MANDATES + "/" + id))
                .body(SepaMandateResponse.of(service.mandate(id), personal(authentication)));
    }

    @PutMapping(MANDATES + "/{id}")
    @PreAuthorize(Permissions.ACCOUNTING_WRITE)
    @Operation(operationId = "updateMandate", summary = "Change account holder, IBAN, BIC or signature date")
    SepaMandateResponse updateMandate(@PathVariable long id, @Valid @RequestBody SepaMandateRequest request,
            UserAuthentication authentication) {
        service.updateMandate(id, request.version() == null ? -1 : request.version(), request.data());
        return SepaMandateResponse.of(service.mandate(id), personal(authentication));
    }

    @PostMapping(MANDATES + "/{id}/revocation")
    @PreAuthorize(Permissions.ACCOUNTING_WRITE)
    @Operation(operationId = "revokeMandate", summary = "Revoke a mandate; it is not used any more")
    SepaMandateResponse revoke(@PathVariable long id, @Valid @RequestBody SepaRevokeRequest request,
            UserAuthentication authentication) {
        service.revoke(id, request.version(), request.revokedOn());
        return SepaMandateResponse.of(service.mandate(id), personal(authentication));
    }

    @PostMapping(MANDATES + "/{id}/reactivation")
    @PreAuthorize(Permissions.ACCOUNTING_WRITE)
    @Operation(operationId = "reactivateMandate", summary = "Use a mandate suspended after a returned debit again")
    SepaMandateResponse reactivate(@PathVariable long id, @Valid @RequestBody SepaVersionRequest request,
            UserAuthentication authentication) {
        service.reactivate(id, request.version());
        return SepaMandateResponse.of(service.mandate(id), personal(authentication));
    }

    @GetMapping(path = MANDATES + "/{id}/form.pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    @PreAuthorize("hasAnyAuthority('ACCOUNTING_WRITE', 'PERSONAL_DATA_READ')")
    @Operation(operationId = "downloadMandateForm", summary = "The mandate form with pre-notification to sign",
            responses = @ApiResponse(responseCode = "200", content = @Content(
                    mediaType = MediaType.APPLICATION_PDF_VALUE, schema = @Schema(type = "string", format = "binary"))))
    ResponseEntity<byte[]> form(@PathVariable long id) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename("SEPA-Mandat-" + service.mandate(id).reference() + ".pdf").build().toString())
                .body(service.mandateForm(id));
    }

    @PostMapping(path = MANDATES + "/{id}/signed", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(Permissions.ACCOUNTING_WRITE)
    @Operation(operationId = "uploadSignedMandate", summary = "Store the signed mandate form")
    SepaMandateResponse signed(@PathVariable long id, @RequestPart("file") MultipartFile file,
            UserAuthentication authentication) {
        try {
            service.uploadSigned(id, file.getOriginalFilename(), file.getBytes());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return SepaMandateResponse.of(service.mandate(id), personal(authentication));
    }

    // Runs

    @GetMapping(RUNS)
    @Operation(operationId = "listDirectDebitRuns", summary = "Direct debit runs, newest month first")
    PageResponse<DirectDebitRunResponse> runs(@ParameterObject PageQuery query) {
        return service.runs(query).map(r -> DirectDebitRunResponse.of(r, null));
    }

    @PostMapping(RUNS)
    @PreAuthorize(Permissions.ACCOUNTING_WRITE)
    @Operation(operationId = "createDirectDebitRun",
            summary = "A draft run with the charges due in the month of every active mandate of the account")
    ResponseEntity<DirectDebitRunResponse> createRun(@Valid @RequestBody DirectDebitRunRequest request) {
        long id = service.createRun(request.bankAccountId(), YearMonth.parse(request.month()),
                request.collectionDate(), Boolean.TRUE.equals(request.withStatements()));
        return ResponseEntity.created(URI.create(RUNS + "/" + id)).body(detail(id));
    }

    @GetMapping(RUNS + "/{id}")
    @Operation(operationId = "getDirectDebitRun", summary = "A run with its lines")
    DirectDebitRunResponse run(@PathVariable long id) {
        return detail(id);
    }

    @DeleteMapping(RUNS + "/{id}")
    @PreAuthorize(Permissions.ACCOUNTING_WRITE)
    @Operation(operationId = "deleteDirectDebitRun", summary = "Delete a draft run")
    ResponseEntity<Void> deleteRun(@PathVariable long id) {
        service.deleteRun(id);
        return ResponseEntity.noContent().build();
    }

    @PutMapping(RUNS + "/{id}/lines/{lineId}")
    @PreAuthorize(Permissions.ACCOUNTING_WRITE)
    @Operation(operationId = "updateDirectDebitLine", summary = "Include or leave out a line of a draft run")
    DirectDebitRunResponse updateLine(@PathVariable long id, @PathVariable long lineId,
            @Valid @RequestBody DirectDebitLineRequest request) {
        service.setIncluded(id, lineId, request.version(), request.included());
        return detail(id);
    }

    @PostMapping(RUNS + "/{id}/pre-notifications")
    @PreAuthorize(Permissions.ACCOUNTING_WRITE)
    @Operation(operationId = "sendDirectDebitPreNotifications",
            summary = "Email the pre-notification to every debtor whose amount was not announced")
    PreNotificationResponse preNotifications(@PathVariable long id) {
        return new PreNotificationResponse(service.sendPreNotifications(id).stream().map(Line::id).toList());
    }

    @PostMapping(RUNS + "/{id}/lines/{lineId}/notified")
    @PreAuthorize(Permissions.ACCOUNTING_WRITE)
    @Operation(operationId = "markDirectDebitLineNotified", summary = "The debtor was informed otherwise (letter)")
    DirectDebitRunResponse notified(@PathVariable long id, @PathVariable long lineId) {
        service.markNotified(id, lineId);
        return detail(id);
    }

    @PostMapping(path = RUNS + "/{id}/file", produces = MediaType.APPLICATION_XML_VALUE)
    @PreAuthorize(Permissions.ACCOUNTING_WRITE)
    @Operation(operationId = "createDirectDebitFile", summary = "Create the pain.008 file; the lines are fixed",
            responses = @ApiResponse(responseCode = "200", content = @Content(
                    mediaType = MediaType.APPLICATION_XML_VALUE, schema = @Schema(type = "string", format = "binary"))))
    ResponseEntity<byte[]> createFile(@PathVariable long id) {
        byte[] file = service.createFile(id);
        return xml(id, file);
    }

    @GetMapping(path = RUNS + "/{id}/file", produces = MediaType.APPLICATION_XML_VALUE)
    @Operation(operationId = "downloadDirectDebitFile", summary = "The pain.008 file of a created run",
            responses = @ApiResponse(responseCode = "200", content = @Content(
                    mediaType = MediaType.APPLICATION_XML_VALUE, schema = @Schema(type = "string", format = "binary"))))
    ResponseEntity<byte[]> file(@PathVariable long id) {
        return xml(id, service.file(id));
    }

    @PostMapping(RUNS + "/{id}/submission")
    @PreAuthorize(Permissions.ACCOUNTING_WRITE)
    @Operation(operationId = "markDirectDebitRunSubmitted", summary = "The file was uploaded in online banking")
    DirectDebitRunResponse submitted(@PathVariable long id, @Valid @RequestBody SepaVersionRequest request) {
        service.markSubmitted(id, request.version());
        return detail(id);
    }

    private ResponseEntity<byte[]> xml(long id, byte[] file) {
        Run run = service.run(id);
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_XML)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename("Lastschrift-" + YearMonth.from(run.month()) + "-" + run.id() + ".xml").build()
                        .toString())
                .body(file);
    }

    private DirectDebitRunResponse detail(long id) {
        List<Long> unnotified = service.unnotified(id).stream().map(Line::id).toList();
        return DirectDebitRunResponse.of(service.run(id), service.lines(id).stream()
                .map(l -> DirectDebitLineResponse.of(l, unnotified.contains(l.id()))).toList());
    }

    /** The full account details: for roles that see personal data or book payments (they see IBANs anyway). */
    private static boolean personal(UserAuthentication authentication) {
        return authentication != null && (authentication.user().has(Permission.PERSONAL_DATA_READ)
                || authentication.user().has(Permission.ACCOUNTING_WRITE));
    }
}
