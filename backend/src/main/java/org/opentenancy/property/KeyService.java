package org.opentenancy.property;

import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.opentenancy.documents.DocumentArchive;
import org.opentenancy.documents.DocumentCategory;
import org.opentenancy.property.KeyRepository.EventKind;
import org.opentenancy.property.KeyRepository.Holder;
import org.opentenancy.property.KeyRepository.KeyItem;
import org.opentenancy.property.KeyRepository.KeyKind;
import org.opentenancy.property.KeyRepository.KeyStatus;
import org.opentenancy.property.KeyRepository.KeyType;
import org.opentenancy.property.KeyRepository.KeyTypeData;
import org.opentenancy.property.KeyRepository.Lock;
import org.opentenancy.property.KeyRepository.LockingSystem;
import org.opentenancy.property.KeyRepository.LockingSystemData;
import org.opentenancy.property.KeyRepository.Protocol;
import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.ProblemCodes;
import org.opentenancy.shared.handover.HandoverCompleted;
import org.opentenancy.shared.pdf.PdfRenderer;
import org.opentenancy.shared.process.ProcessSignal;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.MessageSource;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** The key register (requirement 176, decisions 478–481). */
@Service
@Transactional
class KeyService {

    /** Most keys added in one step. */
    static final int MAX_NEW_KEYS = 50;

    private final KeyRepository keys;
    private final DocumentArchive documents;
    private final PdfRenderer pdf;
    private final MessageSource messages;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    KeyService(KeyRepository keys, DocumentArchive documents, PdfRenderer pdf, MessageSource messages,
            ApplicationEventPublisher events, Clock clock) {
        this.keys = keys;
        this.events = events;
        this.documents = documents;
        this.pdf = pdf;
        this.messages = messages;
        this.clock = clock;
    }

    LocalDate today() {
        return LocalDate.now(clock);
    }

    // Locking systems

    @Transactional(readOnly = true)
    List<LockingSystem> systems(long propertyId) {
        requireProperty(propertyId);
        return keys.systems(propertyId);
    }

    long createSystem(long propertyId, LockingSystemData data) {
        requireProperty(propertyId);
        return keys.insertSystem(propertyId, data);
    }

    void updateSystem(long id, int version, LockingSystemData data) {
        system(id);
        if (!keys.updateSystem(id, version, data)) {
            throw new ConcurrentModificationException();
        }
    }

    void deleteSystem(long id, int version) {
        system(id);
        if (!keys.deleteSystem(id, version)) {
            throw new ConcurrentModificationException();
        }
    }

    private LockingSystem system(long id) {
        return keys.system(id).orElseThrow(KeyService::notFound);
    }

    // Key types

    @Transactional(readOnly = true)
    List<KeyType> types(long propertyId) {
        requireProperty(propertyId);
        return keys.types(propertyId);
    }

    @Transactional(readOnly = true)
    KeyType type(long id) {
        return keys.type(id).orElseThrow(KeyService::notFound);
    }

    long createType(long propertyId, KeyTypeData data, int count) {
        requireProperty(propertyId);
        validate(propertyId, data);
        long id = keys.insertType(propertyId, data);
        addKeys(id, count);
        return id;
    }

    void updateType(long id, int version, KeyTypeData data) {
        KeyType type = type(id);
        validate(type.propertyId(), data);
        if (!keys.updateType(id, version, data)) {
            throw new ConcurrentModificationException();
        }
    }

    void deleteType(long id, int version) {
        KeyType type = type(id);
        if (type.keys().stream().anyMatch(k -> k.status() == KeyStatus.ISSUED)) {
            throw new ConflictException(ProblemCodes.KEYS_ISSUED, "Keys of this type are issued.");
        }
        if (!keys.deleteType(id, version)) {
            throw new ConcurrentModificationException();
        }
    }

    /** Adds numbered keys: 1, 2, … after the highest number of the type. */
    void addKeys(long typeId, int count) {
        if (count < 0 || count > MAX_NEW_KEYS) {
            throw new FieldValidationException("count", "Range");
        }
        KeyType type = type(typeId);
        int next = type.keys().stream().map(KeyItem::number).filter(n -> n.matches("\\d{1,6}"))
                .mapToInt(Integer::parseInt).max().orElse(0) + 1;
        for (int i = 0; i < count; i++) {
            String number = String.valueOf(next + i);
            if (!keys.numberExists(typeId, number)) {
                keys.insertKey(typeId, number);
            }
        }
    }

