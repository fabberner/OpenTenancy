package org.opentenancy.tenancy;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.net.URI;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.opentenancy.organization.UserAuthentication;
import org.opentenancy.shared.address.Address;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.security.Permissions;
import org.opentenancy.tenancy.HandoverProtocol.Condition;
import org.opentenancy.tenancy.HandoverProtocol.HandoverKey;
import org.opentenancy.tenancy.HandoverProtocol.Item;
import org.opentenancy.tenancy.HandoverProtocol.KeyType;
import org.opentenancy.tenancy.HandoverProtocol.Kind;
import org.opentenancy.tenancy.HandoverProtocol.MeterEntry;
import org.opentenancy.tenancy.HandoverProtocol.Participant;
import org.opentenancy.tenancy.HandoverProtocol.Role;
import org.opentenancy.tenancy.HandoverProtocol.Room;
import org.opentenancy.tenancy.HandoverProtocol.Status;
import org.opentenancy.tenancy.HandoverRepository.Draft;
import org.opentenancy.tenancy.HandoverRepository.MeterValue;
import org.opentenancy.tenancy.HandoverRepository.Summary;
import org.opentenancy.tenancy.HandoverService.Problem;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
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

/** Handover protocols at move-in and move-out (requirement 020). Everyone reads; ADMIN and MANAGER record them. */
@RestController
@RequestMapping(ApiPaths.BASE)
@Tag(name = "Handover protocols")
class HandoverController {

    private static final String PNG_DATA_URL = "data:image/png;base64,";
    private static final String PROTOCOL = "/handover-protocols/{id}";

    private final HandoverService service;

    HandoverController(HandoverService service) {
        this.service = service;
    }

    record HandoverCreateRequest(
            @NotNull Kind kind,
            @Schema(description = "Default: start (move-in) or end (move-out) of the lease") LocalDate date) {
    }

    @Schema(name = "HandoverParticipant")
    record ParticipantDto(
            Long contactId,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotBlank @Size(max = 200) String name,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Role role,
            @Schema(description = "PNG as data URL (data:image/png;base64,…); kept until completion")
            String signature,
            Instant signedAt) {

        @Override
        public String toString() {
            return "ParticipantDto[role=" + role + ", redacted]";
        }
    }

    @Schema(name = "HandoverItem")
    record ItemDto(
            @Schema(description = "Set for stored items") Long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotBlank @Size(max = 100) String name,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Condition condition,
            @Size(max = 2000) String note,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Picture documents of the lease")
            @NotNull @Size(max = 20) List<Long> photoIds,
            @Schema(description = "Ticket created from this move-out defect") Long ticketId) {

        @Override
        public String toString() {
            return "ItemDto[id=" + id + ", condition=" + condition + ", redacted]";
        }
    }

    @Schema(name = "HandoverRoom")
    record RoomDto(
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotBlank @Size(max = 100) String name,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull @Size(max = 30) List<@Valid ItemDto> items) {
    }

    @Schema(name = "HandoverMeter")
    record MeterDto(
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Long meterId,
            String officialId,
            String type,
            String measurementUnit,
            String place,
            LocalDate lastReadingDate,
            BigDecimal lastReadingValue,
            @DecimalMin("0") @Digits(integer = 11, fraction = 3) BigDecimal value,
            @Schema(description = "Why there is no value") @Size(max = 200) String notReadableNote,
            Long meterReadingId) {
    }

    @Schema(name = "HandoverKey")
    record KeyDto(
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull KeyType type,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull @Min(0) @Max(99) Integer count,
            @Size(max = 200) String note) {
    }

