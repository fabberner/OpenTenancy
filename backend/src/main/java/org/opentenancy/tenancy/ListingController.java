package org.opentenancy.tenancy;

import java.math.BigDecimal;
import java.net.URI;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import org.opentenancy.organization.UserAuthentication;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.validation.EmailAddress;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.security.Permissions;
import org.opentenancy.shared.security.Permission;
import org.opentenancy.tenancy.ListingRepository.Applicant;
import org.opentenancy.tenancy.ListingRepository.ApplicantDocument;
import org.opentenancy.tenancy.ListingRepository.ApplicantStatus;
import org.opentenancy.tenancy.ListingRepository.DocumentKind;
import org.opentenancy.tenancy.ListingRepository.Employment;
import org.opentenancy.tenancy.ListingRepository.Energy;
import org.opentenancy.tenancy.ListingRepository.EnergyKind;
import org.opentenancy.tenancy.ListingRepository.Enquiry;
import org.opentenancy.tenancy.ListingRepository.Filter;
import org.opentenancy.tenancy.ListingRepository.Listing;
import org.opentenancy.tenancy.ListingRepository.ListingData;
import org.opentenancy.tenancy.ListingRepository.Pets;
import org.opentenancy.tenancy.ListingRepository.Status;
import org.opentenancy.tenancy.ListingRepository.Viewing;
import org.opentenancy.tenancy.ListingService.FurtherTenant;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Re-letting for staff (requirement 180): listings and applicants with MASTER_DATA_WRITE; the self-disclosure and
 * the proofs of applicants only with PERSONAL_DATA_READ (decision 506).
 */
@RestController
@Tag(name = "Re-letting")
class ListingController {

    private static final String LISTINGS = ApiPaths.BASE + "/listings";
    private static final String APPLICANTS = ApiPaths.BASE + "/applicants";

    private final ListingService service;

    ListingController(ListingService service) {
        this.service = service;
    }

    record EnergyDto(EnergyKind kind,
            @Schema(description = "kWh/(m²·a)") @DecimalMin("0") @Digits(integer = 5, fraction = 1) BigDecimal value,
            @Size(max = 100) String source,
            @Min(1600) @Max(2200) Integer year,
            @Pattern(regexp = "A\\+|A|B|C|D|E|F|G|H") String efficiencyClass) {

        Energy energy() {
            return new Energy(kind, value, source == null || source.isBlank() ? null : source.strip(), year,
                    efficiencyClass);
        }

        static EnergyDto of(Energy e) {
            return new EnergyDto(e.kind(), e.value(), e.source(), e.year(), e.efficiencyClass());
        }
    }

    record ListingRequest(
            @NotBlank @Size(max = 200) String title,
            @NotNull LocalDate availableFrom,
            @NotNull @DecimalMin("0") @Digits(integer = 10, fraction = 2) BigDecimal baseRent,
            @DecimalMin("0") @Digits(integer = 10, fraction = 2) BigDecimal utilityPrepayment,
            @DecimalMin("0") @Digits(integer = 10, fraction = 2) BigDecimal heatingPrepayment,
            @DecimalMin("0") @Digits(integer = 10, fraction = 2) BigDecimal deposit,
            @Size(max = 4000) String description,
            @Size(max = 30) List<@NotBlank @Size(max = 200) String> features,
            @Schema(description = "Pictures of the unit or property, in this order") @Size(max = 20)
            List<@NotNull Long> pictureIds,
            @Size(max = 1000) String viewingNote,
            @Valid EnergyDto energy,
            @Schema(description = "Required for updates") Integer version) {

        ListingData data() {
            return new ListingData(title.strip(), availableFrom, baseRent, utilityPrepayment, heatingPrepayment,
                    deposit, blank(description), features == null ? List.of() : features.stream().map(String::strip)
                            .toList(), pictureIds == null ? List.of() : pictureIds.stream().distinct().toList(),
                    blank(viewingNote), energy == null ? Energy.NONE : energy.energy());
        }
    }

    record ListingCreateRequest(@NotNull Long unitId, @NotNull @Valid ListingRequest listing) {
    }

