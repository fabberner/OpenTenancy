package org.opentenancy.property;

import java.net.URI;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.opentenancy.property.KeyRepository.EventKind;
import org.opentenancy.property.KeyRepository.HeldKey;
import org.opentenancy.property.KeyRepository.Holder;
import org.opentenancy.property.KeyRepository.KeyItem;
import org.opentenancy.property.KeyRepository.KeyKind;
import org.opentenancy.property.KeyRepository.KeyStatus;
import org.opentenancy.property.KeyRepository.KeyType;
import org.opentenancy.property.KeyRepository.KeyTypeData;
import org.opentenancy.property.KeyRepository.Lock;
import org.opentenancy.property.KeyRepository.LockingSystem;
import org.opentenancy.property.KeyRepository.LockingSystemData;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.security.Permissions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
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

/** The key register (requirement 176): read by all staff, written with MASTER_DATA_WRITE (decisions 478–481). */
@RestController
@Tag(name = "Keys")
class KeyController {

    private final KeyService service;

    KeyController(KeyService service) {
        this.service = service;
    }

    record LockingSystemRequest(@NotBlank @Size(max = 100) String name, @Size(max = 100) String manufacturer,
            @Size(max = 100) String systemNumber, @Size(max = 200) String securityCardLocation,
            @Size(max = 2000) String note, @Schema(description = "Required for updates") Integer version) {

        LockingSystemData data() {
            return new LockingSystemData(name.strip(), blank(manufacturer), blank(systemNumber),
                    blank(securityCardLocation), blank(note));
        }
    }