    void deleteKey(long keyId, int version) {
        KeyItem key = key(keyId);
        if (key.status() == KeyStatus.ISSUED) {
            throw new ConflictException(ProblemCodes.KEYS_ISSUED, "The key is issued.");
        }
        if (!keys.deleteKey(keyId, version)) {
            throw new ConcurrentModificationException();
        }
    }

    private void validate(long propertyId, KeyTypeData data) {
        if (data.lockingSystemId() != null && keys.system(data.lockingSystemId())
                .filter(s -> s.propertyId() == propertyId).isEmpty()) {
            throw new FieldValidationException("lockingSystemId", "SystemOfProperty");
        }
        for (Lock lock : data.locks()) {
            if (lock.buildingId() != null && !keys.buildingOfProperty(lock.buildingId(), propertyId)) {
                throw new FieldValidationException("locks", "BuildingOfProperty");
            }
            if (lock.unitId() != null && !keys.unitOfProperty(lock.unitId(), propertyId)) {
                throw new FieldValidationException("locks", "UnitOfProperty");
            }
        }
    }

    // Issue, return, loss

    /** The result of an issue or return: the receipt stored, if one was written. */
    record Receipt(Long documentId) {
    }

    /** Issues keys in stock to one holder (decision 479); with {@code receipt} a key receipt PDF is stored. */
    Receipt issue(List<Long> keyIds, Holder holder, LocalDate date, String note, boolean receipt, String signature,
            Locale locale) {
        List<KeyItem> items = items(keyIds);
        long propertyId = propertyOf(items);
        validateHolder(holder, propertyId);
        for (KeyItem key : items) {
            if (key.status() != KeyStatus.IN_STOCK) {
                throw new ConflictException(ProblemCodes.KEY_NOT_AVAILABLE, "A key is not in stock.");
            }
        }
        LocalDate day = date == null ? today() : date;
        items.forEach(k -> keys.book(k, EventKind.ISSUE, KeyStatus.ISSUED, holder, day, note, null, null));
        return new Receipt(receipt ? storeReceipt(items, holder, day, true, signature, propertyId, locale) : null);
    }

    /** Takes issued keys back; with {@code receipt} a return receipt is stored. */
    Receipt giveBack(List<Long> keyIds, LocalDate date, String note, boolean receipt, String signature,
            Locale locale) {
        List<KeyItem> items = items(keyIds);
        long propertyId = propertyOf(items);
        Set<Holder> holders = new LinkedHashSet<>(items.stream().map(KeyItem::holder).toList());
        for (KeyItem key : items) {
            if (key.status() != KeyStatus.ISSUED) {
                throw new ConflictException(ProblemCodes.KEY_NOT_AVAILABLE, "A key is not issued.");
            }
        }
        LocalDate day = date == null ? today() : date;
        items.forEach(k -> keys.book(k, EventKind.RETURN, KeyStatus.IN_STOCK, Holder.NONE, day, note, null, null));
        holders.stream().map(Holder::leaseId).filter(Objects::nonNull).distinct()
                .forEach(this::signalAllReturned);
        if (!receipt || holders.size() != 1) {
            return new Receipt(null);
        }
        return new Receipt(storeReceipt(items, holders.iterator().next(), day, false, signature, propertyId, locale));
    }

    /** A lost key and the locks it opens (decision 480): for a master key all locks of its system. */
    record Loss(List<String> affectedLocks, String keyTypeName, String number, long propertyId) {
    }

    Loss loss(long keyId, LocalDate date, String note) {
        KeyItem key = key(keyId);
        if (key.status() == KeyStatus.LOST || key.status() == KeyStatus.DESTROYED) {
            throw new ConflictException(ProblemCodes.KEY_NOT_AVAILABLE, "The key is lost already.");
        }
        KeyType type = type(key.keyTypeId());
        keys.book(key, EventKind.LOSS, KeyStatus.LOST, Holder.NONE, date == null ? today() : date, note, null,
                null);
        return new Loss(affectedLocks(type), type.data().name(), key.number(), type.propertyId());
    }

    static List<String> affectedLocks(KeyType type, List<String> systemLocks) {
        Set<String> locks = new LinkedHashSet<>(type.data().locks().stream().map(Lock::name).toList());
        if (type.data().kind() == KeyKind.MASTER) {
            locks.addAll(systemLocks);
        }
        return new ArrayList<>(locks);
    }

