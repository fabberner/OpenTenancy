package org.opentenancy.portal;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import org.opentenancy.accounting.ChargeType;
import org.opentenancy.accounting.MissingRent.MissingCharge;
import org.opentenancy.accounting.PortalRentAccountQuery.Account;
import org.opentenancy.accounting.PortalRentAccountQuery.Entry;
import org.opentenancy.accounting.PortalRentAccountQuery.EntryKind;
import org.opentenancy.contacts.ContactKind;
import org.opentenancy.contacts.PortalContactQuery.Channels;
import org.opentenancy.contacts.PortalContactQuery.Profile;
import org.opentenancy.contacts.Salutation;
import org.opentenancy.documents.DocumentCategory;
import org.opentenancy.documents.PortalDocuments.SharedContent;
import org.opentenancy.documents.PortalDocuments.SharedDocument;
import org.opentenancy.documents.PortalDocuments;
import org.opentenancy.portal.PortalService.LeaseView;
import org.opentenancy.portal.PortalService.Me;
import org.opentenancy.portal.PortalService.ProfileView;
import org.opentenancy.portal.PortalService.Report;
import org.opentenancy.portal.PortalService.TicketDetails;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.tour.TourState;
import org.opentenancy.shared.validation.EmailAddress;
import org.opentenancy.shared.validation.PhoneNumber;
import org.opentenancy.shared.validation.PhoneNumbers;
import org.opentenancy.tenancy.DepositType;
import org.opentenancy.tenancy.LeaseStatus;
import org.opentenancy.tenancy.LeaseUsage;
import org.opentenancy.tenancy.RentComponentType;
import org.opentenancy.tickets.PortalTickets.PortalTicket;
import org.opentenancy.tickets.PortalTickets.PortalTicketEvent;
import org.opentenancy.tickets.TicketEventType;
import org.opentenancy.tickets.TicketStatus;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * The portal API for tenants (requirement 027, ADR-019): reachable only with the role PORTAL. Responses are portal
 * read models without internal fields; every endpoint is covered by {@code PortalIsolationIntegrationTest}.
 */
@RestController
@RequestMapping(ApiPaths.BASE + "/portal")
@Tag(name = "Portal")
class PortalController {

    private static final int MAX_EMAIL = 200;

    private final PortalService service;
    private final PortalRequestService requests;
    private final PortalDevelopmentService development;

    PortalController(PortalService service, PortalRequestService requests, PortalDevelopmentService development) {
        this.requests = requests;
        this.service = service;
        this.development = development;
    }