    record LockingSystemResponse(@Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) String name, String manufacturer, String systemNumber,
            String securityCardLocation, String note, @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static LockingSystemResponse of(LockingSystem s) {
            return new LockingSystemResponse(s.id(), s.data().name(), s.data().manufacturer(),
                    s.data().systemNumber(), s.data().securityCardLocation(), s.data().note(), s.version());
        }
    }

    record LockRequest(@NotBlank @Size(max = 100) String name, Long buildingId, Long unitId) {
    }

    record KeyTypeRequest(Long lockingSystemId, @NotBlank @Size(max = 100) String name, @NotNull KeyKind kind,
            @Size(max = 2000) String note, @Size(max = 50) List<@Valid @NotNull LockRequest> locks,
            @Schema(description = "New key types: number of keys to add") @Min(0) @Max(50) Integer count,
            @Schema(description = "Required for updates") Integer version) {

        KeyTypeData data() {
            return new KeyTypeData(lockingSystemId, name.strip(), kind, blank(note), locks == null ? List.of()
                    : locks.stream().map(l -> new Lock(l.name().strip(), l.buildingId(), l.unitId())).toList());
        }
    }

    record LockResponse(@Schema(requiredMode = RequiredMode.REQUIRED) String name, Long buildingId, Long unitId) {
    }

    record KeyItemResponse(@Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) long keyTypeId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String number,
            @Schema(requiredMode = RequiredMode.REQUIRED) KeyStatus status,
            Long leaseId, Long contactId, Long userId, @Schema(description = "Lease, contact, user or free name")
            String holder, LocalDate issuedOn, @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static KeyItemResponse of(KeyItem k) {
            return new KeyItemResponse(k.id(), k.keyTypeId(), k.number(), k.status(), k.holder().leaseId(),
                    k.holder().contactId(), k.holder().userId(), k.holderLabel(), k.issuedOn(), k.version());
        }

        @Override
        public String toString() {
            return "KeyItemResponse[id=" + id + ", redacted]";
        }
    }

    record KeyTypeResponse(@Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) long propertyId, Long lockingSystemId,
            String lockingSystemName, @Schema(requiredMode = RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = RequiredMode.REQUIRED) KeyKind kind, String note,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<LockResponse> locks,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<KeyItemResponse> keys,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static KeyTypeResponse of(KeyType t) {
            return new KeyTypeResponse(t.id(), t.propertyId(), t.data().lockingSystemId(), t.lockingSystemName(),
                    t.data().name(), t.data().kind(), t.data().note(), t.data().locks().stream()
                            .map(l -> new LockResponse(l.name(), l.buildingId(), l.unitId())).toList(),
                    t.keys().stream().map(KeyItemResponse::of).toList(), t.version());
        }
    }

    record KeyRegisterResponse(@Schema(requiredMode = RequiredMode.REQUIRED) List<LockingSystemResponse> systems,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<KeyTypeResponse> types) {
    }

    record AddKeysRequest(@NotNull @Min(1) @Max(50) Integer count) {
    }

    record IssueRequest(@NotEmpty List<@NotNull Long> keyIds,
            @Schema(description = "Exactly one holder") Long leaseId, Long contactId, Long userId,
            @Size(max = 200) String holderName, @Schema(description = "Default today") LocalDate date,
            @Size(max = 2000) String note,
            @Schema(description = "Store a key receipt PDF") Boolean receipt,
            @Schema(description = "PNG signature (base64), from the signature pad") @Size(max = 500_000)
            String signature) {

        @Override
        public String toString() {
            return "IssueRequest[keys=" + keyIds.size() + ", redacted]";
        }
    }

    record ReturnRequest(@NotEmpty List<@NotNull Long> keyIds, LocalDate date, @Size(max = 2000) String note,
            Boolean receipt, @Size(max = 500_000) String signature) {

        @Override
        public String toString() {
            return "ReturnRequest[keys=" + keyIds.size() + ", redacted]";
        }
    }

    record ReceiptResponse(@Schema(description = "The stored receipt") Long documentId) {
    }

    record LossRequest(LocalDate date, @Size(max = 2000) String note) {
    }

    record LossResponse(@Schema(requiredMode = RequiredMode.REQUIRED) List<String> affectedLocks,
            @Schema(requiredMode = RequiredMode.REQUIRED) String keyTypeName,
            @Schema(requiredMode = RequiredMode.REQUIRED) String number,
            @Schema(requiredMode = RequiredMode.REQUIRED) long propertyId) {
    }

    record FoundRequest(LocalDate date) {
    }

    record KeyEventResponse(@Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) long keyId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String number,
            @Schema(requiredMode = RequiredMode.REQUIRED) String keyTypeName,
            @Schema(requiredMode = RequiredMode.REQUIRED) EventKind kind,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate date, String holder, String note,
            Long documentId, String createdBy) {

        @Override
        public String toString() {
            return "KeyEventResponse[id=" + id + ", redacted]";
        }
    }

    record HeldKeyResponse(@Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) String number,
            @Schema(requiredMode = RequiredMode.REQUIRED) String keyTypeName,
            @Schema(requiredMode = RequiredMode.REQUIRED) KeyKind kind,
            @Schema(requiredMode = RequiredMode.REQUIRED) String propertyName, LocalDate issuedOn) {

        static HeldKeyResponse of(HeldKey k) {
            return new HeldKeyResponse(k.id(), k.number(), k.keyTypeName(), k.kind(), k.propertyName(),
                    k.issuedOn());
        }
    }

    record HandoverKeyOption(@Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) String number,
            @Schema(requiredMode = RequiredMode.REQUIRED) String keyTypeName) {
    }

    record HandoverKeysResponse(@Schema(requiredMode = RequiredMode.REQUIRED) boolean moveIn,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<HandoverKeyOption> available,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<Long> chosen,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "Move-out: keys of the lease not chosen, so not returned")
            List<HandoverKeyOption> notReturned) {
    }

    record HandoverKeysRequest(@NotNull List<@NotNull Long> keyIds) {
    }

    @GetMapping(ApiPaths.BASE + "/properties/{propertyId}/keys")
    @Operation(operationId = "getKeyRegister", summary = "Locking systems and key types with their keys")
    KeyRegisterResponse register(@PathVariable long propertyId) {
        return new KeyRegisterResponse(service.systems(propertyId).stream().map(LockingSystemResponse::of).toList(),
                service.types(propertyId).stream().map(KeyTypeResponse::of).toList());
    }

    @GetMapping(ApiPaths.BASE + "/properties/{propertyId}/key-events")
    @Operation(operationId = "listKeyEvents", summary = "Issues, returns and losses of the property, newest first")
    List<KeyEventResponse> events(@PathVariable long propertyId) {
        return service.events(propertyId).stream().map(e -> new KeyEventResponse(e.id(), e.keyItemId(), e.number(),
                e.keyTypeName(), e.kind(), e.date(), e.holderLabel(), e.note(), e.documentId(), e.createdBy()))
                .toList();
    }

    @PostMapping(ApiPaths.BASE + "/properties/{propertyId}/locking-systems")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "createLockingSystem", summary = "Record a locking system")
    ResponseEntity<LockingSystemResponse> createSystem(@PathVariable long propertyId,
            @Valid @RequestBody LockingSystemRequest request) {
        long id = service.createSystem(propertyId, request.data());
        LockingSystem system = service.systems(propertyId).stream().filter(s -> s.id() == id).findFirst()
                .orElseThrow();
        return ResponseEntity.created(URI.create(ApiPaths.BASE + "/locking-systems/" + id))
                .body(LockingSystemResponse.of(system));
    }

    @PutMapping(ApiPaths.BASE + "/locking-systems/{id}")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "updateLockingSystem", summary = "Change a locking system")
    ResponseEntity<Void> updateSystem(@PathVariable long id, @Valid @RequestBody LockingSystemRequest request) {
        if (request.version() == null) {
            throw new FieldValidationException("version", "NotNull");
        }
        service.updateSystem(id, request.version(), request.data());
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping(ApiPaths.BASE + "/locking-systems/{id}")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "deleteLockingSystem", summary = "Delete a locking system; its key types stay")
    ResponseEntity<Void> deleteSystem(@PathVariable long id, @RequestParam int version) {
        service.deleteSystem(id, version);
        return ResponseEntity.noContent().build();
    }

    @PostMapping(ApiPaths.BASE + "/properties/{propertyId}/key-types")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "createKeyType", summary = "Record a key type with its locks and keys")
    ResponseEntity<KeyTypeResponse> createType(@PathVariable long propertyId,
            @Valid @RequestBody KeyTypeRequest request) {
        long id = service.createType(propertyId, request.data(), request.count() == null ? 0 : request.count());
        return ResponseEntity.created(URI.create(ApiPaths.BASE + "/key-types/" + id))
                .body(KeyTypeResponse.of(service.type(id)));
    }

    @PutMapping(ApiPaths.BASE + "/key-types/{id}")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "updateKeyType", summary = "Change a key type and its locks")
    KeyTypeResponse updateType(@PathVariable long id, @Valid @RequestBody KeyTypeRequest request) {
        if (request.version() == null) {
            throw new FieldValidationException("version", "NotNull");
        }
        service.updateType(id, request.version(), request.data());
        return KeyTypeResponse.of(service.type(id));
    }

    @DeleteMapping(ApiPaths.BASE + "/key-types/{id}")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "deleteKeyType", summary = "Delete a key type without issued keys")
    ResponseEntity<Void> deleteType(@PathVariable long id, @RequestParam int version) {
        service.deleteType(id, version);
        return ResponseEntity.noContent().build();
    }

    @PostMapping(ApiPaths.BASE + "/key-types/{id}/keys")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "addKeys", summary = "Add numbered keys after the highest number")
    KeyTypeResponse addKeys(@PathVariable long id, @Valid @RequestBody AddKeysRequest request) {
        service.addKeys(id, request.count());
        return KeyTypeResponse.of(service.type(id));
    }

    @DeleteMapping(ApiPaths.BASE + "/keys/{id}")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "deleteKey", summary = "Delete a key that is not issued")
    ResponseEntity<Void> deleteKey(@PathVariable long id, @RequestParam int version) {
        service.deleteKey(id, version);
        return ResponseEntity.noContent().build();
    }

    @PostMapping(ApiPaths.BASE + "/keys/issue")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "issueKeys", summary = "Issue keys in stock to a lease, contact, user or person")
    ReceiptResponse issue(@Valid @RequestBody IssueRequest request, Locale locale) {
        Holder holder = new Holder(request.leaseId(), request.contactId(), request.userId(),
                blank(request.holderName()));
        return new ReceiptResponse(service.issue(request.keyIds(), holder, request.date(), blank(request.note()),
                Boolean.TRUE.equals(request.receipt()), blank(request.signature()), locale).documentId());
    }

    @PostMapping(ApiPaths.BASE + "/keys/return")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "returnKeys", summary = "Take issued keys back")
    ReceiptResponse giveBack(@Valid @RequestBody ReturnRequest request, Locale locale) {
        return new ReceiptResponse(service.giveBack(request.keyIds(), request.date(), blank(request.note()),
                Boolean.TRUE.equals(request.receipt()), blank(request.signature()), locale).documentId());
    }

    @PostMapping(ApiPaths.BASE + "/keys/{id}/loss")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "recordKeyLoss", summary = "Record a lost key; returns the locks it opens")
    LossResponse loss(@PathVariable long id, @Valid @RequestBody LossRequest request) {
        KeyService.Loss loss = service.loss(id, request.date(), blank(request.note()));
        return new LossResponse(loss.affectedLocks(), loss.keyTypeName(), loss.number(), loss.propertyId());
    }

    @PostMapping(ApiPaths.BASE + "/keys/{id}/found")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "recordKeyFound", summary = "A lost key is back in stock")
    ResponseEntity<Void> found(@PathVariable long id, @Valid @RequestBody FoundRequest request) {
        service.found(id, request.date());
        return ResponseEntity.noContent().build();
    }

    @GetMapping(ApiPaths.BASE + "/leases/{leaseId}/keys")
    @Operation(operationId = "listLeaseKeys", summary = "Keys issued to the lease")
    List<HeldKeyResponse> leaseKeys(@PathVariable long leaseId) {
        return service.heldByLease(leaseId).stream().map(HeldKeyResponse::of).toList();
    }

    @GetMapping(ApiPaths.BASE + "/contacts/{contactId}/keys")
    @Operation(operationId = "listContactKeys", summary = "Keys issued to the contact")
    List<HeldKeyResponse> contactKeys(@PathVariable long contactId) {
        return service.heldByContact(contactId).stream().map(HeldKeyResponse::of).toList();
    }

    @GetMapping(ApiPaths.BASE + "/handover-protocols/{protocolId}/register-keys")
    @Operation(operationId = "getHandoverRegisterKeys",
            summary = "Register keys a protocol can hand over (move-in: in stock; move-out: of the lease)")
    HandoverKeysResponse handoverKeys(@PathVariable long protocolId) {
        KeyService.HandoverChoice choice = service.handover(protocolId);
        Map<Long, String> names = choice.typeNames();
        return new HandoverKeysResponse(choice.moveIn(), choice.available().stream()
                .map(k -> new HandoverKeyOption(k.id(), k.number(), names.getOrDefault(k.keyTypeId(), ""))).toList(),
                choice.chosen(), choice.notReturned().stream()
                .map(k -> new HandoverKeyOption(k.id(), k.number(), names.getOrDefault(k.keyTypeId(), ""))).toList());
    }

    @PutMapping(ApiPaths.BASE + "/handover-protocols/{protocolId}/register-keys")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "chooseHandoverRegisterKeys", summary = "The register keys the draft protocol hands over")
    HandoverKeysResponse chooseHandoverKeys(@PathVariable long protocolId,
            @Valid @RequestBody HandoverKeysRequest request) {
        service.chooseHandoverKeys(protocolId, request.keyIds());
        return handoverKeys(protocolId);
    }

    private static String blank(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
