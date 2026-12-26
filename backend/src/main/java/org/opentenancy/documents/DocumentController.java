package org.opentenancy.documents;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;

import org.opentenancy.documents.DocumentApi.DocumentListItemResponse;
import org.opentenancy.documents.DocumentApi.DocumentTextProgressResponse;
import org.opentenancy.documents.DocumentApi.DocumentTextResponse;
import org.opentenancy.documents.DocumentApi.DocumentResponse;
import org.opentenancy.documents.DocumentApi.DocumentUpdateRequest;
import org.opentenancy.documents.DocumentApi.DocumentUploadForm;
import org.opentenancy.documents.DocumentApi.PortalVisibilityRequest;
import org.opentenancy.documents.DocumentApi.TicketProposalResponse;
import org.opentenancy.documents.DocumentService.Content;
import org.opentenancy.documents.DocumentService.Upload;
import org.opentenancy.organization.UserAuthentication;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.security.Permission;
import org.opentenancy.shared.security.Permissions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Documents of properties, units, contacts, leases and tickets (requirements 005, 018). */
@RestController
@RequestMapping(ApiPaths.BASE)
@Tag(name = "Documents")
class DocumentController {

    private static final String PROPERTY_DOCUMENTS = "/properties/{propertyId}/documents";
    private static final String CONTACT_DOCUMENTS = "/contacts/{contactId}/documents";
    private static final String LEASE_DOCUMENTS = "/leases/{leaseId}/documents";
    private static final String TICKET_DOCUMENTS = "/tickets/{ticketId}/documents";
    private static final String DOCUMENT = "/documents/{id}";

    private final DocumentService service;
    private final DocumentTextService texts;
    private final Clock clock;

    DocumentController(DocumentService service, DocumentTextService texts, Clock clock) {
        this.texts = texts;
        this.service = service;
        this.clock = clock;
    }

    @GetMapping("/documents")
    @Operation(operationId = "listDocuments",
            summary = "All documents of the organization with what they belong to (contact documents only with PERSONAL_DATA_READ)",
            description = "Searches file name and description (q); filters by category and property (documents of the "
                    + "property, its units, leases and tickets) and upload day (from, to). Sortable by fileName, category, "
                    + "sizeBytes, createdAt.")
    PageResponse<DocumentListItemResponse> list(@RequestParam(required = false) DocumentCategory category,
            @RequestParam(required = false) Long propertyId,
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @Valid @ParameterObject PageQuery query,
            UserAuthentication authentication) {
        LocalDate today = today();
        return service.list(category, propertyId, maySeeContactDocuments(authentication), from, to, query)
                .map(entry -> DocumentListItemResponse.of(entry, today));
    }

    @GetMapping(PROPERTY_DOCUMENTS)
    @Operation(operationId = "listPropertyDocuments",
            summary = "Documents of the property and, with includeUnits, of its units; with unitId of that unit only",
            description = "Sortable by fileName, category, sizeBytes, createdAt.")
    PageResponse<DocumentResponse> listByProperty(@PathVariable long propertyId,
            @RequestParam(defaultValue = "true") boolean includeUnits,
            @RequestParam(required = false) Long unitId,
            @RequestParam(required = false) DocumentCategory category, @Valid @ParameterObject PageQuery query,
            UserAuthentication authentication) {
        LocalDate today = today();
        return service.listByProperty(propertyId, includeUnits, unitId, category,
                maySeeContactDocuments(authentication), query)
                .map(d -> DocumentResponse.of(d, today));
    }

    @GetMapping(CONTACT_DOCUMENTS)
    @PreAuthorize(Permissions.PERSONAL_DATA_READ)
    @Operation(operationId = "listContactDocuments", summary = "Documents of the contact (only with PERSONAL_DATA_READ)",
            description = "Sortable by fileName, category, sizeBytes, createdAt.")
    PageResponse<DocumentResponse> listByContact(@PathVariable long contactId,
            @RequestParam(required = false) DocumentCategory category, @Valid @ParameterObject PageQuery query) {
        LocalDate today = today();
        return service.listByContact(contactId, category, query).map(d -> DocumentResponse.of(d, today));
    }