    private List<String> affectedLocks(KeyType type) {
        List<String> systemLocks = type.data().kind() == KeyKind.MASTER && type.data().lockingSystemId() != null
                ? keys.locksOfSystem(type.data().lockingSystemId()) : List.of();
        return affectedLocks(type, systemLocks);
    }

    void found(long keyId, LocalDate date) {
        KeyItem key = key(keyId);
        if (key.status() != KeyStatus.LOST) {
            throw new ConflictException(ProblemCodes.KEY_NOT_AVAILABLE, "The key is not lost.");
        }
        keys.book(key, EventKind.FOUND, KeyStatus.IN_STOCK, Holder.NONE, date == null ? today() : date, null, null,
                null);
    }

    @Transactional(readOnly = true)
    List<KeyRepository.Event> events(long propertyId) {
        requireProperty(propertyId);
        return keys.events(propertyId);
    }

    @Transactional(readOnly = true)
    List<KeyRepository.HeldKey> heldByLease(long leaseId) {
        return keys.heldByLease(leaseId);
    }

    @Transactional(readOnly = true)
    List<KeyRepository.HeldKey> heldByContact(long contactId) {
        return keys.heldByContact(contactId);
    }

    // Handover protocols (decision 479)

    /** The register keys a protocol can hand over, and the ones chosen. */
    record HandoverChoice(boolean moveIn, List<KeyItem> available, List<Long> chosen, Map<Long, String> typeNames,
            List<KeyItem> notReturned) {
    }

    @Transactional(readOnly = true)
    HandoverChoice handover(long protocolId) {
        Protocol protocol = keys.protocol(protocolId).orElseThrow(KeyService::notFound);
        List<KeyItem> available = protocol.moveIn() ? keys.inStock(protocol.propertyId())
                : keys.issuedTo(protocol.leaseId());
        List<Long> chosen = keys.handoverKeys(protocolId);
        if (!protocol.draft()) {
            available = keys.keysByIds(chosen);
        }
        Map<Long, String> names = keys.typeNames(available.stream().map(KeyItem::keyTypeId).distinct().toList());
        List<KeyItem> notReturned = protocol.moveIn() ? List.of()
                : keys.issuedTo(protocol.leaseId()).stream().filter(k -> !chosen.contains(k.id())).toList();
        return new HandoverChoice(protocol.moveIn(), available, chosen, names, notReturned);
    }

    void chooseHandoverKeys(long protocolId, List<Long> keyIds) {
        Protocol protocol = keys.protocol(protocolId).orElseThrow(KeyService::notFound);
        if (!protocol.draft()) {
            throw new ConflictException(ProblemCodes.HANDOVER_NOT_DRAFT, "The protocol is completed.");
        }
        List<KeyItem> allowed = protocol.moveIn() ? keys.inStock(protocol.propertyId())
                : keys.issuedTo(protocol.leaseId());
        Set<Long> allowedIds = new LinkedHashSet<>(allowed.stream().map(KeyItem::id).toList());
        if (!allowedIds.containsAll(keyIds)) {
            throw new FieldValidationException("keyIds", "KeyNotAvailable");
        }
        keys.replaceHandoverKeys(protocolId, keyIds.stream().distinct().toList());
    }

    /** A completed protocol issues its keys to the lease (move-in) or takes them back (move-out). */
    @EventListener
    void onHandoverCompleted(HandoverCompleted event) {
        List<Long> chosen = keys.handoverKeys(event.protocolId());
        for (KeyItem key : keys.keysByIds(chosen)) {
            if (event.moveIn() && key.status() == KeyStatus.IN_STOCK) {
                keys.book(key, EventKind.ISSUE, KeyStatus.ISSUED, new Holder(event.leaseId(), null, null, null),
                        event.date(), null, null, event.protocolId());
            } else if (!event.moveIn() && key.status() == KeyStatus.ISSUED
                    && Long.valueOf(event.leaseId()).equals(key.holder().leaseId())) {
                keys.book(key, EventKind.RETURN, KeyStatus.IN_STOCK, Holder.NONE, event.date(), null, null,
                        event.protocolId());
            }
        }
        if (!event.moveIn()) {
            signalAllReturned(event.leaseId());
        }
    }

    /** The move-out step "Return keys" ticks itself off once no key is issued to the lease (requirement 216). */
    private void signalAllReturned(long leaseId) {
        if (keys.issuedCount(leaseId) == 0) {
            events.publishEvent(ProcessSignal.lease("RETURN_KEYS", null, leaseId, null, null));
        }
    }

