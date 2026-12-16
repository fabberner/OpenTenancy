package org.opentenancy.tenancy;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.validation.EmailAddress;
import org.opentenancy.tenancy.ListingRepository.ApplicantStatus;
import org.opentenancy.tenancy.ListingRepository.Disclosure;
import org.opentenancy.tenancy.ListingRepository.DocumentKind;
import org.opentenancy.tenancy.ListingRepository.Employment;
import org.opentenancy.tenancy.ListingRepository.Enquiry;
import org.opentenancy.tenancy.ListingRepository.Pets;
import org.opentenancy.tenancy.PublicListingService.PublicApplication;
import org.opentenancy.tenancy.PublicListingService.PublicListing;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * Public pages of re-letting without login (requirement 180, ADR-054): the listing page with the application form
 * and the applicant's personal page. A token reaches only its listing or its own application; unknown tokens answer
 * 404, the application form always 202.
 */
@RestController
@Tag(name = "Public listings")
class PublicListingController {

    private static final String PUBLIC = ApiPaths.BASE + "/public";

    private final PublicListingService service;

    PublicListingController(PublicListingService service) {
        this.service = service;
    }

    record FactDto(@Schema(requiredMode = RequiredMode.REQUIRED) String label,
            @Schema(requiredMode = RequiredMode.REQUIRED) String value) {

        static List<FactDto> of(List<Map<String, String>> rows) {
            return rows.stream().map(r -> new FactDto(r.get("label"), r.get("value"))).toList();
        }
    }