    @GetMapping(LEASE_DOCUMENTS)
    @Operation(operationId = "listLeaseDocuments", summary = "Documents of the lease",
            description = "Sortable by fileName, category, sizeBytes, createdAt.")
    PageResponse<DocumentResponse> listByLease(@PathVariable long leaseId,
            @RequestParam(required = false) DocumentCategory category, @Valid @ParameterObject PageQuery query,
            UserAuthentication authentication) {
        LocalDate today = today();
        return service.listByLease(leaseId, category,
                maySeeContactDocuments(authentication), query).map(d -> DocumentResponse.of(d, today));
    }

    @GetMapping(TICKET_DOCUMENTS)
    @Operation(operationId = "listTicketDocuments", summary = "Documents (photos, letters) of the ticket",
            description = "Sortable by fileName, category, sizeBytes, createdAt.")
    PageResponse<DocumentResponse> listByTicket(@PathVariable long ticketId,
            @RequestParam(required = false) DocumentCategory category, @Valid @ParameterObject PageQuery query,
            UserAuthentication authentication) {
        LocalDate today = today();
        return service.listByTicket(ticketId, category,
                maySeeContactDocuments(authentication), query).map(d -> DocumentResponse.of(d, today));
    }

    @PostMapping(path = TICKET_DOCUMENTS, consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "uploadTicketDocument", summary = "Store a document (e.g. a photo) of the ticket")
    ResponseEntity<DocumentResponse> uploadForTicket(@PathVariable long ticketId,
            @Valid @ModelAttribute DocumentUploadForm form) {
        return created(service.upload(DocumentTarget.ticket(ticketId), upload(form), form.metadata()));
    }

    @PostMapping(path = LEASE_DOCUMENTS, consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "uploadLeaseDocument", summary = "Store a document of the lease")
    ResponseEntity<DocumentResponse> uploadForLease(@PathVariable long leaseId,
            @Valid @ModelAttribute DocumentUploadForm form) {
        return created(service.upload(DocumentTarget.lease(leaseId), upload(form), form.metadata()));
    }

    @PostMapping(path = PROPERTY_DOCUMENTS, consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "uploadPropertyDocument", summary = "Store a document of the property or of one of its units")
    ResponseEntity<DocumentResponse> uploadForProperty(@PathVariable long propertyId,
            @Valid @ModelAttribute DocumentUploadForm form) {
        return created(service.upload(DocumentTarget.property(propertyId, form.unitId()), upload(form),
                form.metadata()));
    }

    @PostMapping(path = CONTACT_DOCUMENTS, consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "uploadContactDocument", summary = "Store a document of the contact")
    ResponseEntity<DocumentResponse> uploadForContact(@PathVariable long contactId,
            @Valid @ModelAttribute DocumentUploadForm form) {
        return created(service.upload(DocumentTarget.contact(contactId), upload(form), form.metadata()));
    }

    @GetMapping(DOCUMENT)
    @Operation(operationId = "getDocument", summary = "Metadata of a document")
    DocumentResponse get(@PathVariable long id, UserAuthentication authentication) {
        return DocumentResponse.of(service.get(id, maySeeContactDocuments(authentication)), today());
    }