    record PortalMeResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) String displayName,
            @Schema(requiredMode = RequiredMode.REQUIRED) String organizationName,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Has (or had) a lease as tenant")
            boolean tenant,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Owns (or owned) a property or unit")
            boolean owner,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Interactive tour (requirement 052)")
            TourState tour,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "Sees the page Development of the owner portal (requirement 073)")
            boolean development,
            @Schema(description = "Portal language (de, en): the correspondence language of the contact; empty until "
                    + "chosen (requirement 087)")
            String language,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "Language of the organization (de, en), the default without a choice")
            String organizationLanguage,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "Minutes without activity until the automatic logout (requirement 113)")
            int sessionTimeoutMinutes,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Colour scheme of the organization "
                    + "(requirement 126)") String colourScheme) {

        static PortalMeResponse of(Me me, boolean development) {
            return new PortalMeResponse(me.displayName(), me.organizationName(), me.tenant(), me.owner(), me.tour(),
                    development, me.language(), me.organizationLanguage(), me.sessionTimeoutMinutes(),
                    me.colourScheme());
        }

        @Override
        public String toString() {
            return "PortalMeResponse[redacted]";
        }
    }

    record PortalUnitResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long unitId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = RequiredMode.REQUIRED) String type,
            @Schema(requiredMode = RequiredMode.REQUIRED) long buildingId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String buildingName,
            BigDecimal areaSqm) {
    }

    record PortalRentComponentResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) RentComponentType type,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal amount) {
    }

    record PortalDepositResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) DepositType type,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal amount,
            LocalDate receivedDate) {
    }

    record PortalBuildingResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long buildingId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String name) {
    }

    record PortalLeaseResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(description = "Payment reference, e.g. M-000123") String reference,
            @Schema(requiredMode = RequiredMode.REQUIRED) String propertyName,
            @Schema(requiredMode = RequiredMode.REQUIRED) LeaseUsage usage,
            @Schema(requiredMode = RequiredMode.REQUIRED) LeaseStatus status,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate startDate,
            LocalDate endDate,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<PortalUnitResponse> units,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "The rent valid today")
            List<PortalRentComponentResponse> rent,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal rentTotal,
            PortalDepositResponse deposit,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Common areas for damage reports")
            List<PortalBuildingResponse> buildings) {

        static PortalLeaseResponse of(LeaseView view) {
            var l = view.lease();
            return new PortalLeaseResponse(l.id(), l.reference(), l.propertyName(), l.usage(), l.status(),
                    l.startDate(), l.endDate(),
                    l.units().stream().map(u -> new PortalUnitResponse(u.unitId(), u.name(), u.type(), u.buildingId(),
                            u.buildingName(), u.areaSqm())).toList(),
                    l.rent().stream().map(c -> new PortalRentComponentResponse(c.type(), c.amount())).toList(),
                    l.rentTotal(),
                    l.deposit() == null ? null : new PortalDepositResponse(l.deposit().type(), l.deposit().amount(),
                            l.deposit().receivedDate()),
                    view.buildings().stream().map(b -> new PortalBuildingResponse(b.buildingId(), b.name())).toList());
        }
    }

    record PortalAccountEntryResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) EntryKind kind,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Due date or booking date") LocalDate date,
            ChargeType chargeType,
            RentComponentType rentComponentType,
            LocalDate periodFrom,
            LocalDate periodTo,
            String description,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal amount,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Open after this line; negative is credit")
            BigDecimal balance) {

        static PortalAccountEntryResponse of(Entry e) {
            return new PortalAccountEntryResponse(e.kind(), e.date(), e.chargeType(), e.rentComponentType(),
                    e.periodFrom(), e.periodTo(), e.description(), e.amount(), e.balance());
        }
    }

    record PortalAccountResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal charged,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal paid,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Charged minus paid; negative is credit")
            BigDecimal balance,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Newest first")
            List<PortalAccountEntryResponse> entries) {

        static PortalAccountResponse of(Account a) {
            return new PortalAccountResponse(a.charged(), a.paid(), a.balance(),
                    a.entries().stream().map(PortalAccountEntryResponse::of).toList());
        }
    }

    record PortalMissingChargeResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) ChargeType chargeType,
            RentComponentType rentComponentType,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Start of the charged period") LocalDate periodFrom,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate dueDate,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Still open") BigDecimal amount) {
    }

    record PortalMissingRentResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal total,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Oldest first") List<PortalMissingChargeResponse> charges) {

        static PortalMissingRentResponse of(List<MissingCharge> missing) {
            return new PortalMissingRentResponse(
                    missing.stream().map(MissingCharge::open).reduce(BigDecimal.ZERO, BigDecimal::add),
                    missing.stream().map(m -> new PortalMissingChargeResponse(m.type(), m.rentComponentType(),
                            m.periodFrom(), m.dueDate(), m.open())).toList());
        }
    }

    record PortalDocumentResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            Long leaseId,
            Long ticketId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String fileName,
            @Schema(requiredMode = RequiredMode.REQUIRED) String mimeType,
            @Schema(requiredMode = RequiredMode.REQUIRED) long sizeBytes,
            @Schema(requiredMode = RequiredMode.REQUIRED) DocumentCategory category,
            String description,
            @Schema(description = "When it was shared (UTC)") Instant sharedAt) {

        static PortalDocumentResponse of(SharedDocument d) {
            return new PortalDocumentResponse(d.id(), d.leaseId(), d.ticketId(), d.fileName(), d.mimeType(),
                    d.sizeBytes(), d.category(), d.description(), d.sharedAt());
        }

        @Override
        public String toString() {
            return "PortalDocumentResponse[id=" + id + ", redacted]";
        }
    }

    record PortalTicketResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "T-000001") String reference,
            @Schema(requiredMode = RequiredMode.REQUIRED) String propertyName,
            String buildingName,
            String unitName,
            @Schema(requiredMode = RequiredMode.REQUIRED) String title,
            String description,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean urgent,
            @Schema(requiredMode = RequiredMode.REQUIRED) TicketStatus status,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate reportedAt,
            Instant doneAt) {

        static PortalTicketResponse of(PortalTicket t) {
            return new PortalTicketResponse(t.id(), t.reference(), t.propertyName(), t.buildingName(), t.unitName(),
                    t.title(), t.description(), t.urgent(), t.status(), t.reportedAt(), t.doneAt());
        }

        @Override
        public String toString() {
            return "PortalTicketResponse[id=" + id + ", redacted]";
        }
    }

    record PortalTicketEventResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) TicketEventType type,
            String text,
            TicketStatus oldStatus,
            TicketStatus newStatus,
            @Schema(requiredMode = RequiredMode.REQUIRED) Instant createdAt,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Written by the reporter")
            boolean own) {

        static PortalTicketEventResponse of(PortalTicketEvent e) {
            return new PortalTicketEventResponse(e.id(), e.type(), e.text(),
                    e.oldStatus() == null ? null : TicketStatus.valueOf(e.oldStatus()),
                    e.newStatus() == null ? null : TicketStatus.valueOf(e.newStatus()), e.createdAt(), e.own());
        }

        @Override
        public String toString() {
            return "PortalTicketEventResponse[id=" + id + ", redacted]";
        }
    }

    record PortalTicketDetailsResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) PortalTicketResponse ticket,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Oldest first")
            List<PortalTicketEventResponse> events,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<PortalDocumentResponse> photos,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "More photos can be added")
            boolean photosLeft) {

        static PortalTicketDetailsResponse of(TicketDetails d) {
            return new PortalTicketDetailsResponse(PortalTicketResponse.of(d.ticket()),
                    d.events().stream().map(PortalTicketEventResponse::of).toList(),
                    d.photos().stream().map(PortalDocumentResponse::of).toList(),
                    !d.ticket().status().isClosed() && d.photos().size() < PortalDocuments.MAX_PHOTOS);
        }
    }

    record DamageReportRequest(
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Long leaseId,
            @Schema(description = "A unit of the lease; exactly one of unitId and buildingId") Long unitId,
            @Schema(description = "A building of the lease's property (common area)") Long buildingId,
            @NotBlank @Size(max = 200) String title,
            @Size(max = 4000) String description,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Boolean urgent,
            @Schema(description = "My contact details may be passed to the contractor (requirement 184)")
            Boolean contactConsent) {

        Report report() {
            return new Report(leaseId, unitId, buildingId, title.strip(),
                    description == null || description.isBlank() ? null : description.strip(), urgent,
                    Boolean.TRUE.equals(contactConsent));
        }

        @Override
        public String toString() {
            return "DamageReportRequest[leaseId=" + leaseId + ", redacted]";
        }
    }

    record PhotoForm(
            @Schema(requiredMode = RequiredMode.REQUIRED, type = "string", format = "binary")
            @NotNull MultipartFile file) {

        @Override
        public String toString() {
            return "PhotoForm[redacted]";
        }
    }

    record PortalCommentRequest(@NotBlank @Size(max = 4000) String text) {

        @Override
        public String toString() {
            return "PortalCommentRequest[redacted]";
        }
    }

    record PortalProfileResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) ContactKind kind,
            Salutation salutation,
            String academicTitle,
            String firstName,
            String lastName,
            String companyName,
            String email,
            String phoneLandline,
            String phoneMobile,
            @Schema(description = "Language of letters and emails: de or en; empty: the organization's")
            String correspondenceLanguage,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean notifyDocuments,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean notifyTickets,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Replies to requests and damage reports")
            boolean notifyReplies,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "New letters in the portal")
            boolean notifyLetters,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Requests for meter readings")
            boolean notifyReadings,
            @Schema(requiredMode = RequiredMode.REQUIRED) int contactVersion,
            @Schema(requiredMode = RequiredMode.REQUIRED) int accountVersion) {

        static PortalProfileResponse of(ProfileView v) {
            Profile p = v.profile();
            var s = v.switches();
            return new PortalProfileResponse(p.kind(), p.salutation(), p.academicTitle(), p.firstName(), p.lastName(),
                    p.companyName(), p.email(), p.phoneLandline(), p.phoneMobile(), p.correspondenceLanguage(),
                    s.documents(), s.tickets(), s.replies(), s.letters(), s.readings(), p.version(),
                    v.accountVersion());
        }

        @Override
        public String toString() {
            return "PortalProfileResponse[redacted]";
        }
    }

    record PortalProfileRequest(
            @Email(regexp = EmailAddress.REGEXP) @Size(max = MAX_EMAIL) String email,
            @Size(max = 30) @PhoneNumber String phoneLandline,
            @Size(max = 30) @PhoneNumber String phoneMobile,
            @Schema(description = "de or en; empty: the organization's language") @Pattern(regexp = "de|en")
            String correspondenceLanguage,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Boolean notifyDocuments,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Boolean notifyTickets,
            @Schema(description = "Replies to requests and damage reports; empty: unchanged") Boolean notifyReplies,
            @Schema(description = "New letters in the portal; empty: unchanged") Boolean notifyLetters,
            @Schema(description = "Requests for meter readings; empty: unchanged") Boolean notifyReadings,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Integer contactVersion,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Integer accountVersion) {

        Channels channels() {
            return new Channels(blankToNull(email), PhoneNumbers.normalize(blankToNull(phoneLandline)),
                    PhoneNumbers.normalize(blankToNull(phoneMobile)), blankToNull(correspondenceLanguage));
        }

        @Override
        public String toString() {
            return "PortalProfileRequest[redacted]";
        }
    }

    record PortalRequestRequest(
            @Schema(description = "The lease the request is about; the first current lease if empty") Long leaseId,
            @NotBlank @Size(max = 4000) String text) {

        @Override
        public String toString() {
            return "PortalRequestRequest[leaseId=" + leaseId + ", redacted]";
        }
    }

    @GetMapping("/me")
    @Operation(operationId = "getPortalMe", summary = "The logged-in portal user (requirement 027)")
    PortalMeResponse me(PortalAuthentication authentication) {
        String email = authentication.getToken().getClaimAsString("email");
        Me me = service.me(authentication,
                email == null || email.isBlank() || email.length() > 320 ? null : email.strip());
        return PortalMeResponse.of(me, me.owner() && development.available(authentication));
    }

    @Schema(name = "PortalTourRequest")
    record TourRequest(@Schema(requiredMode = RequiredMode.REQUIRED) @NotNull TourState state) {
    }

    @PutMapping("/me/tour")
    @Operation(operationId = "setPortalTour", summary = "Mark the portal tour as seen or postponed, or offer it again")
    @Transactional
    ResponseEntity<Void> setTour(@Valid @RequestBody TourRequest request, PortalAuthentication authentication) {
        service.setTour(authentication, request.state());
        return ResponseEntity.noContent().build();
    }

    @Schema(name = "PortalLanguageRequest")
    record LanguageRequest(
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "de or en") @NotNull @Pattern(regexp = "de|en")
            String language) {
    }

    @PutMapping("/me/language")
    @Operation(operationId = "setPortalLanguage",
            summary = "Store the portal language, which is the correspondence language of the contact (requirement 087)")
    @Transactional
    ResponseEntity<Void> setLanguage(@Valid @RequestBody LanguageRequest request,
            PortalAuthentication authentication) {
        service.setLanguage(authentication, request.language());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/leases")
    @Operation(operationId = "listPortalLeases", summary = "Leases of the portal user as tenant, newest first")
    List<PortalLeaseResponse> leases(PortalAuthentication authentication) {
        return service.leases(authentication).stream().map(PortalLeaseResponse::of).toList();
    }

    @GetMapping("/leases/{id}/account")
    @Operation(operationId = "getPortalLeaseAccount", summary = "Rent account of a lease of the portal user")
    PortalAccountResponse account(PortalAuthentication authentication, @PathVariable long id) {
        return PortalAccountResponse.of(service.account(authentication, id));
    }

    @GetMapping("/leases/{id}/missing-rent")
    @Operation(operationId = "getPortalMissingRent",
            summary = "Charges of a lease of the portal user that are unpaid after their due date and the days")
    PortalMissingRentResponse missingRent(PortalAuthentication authentication, @PathVariable long id) {
        return PortalMissingRentResponse.of(service.missingRent(authentication, id));
    }

    @GetMapping("/documents")
    @Operation(operationId = "listPortalDocuments", summary = "Documents shared with the portal user, newest first")
    PageResponse<PortalDocumentResponse> documents(PortalAuthentication authentication,
            @Valid @ParameterObject PageQuery query) {
        return service.documents(authentication, query).map(PortalDocumentResponse::of);
    }

    @GetMapping(path = "/documents/{id}/content", produces = MediaType.APPLICATION_OCTET_STREAM_VALUE)
    @Operation(operationId = "downloadPortalDocument", summary = "The file of a shared document",
            responses = @ApiResponse(responseCode = "200", content = @io.swagger.v3.oas.annotations.media.Content(
                    mediaType = MediaType.APPLICATION_OCTET_STREAM_VALUE,
                    schema = @Schema(type = "string", format = "binary"))))
    ResponseEntity<InputStreamResource> download(PortalAuthentication authentication, @PathVariable long id) {
        SharedContent content = service.content(authentication, id);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(content.mimeType()))
                .contentLength(content.sizeBytes())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(content.fileName(), StandardCharsets.UTF_8).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Security-Policy", "default-src 'none'; sandbox")
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(new InputStreamResource(content.stream()));
    }

    @GetMapping("/tickets")
    @Operation(operationId = "listPortalTickets", summary = "Damage reports of the portal user, newest first")
    List<PortalTicketResponse> tickets(PortalAuthentication authentication) {
        return service.tickets(authentication).stream().map(PortalTicketResponse::of).toList();
    }

    @GetMapping("/tickets/{id}")
    @Operation(operationId = "getPortalTicket", summary = "A damage report with its visible history and photos")
    PortalTicketDetailsResponse ticket(PortalAuthentication authentication, @PathVariable long id) {
        return PortalTicketDetailsResponse.of(service.ticket(authentication, id));
    }

    @PostMapping("/tickets")
    @Operation(operationId = "reportPortalDamage",
            summary = "Report damage in a unit of the lease or a common area (at most 10 per day)")
    ResponseEntity<PortalTicketDetailsResponse> report(PortalAuthentication authentication,
            @Valid @RequestBody DamageReportRequest request) {
        TicketDetails created = service.report(authentication, request.report());
        return ResponseEntity.created(URI.create(ApiPaths.BASE + "/portal/tickets/" + created.ticket().id()))
                .body(PortalTicketDetailsResponse.of(created));
    }

    @PostMapping(path = "/tickets/{id}/photos", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(operationId = "addPortalTicketPhoto",
            summary = "Add a photo (JPEG, PNG or GIF up to 10 MB, at most 5) to an open damage report",
            description = "The photo is stored re-encoded as JPEG without metadata (no location data).")
    ResponseEntity<PortalDocumentResponse> addPhoto(PortalAuthentication authentication, @PathVariable long id,
            @Valid @ModelAttribute PhotoForm form) {
        byte[] content;
        if (form.file().getSize() > PortalDocuments.MAX_PHOTO_BYTES) {
            throw new FieldValidationException("file", "FileSize");
        }
        try {
            content = form.file().getBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        SharedDocument photo = service.addPhoto(authentication, id, form.file().getOriginalFilename(), content);
        return ResponseEntity.created(URI.create(ApiPaths.BASE + "/portal/documents/" + photo.id()))
                .body(PortalDocumentResponse.of(photo));
    }

    @PostMapping("/tickets/{id}/comments")
    @Operation(operationId = "commentPortalTicket", summary = "Add a comment to an open damage report")
    PortalTicketDetailsResponse comment(PortalAuthentication authentication, @PathVariable long id,
            @Valid @RequestBody PortalCommentRequest request) {
        return PortalTicketDetailsResponse.of(service.comment(authentication, id, request.text().strip()));
    }

    @PostMapping("/tickets/{id}/not-done")
    @Operation(operationId = "objectPortalTicketDone",
            summary = "The repair the contractor reported done is not done (only while the ticket waits)")
    PortalTicketDetailsResponse notDone(PortalAuthentication authentication, @PathVariable long id,
            @Valid @RequestBody PortalCommentRequest request) {
        return PortalTicketDetailsResponse.of(service.notDone(authentication, id, request.text().strip()));
    }

    @GetMapping("/profile")
    @Operation(operationId = "getPortalProfile", summary = "Name, contact channels and notification settings")
    PortalProfileResponse profile(PortalAuthentication authentication) {
        return PortalProfileResponse.of(service.profile(authentication));
    }

    @PutMapping("/profile")
    @Operation(operationId = "updatePortalProfile",
            summary = "Change phone numbers, email address, correspondence language and notification settings")
    PortalProfileResponse updateProfile(PortalAuthentication authentication,
            @Valid @RequestBody PortalProfileRequest request) {
        var current = service.profile(authentication).switches();
        var switches = new PortalAccountRepository.Switches(request.notifyDocuments(), request.notifyTickets(),
                request.notifyReplies() != null ? request.notifyReplies() : current.replies(),
                request.notifyLetters() != null ? request.notifyLetters() : current.letters(),
                request.notifyReadings() != null ? request.notifyReadings() : current.readings());
        return PortalProfileResponse.of(service.updateProfile(authentication, request.channels(),
                request.contactVersion(), switches, request.accountVersion()));
    }

    @PostMapping("/profile/requests")
    @Operation(operationId = "sendPortalRequest",
            summary = "Send a free-text message to the management (an \"other request\", requirement 059)",
            deprecated = true, description = "Use POST /portal/requests with type OTHER.")
    ResponseEntity<Void> request(PortalAuthentication authentication,
            @Valid @RequestBody PortalRequestRequest request) {
        requests.submit(authentication, org.opentenancy.shared.request.RequestType.OTHER, request.leaseId(),
                null, null, tools.jackson.databind.node.JsonNodeFactory.instance.objectNode()
                        .put("text", request.text().strip()));
        return ResponseEntity.accepted().build();
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