    record HandoverRequest(
            @NotNull LocalDate date,
            @Size(max = 4000) String remarks,
            @Schema(description = "Move-out: the tenants' new address") @Valid Address forwardingAddress,
            @NotNull @Size(max = 20) List<@Valid ParticipantDto> participants,
            @NotNull @Size(max = 40) List<@Valid RoomDto> rooms,
            @NotNull @Size(max = 100) List<@Valid MeterDto> meters,
            @NotNull @Size(max = 20) List<@Valid KeyDto> keys,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Integer version) {

        Draft draft() {
            Map<Long, MeterValue> values = new LinkedHashMap<>();
            meters.forEach(m -> values.put(m.meterId(), new MeterValue(m.value(), blankToNull(m.notReadableNote()),
                    null)));
            return new Draft(date, blankToNull(remarks), forwardingAddress,
                    participants.stream().map(p -> new Participant(p.contactId(), p.name().strip(), p.role(),
                            signature(p.signature()), p.signature() == null ? null
                                    : p.signedAt() != null ? p.signedAt() : Instant.now())).toList(),
                    rooms.stream().map(r -> new Room(r.name().strip(), r.items().stream()
                            .map(i -> new Item(null, i.name().strip(), i.condition(), blankToNull(i.note()),
                                    i.photoIds(), null))
                            .toList())).toList(),
                    values,
                    keys.stream().map(k -> new HandoverKey(k.type(), k.count(), blankToNull(k.note()))).toList());
        }

        @Override
        public String toString() {
            return "HandoverRequest[date=" + date + ", redacted]";
        }
    }