    @GetMapping(DOCUMENT + "/ticket-proposal")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "getDocumentTicketProposal",
            summary = "The prefill of a ticket made from the document (requirement 170)")
    TicketProposalResponse ticketProposal(@PathVariable long id, UserAuthentication authentication) {
        return TicketProposalResponse.of(service.ticketProposal(id, maySeeContactDocuments(authentication)));
    }

    @GetMapping(DOCUMENT + "/text")
    @Operation(operationId = "getDocumentText",
            summary = "The text of a document for reading and copying (requirement 167)")
    DocumentTextResponse text(@PathVariable long id, UserAuthentication authentication) {
        return DocumentTextResponse.of(texts.text(id, maySeeContactDocuments(authentication)));
    }

    @PostMapping(DOCUMENT + "/text/retry")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "retryDocumentText",
            summary = "Read the text of a document again after it failed (requirements 167, 168)")
    ResponseEntity<Void> retryText(@PathVariable long id, UserAuthentication authentication) {
        texts.retry(id, maySeeContactDocuments(authentication));
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/documents/text-progress")
    @PreAuthorize(Permissions.ORGANIZATION_ADMIN)
    @Operation(operationId = "getDocumentTextProgress",
            summary = "How far the texts of the documents are read (organization settings, requirement 167)")
    DocumentTextProgressResponse textProgress() {
        DocumentTextRepository.Progress p = texts.progress();
        return new DocumentTextProgressResponse(p.total(), p.done(), p.working(), p.failed(), p.skipped(),
                texts.ocrAvailable(), texts.ocrUnreachableSince().orElse(null));
    }

    @GetMapping(path = DOCUMENT + "/content", produces = MediaType.APPLICATION_OCTET_STREAM_VALUE)
    @Operation(operationId = "downloadDocument", summary = "The file of a document",
            responses = @ApiResponse(responseCode = "200", content = @io.swagger.v3.oas.annotations.media.Content(
                    mediaType = MediaType.APPLICATION_OCTET_STREAM_VALUE,
                    schema = @Schema(type = "string", format = "binary"))))
    ResponseEntity<InputStreamResource> download(@PathVariable long id, UserAuthentication authentication) {
        Content content = service.content(id, maySeeContactDocuments(authentication));
        Document document = content.document();
        // Always a download, never rendered as a page of this origin; the frontend opens previews as blobs.
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(document.mimeType()))
                .contentLength(document.sizeBytes())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(document.fileName(), StandardCharsets.UTF_8).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Security-Policy", "default-src 'none'; sandbox")
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(new InputStreamResource(content.stream()));
    }

    @PutMapping(DOCUMENT)
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "updateDocument", summary = "Change category, description and retention of a document")
    DocumentResponse update(@PathVariable long id, @Valid @RequestBody DocumentUpdateRequest request) {
        return DocumentResponse.of(service.update(id, request.version(), request.metadata()), today());
    }

    @PutMapping(DOCUMENT + "/portal-visibility")
    @PreAuthorize(Permissions.PORTAL_INVITE)
    @Operation(operationId = "setDocumentPortalVisibility",
            summary = "Share a document with tenants and/or owners in the portal or withdraw it (requirements 027, 032)")
    DocumentResponse setPortalVisibility(@PathVariable long id, @Valid @RequestBody PortalVisibilityRequest request,
            UserAuthentication authentication) {
        return DocumentResponse.of(service.setPortalAudience(id, request.version(), request.effective(),
                maySeeContactDocuments(authentication)), today());
    }

    @DeleteMapping(DOCUMENT)
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "deleteDocument", summary = "Delete a document and its file")
    ResponseEntity<Void> delete(@PathVariable long id, @RequestParam int version) {
        service.delete(id, version);
        return ResponseEntity.noContent().build();
    }

    private ResponseEntity<DocumentResponse> created(Document document) {
        return ResponseEntity.created(URI.create(ApiPaths.BASE + "/documents/" + document.id()))
                .body(DocumentResponse.of(document, today()));
    }

    private LocalDate today() {
        return LocalDate.now(clock);
    }

    private static Upload upload(DocumentUploadForm form) {
        return new Upload(form.file().getOriginalFilename(), form.file().getSize(), form.file());
    }

    /** Contact documents can contain sensitive personal data (decisions 10 and 71). */
    private static boolean maySeeContactDocuments(UserAuthentication authentication) {
        return authentication.user().has(Permission.PERSONAL_DATA_READ);
    }
}