    // Helpers

    private Long storeReceipt(List<KeyItem> items, Holder holder, LocalDate date, boolean issue, String signature,
            long propertyId, Locale locale) {
        Map<Long, String> names = keys.typeNames(items.stream().map(KeyItem::keyTypeId).distinct().toList());
        List<Map<String, Object>> rows = new ArrayList<>();
        for (KeyItem key : items) {
            Map<String, Object> row = new HashMap<>();
            row.put("type", names.get(key.keyTypeId()));
            row.put("number", key.number());
            rows.add(row);
        }
        String kind = issue ? "issue" : "return";
        Map<String, Object> v = new HashMap<>();
        v.put("title", text(locale, "receipt.title." + kind));
        v.put("organization", keys.organizationName());
        v.put("property", keys.propertyName(propertyId));
        v.put("holder", keys.holderLabel(holder));
        v.put("date", date.format(DateTimeFormatter.ofPattern(
                Locale.GERMAN.getLanguage().equals(locale.getLanguage()) ? "dd.MM.yyyy" : "dd/MM/yyyy")));
        v.put("rows", rows);
        v.put("confirmation", text(locale, "receipt.confirmation." + kind));
        v.put("signature", signature == null || signature.isBlank() ? null : "data:image/png;base64,"
                + Base64.getEncoder().encodeToString(Base64.getDecoder().decode(signature)));
        Map<String, String> head = new HashMap<>();
        for (String key : List.of("property", "holder", "date", "type", "number", "signature", "signedOnPaper")) {
            head.put(key, text(locale, "receipt." + key));
        }
        v.put("head", head);
        byte[] file = pdf.render("key-receipt", v, locale);
        String fileName = (issue ? "Schluesselquittung-" : "Schluesselrueckgabe-") + date + ".pdf";
        String title = text(locale, "receipt.title." + kind);
        long documentId;
        if (holder.leaseId() != null) {
            documentId = documents.storeForLease(holder.leaseId(), fileName, file, DocumentCategory.PROTOCOL, title,
                    true);
        } else if (holder.contactId() != null) {
            documentId = documents.storeForContact(holder.contactId(), fileName, file, DocumentCategory.PROTOCOL,
                    title);
        } else {
            documentId = documents.storeForProperty(propertyId, null, fileName, file.length,
                    new ByteArrayResource(file), DocumentCategory.PROTOCOL);
        }
        keys.setDocument(items.stream().map(KeyItem::id).toList(), date, documentId);
        return documentId;
    }

    private String text(Locale locale, String key) {
        return messages.getMessage("keys." + key, null, locale);
    }

    private List<KeyItem> items(List<Long> keyIds) {
        if (keyIds.isEmpty()) {
            throw new FieldValidationException("keyIds", "NotEmpty");
        }
        List<KeyItem> items = keys.keysByIds(keyIds.stream().distinct().toList());
        if (items.size() != keyIds.stream().distinct().count()) {
            throw notFound();
        }
        return items;
    }

    private long propertyOf(List<KeyItem> items) {
        Set<Long> properties = new LinkedHashSet<>();
        for (KeyItem key : items) {
            properties.add(type(key.keyTypeId()).propertyId());
        }
        if (properties.size() != 1) {
            throw new FieldValidationException("keyIds", "OneProperty");
        }
        return properties.iterator().next();
    }

    private KeyItem key(long keyId) {
        return keys.keysByIds(List.of(keyId)).stream().findFirst().orElseThrow(KeyService::notFound);
    }

    private void validateHolder(Holder holder, long propertyId) {
        int set = (holder.leaseId() == null ? 0 : 1) + (holder.contactId() == null ? 0 : 1)
                + (holder.userId() == null ? 0 : 1) + (holder.name() == null ? 0 : 1);
        if (set != 1) {
            throw new FieldValidationException("holder", "OneHolder");
        }
        if (holder.leaseId() != null && !keys.leaseOfProperty(holder.leaseId(), propertyId)) {
            throw new FieldValidationException("leaseId", "LeaseOfProperty");
        }
        if (holder.contactId() != null && !keys.contactExists(holder.contactId())) {
            throw new FieldValidationException("contactId", "ContactExists");
        }
        if (holder.userId() != null && !keys.userExists(holder.userId())) {
            throw new FieldValidationException("userId", "UserExists");
        }
    }

    private void requireProperty(long propertyId) {
        if (!keys.propertyExists(propertyId)) {
            throw notFound();
        }
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