    record ListingDataResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) String title,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate availableFrom,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal baseRent,
            BigDecimal utilityPrepayment, BigDecimal heatingPrepayment, BigDecimal deposit, String description,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<String> features,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<Long> pictureIds,
            String viewingNote,
            @Schema(requiredMode = RequiredMode.REQUIRED) EnergyDto energy,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "Energy details an ad must contain but are missing (§ 87 GEG)")
            List<String> missingEnergy) {

        static ListingDataResponse of(ListingData d) {
            return new ListingDataResponse(d.title(), d.availableFrom(), d.baseRent(), d.utilityPrepayment(),
                    d.heatingPrepayment(), d.deposit(), d.description(), d.features(), d.pictureIds(), d.viewingNote(),
                    EnergyDto.of(d.energy()), ListingService.missingEnergy(d.energy()));
        }
    }

    record ListingResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) long unitId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String unitName,
            @Schema(requiredMode = RequiredMode.REQUIRED) long propertyId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String propertyName,
            @Schema(requiredMode = RequiredMode.REQUIRED) String address,
            BigDecimal areaSqm, BigDecimal rooms, String floor,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean subsidized,
            @Schema(requiredMode = RequiredMode.REQUIRED) Status status,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Published online with a link") boolean online,
            @Schema(requiredMode = RequiredMode.REQUIRED) ListingDataResponse data,
            @Schema(description = "The draft lease of the selected applicant") Long leaseId,
            Instant letAt, Instant withdrawnAt,
            @Schema(requiredMode = RequiredMode.REQUIRED) Instant createdAt,
            @Schema(requiredMode = RequiredMode.REQUIRED) int applicants,
            @Schema(requiredMode = RequiredMode.REQUIRED) int openApplicants,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static ListingResponse of(Listing l) {
            var u = l.unit();
            return new ListingResponse(l.id(), u.unitId(), u.unitName(), u.propertyId(), u.propertyName(),
                    u.address(), u.areaSqm(), u.rooms(), u.floor(), u.subsidized(), l.status(), l.online(),
                    ListingDataResponse.of(l.data()), l.leaseId(), l.letAt(), l.withdrawnAt(), l.createdAt(),
                    l.applicants(), l.openApplicants(), l.version());
        }
    }

    record LinkResponse(@Schema(description = "Empty when the listing is not online") String link) {
    }

    record AdTextResponse(@Schema(requiredMode = RequiredMode.REQUIRED) String text) {
    }

    record ViewingRequest(@NotNull Instant startsAt, @NotNull Instant endsAt,
            @Schema(description = "1: single viewing; more: group viewing") @NotNull @Min(1) @Max(50)
            Integer capacity,
            @Size(max = 300) String place) {
    }

    record ViewingResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) long appointmentId,
            @Schema(requiredMode = RequiredMode.REQUIRED) Instant startsAt,
            @Schema(requiredMode = RequiredMode.REQUIRED) Instant endsAt,
            String place,
            @Schema(requiredMode = RequiredMode.REQUIRED) int capacity,
            @Schema(requiredMode = RequiredMode.REQUIRED) int booked,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean cancelled) {

        static ViewingResponse of(Viewing v) {
            return new ViewingResponse(v.id(), v.appointmentId(), v.startsAt(), v.endsAt(), v.place(), v.capacity(),
                    v.booked(), v.cancelled());
        }
    }

    record ApplicantRequest(
            @NotBlank @Size(max = 100) String firstName,
            @NotBlank @Size(max = 100) String lastName,
            @NotBlank @Email(regexp = EmailAddress.REGEXP) @Size(max = 254) String email,
            @Size(max = 40) String phone,
            @Size(max = 2000) String message) {

        @Override
        public String toString() {
            return "ApplicantRequest[redacted]";
        }
    }

    record InviteRequest(@NotNull @Size(min = 1, max = 200) List<@NotNull Long> applicantIds) {
    }

    record CountResponse(@Schema(requiredMode = RequiredMode.REQUIRED) int count) {
    }

    record ApplicantStatusRequest(@NotNull ApplicantStatus status, @NotNull Integer version) {
    }

    record ApplicantNotesRequest(@Size(max = 2000) String notes, @NotNull Integer version) {

        @Override
        public String toString() {
            return "ApplicantNotesRequest[redacted]";
        }
    }

    record DisclosureDto(Integer adults, Integer children,
            @Schema(description = "Net household income per month") BigDecimal netIncome, Employment employment,
            Pets pets, @Schema(description = "Only for subsidized units") Boolean wbs, LocalDate wbsValidUntil) {

        @Override
        public String toString() {
            return "DisclosureDto[redacted]";
        }
    }

    record ApplicantDocumentResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) DocumentKind kind,
            @Schema(requiredMode = RequiredMode.REQUIRED) String fileName,
            @Schema(requiredMode = RequiredMode.REQUIRED) long sizeBytes) {

        static ApplicantDocumentResponse of(ApplicantDocument d) {
            return new ApplicantDocumentResponse(d.id(), d.kind(), d.fileName(), d.sizeBytes());
        }

        @Override
        public String toString() {
            return "ApplicantDocumentResponse[id=" + id + ", redacted]";
        }
    }

    record ApplicantResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) long listingId,
            @Schema(requiredMode = RequiredMode.REQUIRED) ApplicantStatus status,
            @Schema(requiredMode = RequiredMode.REQUIRED) String firstName,
            @Schema(requiredMode = RequiredMode.REQUIRED) String lastName,
            @Schema(requiredMode = RequiredMode.REQUIRED) String email,
            String phone, String message, String preferredTime,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean byStaff,
            Long viewingId, Instant disclosureRequestedAt, Instant disclosedAt, Instant documentsRequestedAt,
            @Schema(description = "Only with PERSONAL_DATA_READ") DisclosureDto disclosure,
            @Schema(description = "Only with PERSONAL_DATA_READ") List<ApplicantDocumentResponse> documents,
            String notes, Long contactId, LocalDate deleteAfter,
            @Schema(requiredMode = RequiredMode.REQUIRED) Instant createdAt,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static ApplicantResponse of(Applicant a, boolean personal, List<ApplicantDocument> documents) {
            var e = a.enquiry();
            var d = a.disclosure();
            return new ApplicantResponse(a.id(), a.listingId(), a.status(), e.firstName(), e.lastName(), e.email(),
                    e.phone(), e.message(), e.preferredTime(), a.byStaff(), a.viewingId(), a.disclosureRequestedAt(),
                    a.disclosedAt(), a.documentsRequestedAt(),
                    personal && a.disclosedAt() != null ? new DisclosureDto(d.adults(), d.children(), d.netIncome(),
                            d.employment(), d.pets(), d.wbs(), d.wbsValidUntil()) : null,
                    personal ? documents.stream().map(ApplicantDocumentResponse::of).toList() : null, a.notes(),
                    a.contactId(), a.deleteAfter(), a.createdAt(), a.version());
        }

        @Override
        public String toString() {
            return "ApplicantResponse[id=" + id + ", status=" + status + ", redacted]";
        }
    }

    record SelectRequest(@Size(max = 5) List<@Valid @NotNull ApplicantRequest> furtherTenants) {
    }

    record SelectionResponse(@Schema(requiredMode = RequiredMode.REQUIRED) long leaseId,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<Long> contactIds) {
    }

    // Listings

    @GetMapping(ApiPaths.BASE + "/units/{unitId}/listing-defaults")
    @Operation(operationId = "getListingDefaults",
            summary = "Proposal for a new listing of the unit; 409 UNIT_NOT_AVAILABLE for a lease without end")
    ListingDataResponse defaults(@PathVariable long unitId) {
        return ListingDataResponse.of(service.defaults(unitId));
    }

    @GetMapping(LISTINGS)
    @Operation(operationId = "listListings", summary = "Listings, newest first")
    PageResponse<ListingResponse> list(@RequestParam(required = false) Long unitId,
            @RequestParam(required = false) Long propertyId, @RequestParam(required = false) Status status,
            @ParameterObject PageQuery query) {
        return service.list(new Filter(unitId, propertyId, status), query).map(ListingResponse::of);
    }

    @PostMapping(LISTINGS)
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "createListing", summary = "Prepare a listing of a vacant or terminated unit")
    ResponseEntity<ListingResponse> create(@Valid @RequestBody ListingCreateRequest request) {
        long id = service.create(request.unitId(), request.listing().data());
        return ResponseEntity.created(URI.create(LISTINGS + "/" + id)).body(ListingResponse.of(service.get(id)));
    }

    @GetMapping(LISTINGS + "/{id}")
    @Operation(operationId = "getListing", summary = "A listing")
    ListingResponse get(@PathVariable long id) {
        return ListingResponse.of(service.get(id));
    }

    @PutMapping(LISTINGS + "/{id}")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "updateListing", summary = "Change a listing")
    ListingResponse update(@PathVariable long id, @Valid @RequestBody ListingRequest request) {
        service.update(id, request.version() == null ? -1 : request.version(), request.data());
        return ListingResponse.of(service.get(id));
    }

    @PostMapping(LISTINGS + "/{id}/publication")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "publishListing", summary = "Publish online: a new public link")
    LinkResponse publish(@PathVariable long id) {
        return new LinkResponse(service.publish(id));
    }

    @DeleteMapping(LISTINGS + "/{id}/publication")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "stopListing", summary = "Stop: the link answers that the flat is no longer available")
    ResponseEntity<Void> stop(@PathVariable long id) {
        service.stop(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping(LISTINGS + "/{id}/link")
    @Operation(operationId = "getListingLink", summary = "The public link of a published listing")
    LinkResponse link(@PathVariable long id) {
        return new LinkResponse(service.link(id).orElse(null));
    }

    @PostMapping(LISTINGS + "/{id}/withdrawal")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "withdrawListing", summary = "Withdraw without letting; viewings are cancelled")
    ListingResponse withdraw(@PathVariable long id) {
        service.withdraw(id);
        return ListingResponse.of(service.get(id));
    }

    @GetMapping(LISTINGS + "/{id}/ad-text")
    @Operation(operationId = "getListingAdText", summary = "Plain ad text with the mandatory energy details")
    AdTextResponse adText(@PathVariable long id) {
        return new AdTextResponse(service.adText(id));
    }

    @GetMapping(path = LISTINGS + "/{id}/expose.pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    @Operation(operationId = "downloadListingExpose", summary = "The exposé as PDF",
            responses = @ApiResponse(responseCode = "200", content = @Content(
                    mediaType = MediaType.APPLICATION_PDF_VALUE, schema = @Schema(type = "string", format = "binary"))))
    ResponseEntity<byte[]> expose(@PathVariable long id) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(service.exposeFileName(id), java.nio.charset.StandardCharsets.UTF_8).build()
                        .toString())
                .body(service.expose(id));
    }

    // Viewings

    @GetMapping(LISTINGS + "/{id}/viewings")
    @Operation(operationId = "listListingViewings", summary = "Viewing slots with their bookings")
    List<ViewingResponse> viewings(@PathVariable long id) {
        return service.viewings(id).stream().map(ViewingResponse::of).toList();
    }

    @PostMapping(LISTINGS + "/{id}/viewings")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "offerListingViewing", summary = "Offer a viewing slot (single or group viewing)")
    List<ViewingResponse> offerViewing(@PathVariable long id, @Valid @RequestBody ViewingRequest request) {
        service.offerViewing(id, request.startsAt(), request.endsAt(), request.capacity(), request.place());
        return viewings(id);
    }

    @DeleteMapping(LISTINGS + "/{id}/viewings/{viewingId}")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "cancelListingViewing", summary = "Withdraw a viewing slot")
    List<ViewingResponse> cancelViewing(@PathVariable long id, @PathVariable long viewingId) {
        service.cancelViewing(id, viewingId);
        return viewings(id);
    }

    // Applicants

    @GetMapping(LISTINGS + "/{id}/applicants")
    @Operation(operationId = "listListingApplicants", summary = "Applicants of a listing in the order of arrival")
    List<ApplicantResponse> applicants(@PathVariable long id,
            UserAuthentication authentication) {
        boolean personal = personal(authentication);
        return service.applicants(id).stream().map(a -> ApplicantResponse.of(a, personal,
                personal ? service.documents(a.id()) : List.of())).toList();
    }

    @PostMapping(LISTINGS + "/{id}/applicants")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "createListingApplicant", summary = "Enter an applicant by hand; gets the link by email")
    ResponseEntity<ApplicantResponse> addApplicant(@PathVariable long id,
            @Valid @RequestBody ApplicantRequest request) {
        long applicantId = service.addApplicant(id, new Enquiry(request.firstName().strip(),
                request.lastName().strip(), request.email().strip(), blank(request.phone()), blank(request.message()),
                null));
        return ResponseEntity.created(URI.create(APPLICANTS + "/" + applicantId))
                .body(ApplicantResponse.of(service.applicant(applicantId), false, List.of()));
    }

    @PostMapping(LISTINGS + "/{id}/invitations")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "inviteListingApplicants", summary = "Invite applicants to book a viewing (email)")
    CountResponse invite(@PathVariable long id, @Valid @RequestBody InviteRequest request) {
        return new CountResponse(service.invite(id, request.applicantIds()));
    }

    @PostMapping(LISTINGS + "/{id}/rejections")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "sendListingRejections", summary = "Reject all open applicants by email, without reasons")
    CountResponse rejections(@PathVariable long id) {
        return new CountResponse(service.sendRejections(id));
    }

    @GetMapping(APPLICANTS + "/{id}")
    @Operation(operationId = "getApplicant", summary = "An applicant; self-disclosure and proofs with PERSONAL_DATA_READ")
    ApplicantResponse applicant(@PathVariable long id, UserAuthentication authentication) {
        boolean personal = personal(authentication);
        return ApplicantResponse.of(service.applicant(id), personal,
                personal ? service.documents(id) : List.of());
    }

    @GetMapping(APPLICANTS + "/{id}/link")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "getApplicantLink", summary = "The personal link of the applicant, to pass on")
    LinkResponse applicantLink(@PathVariable long id) {
        return new LinkResponse(service.applicantLink(id).orElse(null));
    }

    @PutMapping(APPLICANTS + "/{id}/status")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "setApplicantStatus", summary = "Viewed, shortlisted, rejected (without email) or new")
    ApplicantResponse status(@PathVariable long id, @Valid @RequestBody ApplicantStatusRequest request,
            UserAuthentication authentication) {
        service.setStatus(id, request.version(), request.status());
        return applicant(id, authentication);
    }

    @PutMapping(APPLICANTS + "/{id}/notes")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "setApplicantNotes", summary = "Internal notes on an applicant")
    ApplicantResponse notes(@PathVariable long id, @Valid @RequestBody ApplicantNotesRequest request,
            UserAuthentication authentication) {
        service.setNotes(id, request.version(), blank(request.notes()));
        return applicant(id, authentication);
    }

    @PostMapping(APPLICANTS + "/{id}/disclosure-request")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "requestApplicantDisclosure", summary = "Ask for the self-disclosure (after the viewing)")
    ApplicantResponse requestDisclosure(@PathVariable long id,
            UserAuthentication authentication) {
        service.requestDisclosure(id);
        return applicant(id, authentication);
    }

    @PostMapping(APPLICANTS + "/{id}/documents-request")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "requestApplicantDocuments", summary = "Ask the shortlisted applicant for proofs")
    ApplicantResponse requestDocuments(@PathVariable long id,
            UserAuthentication authentication) {
        service.requestDocuments(id);
        return applicant(id, authentication);
    }

    @GetMapping(path = APPLICANTS + "/{id}/documents/{documentId}", produces = MediaType.ALL_VALUE)
    @PreAuthorize(Permissions.PERSONAL_DATA_READ)
    @Operation(operationId = "downloadApplicantDocument", summary = "A proof of the applicant",
            responses = @ApiResponse(responseCode = "200", content = @Content(
                    mediaType = MediaType.ALL_VALUE, schema = @Schema(type = "string", format = "binary"))))
    ResponseEntity<byte[]> document(@PathVariable long id, @PathVariable long documentId) {
        var file = service.document(id, documentId);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(file.mimeType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(file.fileName(), java.nio.charset.StandardCharsets.UTF_8).build().toString())
                .body(file.content());
    }

    @PostMapping(APPLICANTS + "/{id}/selection")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "selectApplicant",
            summary = "Select: contacts and a draft lease with the listing's amounts; the listing is let")
    SelectionResponse select(@PathVariable long id, @Valid @RequestBody SelectRequest request) {
        var selection = service.select(id, request.furtherTenants() == null ? List.of()
                : request.furtherTenants().stream().map(t -> new FurtherTenant(t.firstName().strip(),
                        t.lastName().strip(), t.email().strip(), blank(t.phone()))).toList());
        return new SelectionResponse(selection.leaseId(), selection.contactIds());
    }

    private static boolean personal(UserAuthentication authentication) {
        return authentication != null && authentication.user().has(Permission.PERSONAL_DATA_READ);
    }

    private static String blank(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