    record PublicListingResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) String title,
            @Schema(requiredMode = RequiredMode.REQUIRED) String address,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<FactDto> facts,
            String description,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<String> features,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<Long> pictureIds,
            String viewingNote,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<FactDto> energy,
            @Schema(description = "Shown when mandatory energy details are missing") String energyWarning,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean subsidized,
            @Schema(requiredMode = RequiredMode.REQUIRED) String organization,
            String organizationEmail) {

        static PublicListingResponse of(PublicListing p) {
            var l = p.listing();
            return new PublicListingResponse(l.data().title(), l.unit().address(), FactDto.of(p.facts()),
                    l.data().description(), l.data().features(), l.data().pictureIds(), l.data().viewingNote(),
                    FactDto.of(p.energy()), p.energyWarning(), l.unit().subsidized(), p.organization(), p.email());
        }
    }

    record ListingApplicationRequest(
            @NotBlank @Size(max = 100) String firstName,
            @NotBlank @Size(max = 100) String lastName,
            @NotBlank @Email(regexp = EmailAddress.REGEXP) @Size(max = 254) String email,
            @Size(max = 40) String phone,
            @Schema(description = "Preferred viewing time") @Size(max = 200) String preferredTime,
            @Size(max = 2000) String message,
            @Schema(description = "Consent to the privacy notice (required)") boolean consent,
            @Schema(description = "Must stay empty (spam protection)") @Size(max = 200) String website) {

        @Override
        public String toString() {
            return "ListingApplicationRequest[redacted]";
        }
    }

    record PublicViewingDto(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) Instant startsAt,
            @Schema(requiredMode = RequiredMode.REQUIRED) Instant endsAt,
            String place,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean group,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean full) {
    }

    record PublicDocumentDto(@Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) DocumentKind kind,
            @Schema(requiredMode = RequiredMode.REQUIRED) String fileName) {
    }

    record PublicDisclosureDto(
            @Min(1) @Max(20) Integer adults,
            @Min(0) @Max(20) Integer children,
            @Schema(description = "Net household income per month")
            @DecimalMin("0") @Digits(integer = 8, fraction = 2) BigDecimal netIncome,
            Employment employment,
            Pets pets,
            @Schema(description = "Housing entitlement certificate; only for subsidized flats") Boolean wbs,
            LocalDate wbsValidUntil) {

        @Override
        public String toString() {
            return "PublicDisclosureDto[redacted]";
        }
    }

    record PublicApplicationResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) PublicListingResponse listing,
            @Schema(requiredMode = RequiredMode.REQUIRED) ApplicantStatus status,
            @Schema(requiredMode = RequiredMode.REQUIRED) String firstName,
            @Schema(requiredMode = RequiredMode.REQUIRED) String lastName,
            @Schema(description = "The booked viewing") Long viewingId,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<PublicViewingDto> viewings,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Stage 2 is asked") boolean disclosureOpen,
            PublicDisclosureDto disclosure,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Stage 3 is asked") boolean documentsOpen,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<PublicDocumentDto> documents) {

        static PublicApplicationResponse of(PublicApplication p) {
            var a = p.applicant();
            var d = a.disclosure();
            return new PublicApplicationResponse(PublicListingResponse.of(p.listing()), a.status(),
                    a.enquiry().firstName(), a.enquiry().lastName(), a.viewingId(),
                    p.viewings().stream().map(v -> new PublicViewingDto(v.id(), v.startsAt(), v.endsAt(), v.place(),
                            v.capacity() > 1, v.full())).toList(),
                    p.disclosureOpen(),
                    a.disclosedAt() == null ? null : new PublicDisclosureDto(d.adults(), d.children(), d.netIncome(),
                            d.employment(), d.pets(), d.wbs(), d.wbsValidUntil()),
                    p.documentsOpen(),
                    p.documents().stream().map(doc -> new PublicDocumentDto(doc.id(), doc.kind(), doc.fileName()))
                            .toList());
        }

        @Override
        public String toString() {
            return "PublicApplicationResponse[redacted]";
        }
    }

    record BookingRequest(@Schema(description = "Empty: cancel the booking") Long viewingId) {
    }

    record UploadResponse(@Schema(requiredMode = RequiredMode.REQUIRED) long id) {
    }

    @GetMapping(PUBLIC + "/listings/{token}")
    @Operation(operationId = "getPublicListing",
            summary = "The public listing page; 404 when unknown or no longer available")
    ResponseEntity<PublicListingResponse> listing(@PathVariable String token, HttpServletRequest request) {
        return service.listing(token, request.getRemoteAddr()).map(PublicListingResponse::of)
                .map(r -> ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(r))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping(path = PUBLIC + "/listings/{token}/pictures/{id}", produces = MediaType.ALL_VALUE)
    @Operation(operationId = "getPublicListingPicture", summary = "A picture of the public listing (used as img src)",
            responses = @ApiResponse(responseCode = "200", content = @Content(
                    mediaType = MediaType.ALL_VALUE, schema = @Schema(type = "string", format = "binary"))))
    ResponseEntity<byte[]> picture(@PathVariable String token, @PathVariable long id, HttpServletRequest request) {
        return service.picture(token, id, request.getRemoteAddr())
                .map(f -> ResponseEntity.ok().contentType(MediaType.parseMediaType(f.mimeType()))
                        .cacheControl(CacheControl.noStore()).body(f.content()))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PostMapping(PUBLIC + "/listings/{token}/applications")
    @Operation(operationId = "applyForListing",
            summary = "Stage 1: the enquiry; always 202, the personal link comes by email")
    ResponseEntity<Void> apply(@PathVariable String token, @Valid @RequestBody ListingApplicationRequest body,
            HttpServletRequest request) {
        service.apply(token, new Enquiry(body.firstName().strip(), body.lastName().strip(), body.email().strip(),
                blank(body.phone()), blank(body.message()), blank(body.preferredTime())), body.consent(),
                body.website(), request.getRemoteAddr());
        return ResponseEntity.status(HttpStatus.ACCEPTED).build();
    }

    @GetMapping(PUBLIC + "/applications/{token}")
    @Operation(operationId = "getPublicApplication", summary = "The applicant's personal page")
    ResponseEntity<PublicApplicationResponse> application(@PathVariable String token, HttpServletRequest request) {
        return service.application(token, request.getRemoteAddr()).map(PublicApplicationResponse::of)
                .map(r -> ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(r))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PutMapping(PUBLIC + "/applications/{token}/disclosure")
    @Operation(operationId = "savePublicDisclosure", summary = "Stage 2: the self-disclosure, when it is asked")
    ResponseEntity<Void> disclose(@PathVariable String token, @Valid @RequestBody PublicDisclosureDto body,
            HttpServletRequest request) {
        if (body.adults() == null || body.netIncome() == null || body.employment() == null || body.pets() == null) {
            throw new org.opentenancy.shared.api.FieldValidationException("disclosure", "NotNull");
        }
        service.disclose(token, new Disclosure(body.adults(), body.children() == null ? 0 : body.children(),
                body.netIncome(), body.employment(), body.pets(), body.wbs(), body.wbsValidUntil()),
                request.getRemoteAddr());
        return ResponseEntity.noContent().build();
    }

    @PostMapping(path = PUBLIC + "/applications/{token}/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(operationId = "uploadPublicApplicationDocument",
            summary = "Stage 3: a proof (PDF, JPEG, PNG, at most 10 MB, 10 files)")
    UploadResponse upload(@PathVariable String token, @RequestParam @NotNull DocumentKind kind,
            @RequestPart("file") MultipartFile file, HttpServletRequest request) {
        try {
            return new UploadResponse(service.upload(token, kind, file.getOriginalFilename(), file.getBytes(),
                    request.getRemoteAddr()));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @PutMapping(PUBLIC + "/applications/{token}/viewing")
    @Operation(operationId = "bookPublicViewing", summary = "Book a viewing slot, move or cancel the booking")
    ResponseEntity<Void> book(@PathVariable String token, @Valid @RequestBody BookingRequest body,
            HttpServletRequest request) {
        service.book(token, body.viewingId(), request.getRemoteAddr());
        return ResponseEntity.noContent().build();
    }

    @PostMapping(PUBLIC + "/applications/{token}/withdrawal")
    @Operation(operationId = "withdrawPublicApplication",
            summary = "Withdraw the application; the data is deleted after 30 days")
    ResponseEntity<Void> withdraw(@PathVariable String token, HttpServletRequest request) {
        service.withdraw(token, request.getRemoteAddr());
        return ResponseEntity.noContent().build();
    }

    private static String blank(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