    record HandoverResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) long leaseId,
            String leaseReference,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean propertyArchived,
            @Schema(requiredMode = RequiredMode.REQUIRED) Kind kind,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate date,
            @Schema(requiredMode = RequiredMode.REQUIRED) Status status,
            String remarks,
            Address forwardingAddress,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean signedOnPaper,
            @Schema(description = "The PDF (contract document of the lease)") Long documentId,
            Instant completedAt,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<ParticipantDto> participants,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<RoomDto> rooms,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<MeterDto> meters,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<KeyDto> keys,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static HandoverResponse of(HandoverProtocol p) {
            return new HandoverResponse(p.id(), p.leaseId(), p.leaseReference(), p.propertyArchived(), p.kind(),
                    p.date(), p.status(), p.remarks(), p.forwardingAddress(), p.signedOnPaper(), p.documentId(),
                    p.completedAt(),
                    p.participants().stream().map(x -> new ParticipantDto(x.contactId(), x.name(), x.role(),
                            x.signature() == null ? null
                                    : PNG_DATA_URL + Base64.getEncoder().encodeToString(x.signature()),
                            x.signedAt())).toList(),
                    p.rooms().stream().map(r -> new RoomDto(r.name(), r.items().stream()
                            .map(i -> new ItemDto(i.id(), i.name(), i.condition(), i.note(), i.photoIds(),
                                    i.ticketId()))
                            .toList())).toList(),
                    p.meters().stream().map(HandoverResponse::meter).toList(),
                    p.keys().stream().map(k -> new KeyDto(k.type(), k.count(), k.note())).toList(),
                    p.version());
        }

        private static MeterDto meter(MeterEntry m) {
            return new MeterDto(m.meterId(), m.officialId(), m.type(), m.measurementUnit(), m.place(),
                    m.lastReadingDate(), m.lastReadingValue(), m.value(), m.notReadableNote(), m.meterReadingId());
        }

        @Override
        public String toString() {
            return "HandoverResponse[id=" + id + ", status=" + status + ", redacted]";
        }
    }

    record HandoverSummaryResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) Kind kind,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate date,
            @Schema(requiredMode = RequiredMode.REQUIRED) Status status,
            Long documentId,
            Instant completedAt,
            @Schema(requiredMode = RequiredMode.REQUIRED) int defects,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static HandoverSummaryResponse of(Summary s) {
            return new HandoverSummaryResponse(s.id(), s.kind(), s.date(), s.status(), s.documentId(),
                    s.completedAt(), s.defects(), s.version());
        }
    }

    record HandoverProblemResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "MeterMissing, NotSigned, or the meter reading rule (MonotonicReading, Unique …)")
            String code,
            Long meterId,
            @Schema(description = "The participant without signature") String participant) {
    }

    record HandoverCompletionRequest(
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Integer version,
            @Schema(description = "Print and sign on paper instead; the signed copy is uploaded afterwards")
            Boolean withoutSignatures) {
    }

    record HandoverVersionRequest(@Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Integer version) {
    }

    record HandoverPhotoResponse(@Schema(requiredMode = RequiredMode.REQUIRED) long documentId) {
    }

    record HandoverEmailResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Tenants who got no email")
            List<String> withoutEmail) {
    }

    @GetMapping("/leases/{leaseId}/handover-protocols")
    @Operation(operationId = "listHandoverProtocols", summary = "Handover protocols of the lease, newest first")
    List<HandoverSummaryResponse> list(@PathVariable long leaseId) {
        return service.list(leaseId).stream().map(HandoverSummaryResponse::of).toList();
    }

    @PostMapping("/leases/{leaseId}/handover-protocols")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "createHandoverProtocol",
            summary = "Start a protocol with the tenants, default rooms and the lease's meters")
    ResponseEntity<HandoverResponse> create(@PathVariable long leaseId,
            @Valid @RequestBody HandoverCreateRequest request, UserAuthentication authentication) {
        HandoverResponse created = HandoverResponse.of(service.create(leaseId, request.kind(), request.date(),
                authentication.user().userId()));
        return ResponseEntity.created(URI.create(ApiPaths.BASE + "/handover-protocols/" + created.id()))
                .body(created);
    }

    @GetMapping(PROTOCOL)
    @Operation(operationId = "getHandoverProtocol", summary = "One protocol with all its parts")
    HandoverResponse get(@PathVariable long id) {
        return HandoverResponse.of(service.get(id));
    }

    @PutMapping(PROTOCOL)
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "saveHandoverProtocol", summary = "Save the draft (replaces all its parts)")
    HandoverResponse save(@PathVariable long id, @Valid @RequestBody HandoverRequest request) {
        return HandoverResponse.of(service.save(id, request.version(), request.draft()));
    }

    @DeleteMapping(PROTOCOL)
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "deleteHandoverProtocol", summary = "Delete a draft")
    ResponseEntity<Void> delete(@PathVariable long id, @RequestParam int version) {
        service.delete(id, version);
        return ResponseEntity.noContent().build();
    }

    @PostMapping(path = PROTOCOL + "/photos", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "uploadHandoverPhoto",
            summary = "Store a photo as picture of the lease; add its ID to an item and save the draft")
    HandoverPhotoResponse photo(@PathVariable long id, @RequestPart("file") MultipartFile file) {
        try {
            return new HandoverPhotoResponse(service.photo(id, file.getOriginalFilename(), file.getBytes()));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @GetMapping(PROTOCOL + "/problems")
    @Operation(operationId = "listHandoverProblems",
            summary = "What prevents completion: missing or conflicting readings, missing signatures")
    List<HandoverProblemResponse> problems(@PathVariable long id) {
        return service.problems(id).stream()
                .map((Problem p) -> new HandoverProblemResponse(p.code(), p.meterId(), p.participant())).toList();
    }

    @PostMapping(PROTOCOL + "/completion")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "completeHandoverProtocol",
            summary = "Complete: meter readings, lease dates, forwarding address and the signed PDF")
    HandoverResponse complete(@PathVariable long id, @Valid @RequestBody HandoverCompletionRequest request) {
        return HandoverResponse.of(service.complete(id, request.version(),
                Boolean.TRUE.equals(request.withoutSignatures())));
    }

    @PostMapping(PROTOCOL + "/email")
    @PreAuthorize(Permissions.LETTER_WRITE)
    @Operation(operationId = "emailHandoverProtocol", summary = "Email the PDF to the current tenants")
    HandoverEmailResponse email(@PathVariable long id) {
        return new HandoverEmailResponse(service.email(id));
    }

    /** Decodes a PNG data URL; anything else is rejected. */
    static byte[] signature(String dataUrl) {
        if (dataUrl == null || dataUrl.isBlank()) {
            return null;
        }
        if (!dataUrl.startsWith(PNG_DATA_URL)) {
            throw new FieldValidationException("participants", "Signature");
        }
        try {
            return Base64.getDecoder().decode(dataUrl.substring(PNG_DATA_URL.length()));
        } catch (IllegalArgumentException _) {
            throw new FieldValidationException("participants", "Signature");
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
