package org.opentenancy.paperless;

import static org.opentenancy.jooq.Tables.BILL;
import static org.opentenancy.jooq.Tables.CONTACT;
import static org.opentenancy.jooq.Tables.PROPERTY;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.opentenancy.documents.DocumentArchive;
import org.opentenancy.documents.DocumentCategory;
import org.opentenancy.paperless.PaperlessClient.Endpoint;
import org.opentenancy.paperless.PaperlessConnectionRepository.Connection;
import org.opentenancy.paperless.PaperlessConnectionRepository.Settings;
import org.opentenancy.paperless.PaperlessInboxRepository.Filing;
import org.opentenancy.paperless.PaperlessInboxRepository.Outcome;
import org.opentenancy.paperless.PaperlessInboxRepository.PropertyName;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.impl.DSL;
import org.jooq.impl.SQLDataType;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;

/**
 * Bills from Paperless-ngx (requirement 165, decisions 432–437): the values Paperless knows prefill the bill dialog;
 * after the bill is saved with the file, the filing is recorded and the tags in Paperless are switched.
 */
@Service
class PaperlessBillService {

    /** Similarity (pg_trgm) a contact name needs to be suggested as vendor for an unknown correspondent. */
    private static final double MIN_SIMILARITY = 0.3;
    private static final Pattern MONETARY = Pattern.compile("^([A-Z]{3})?(-?\\d+(?:\\.\\d{1,2})?)$");

    /** Where a prefilled value comes from. */
    enum Source {
        /** A value of the Paperless document. */
        PAPERLESS,
        /** Remembered from an earlier filing of the same correspondent. */
        ASSIGNED,
        /** A contact with a similar name. */
        SIMILAR,
        /** A Paperless tag with the name of the property. */
        TAG,
        /** The vendor's last bill. */
        LAST_BILL
    }

    /** A custom field the connection reads that has no value on the document (requirement 218, L48). */
    enum MissingField {
        INVOICE_NUMBER,
        AMOUNT
    }

    /** The prefill of the bill dialog; every value may be empty. Names and numbers can be personal data. */
    record Proposal(String title, String invoiceNumber, LocalDate invoiceDate, LocalDate receivedDate,
            BigDecimal grossAmount, String amountNotTaken, Long vendorContactId, String vendorName,
            Source vendorSource, Long propertyId, Source propertySource, Long buildingId, Long unitId,
            Long costTypeId, Boolean apportionable, String correspondent, List<MissingField> missingFields,
            List<String> missingFieldNames) {

        @Override
        public String toString() {
            return "Proposal[redacted]";
        }
    }

    /** The parsed amount of a monetary custom field: taken over, or the raw value when it is not EUR. */
    record Amount(BigDecimal value, String notTaken) {
    }

    private final PaperlessConnectionService connections;
    private final PaperlessInboxRepository inbox;
    private final PaperlessClient client;
    private final DocumentArchive archive;
    private final TransactionTemplate transactions;
    private final DSLContext dsl;
    private final PaperlessInboxService inboxService;

    PaperlessBillService(PaperlessConnectionService connections, PaperlessInboxRepository inbox,
            PaperlessClient client, DocumentArchive archive, TransactionTemplate transactions, DSLContext dsl,
            PaperlessInboxService inboxService) {
        this.inboxService = inboxService;
        this.connections = connections;
        this.inbox = inbox;
        this.client = client;
        this.archive = archive;
        this.transactions = transactions;
        this.dsl = dsl;
    }

    /** The values of the Paperless document for a new bill (decisions 432–434). */
    Proposal proposal(long id) {
        Connection connection = connections.require();
        Endpoint endpoint = connections.endpoint(connection);
        JsonNode document = PaperlessConnectionService.run(() -> client.document(endpoint, id));
        Settings settings = connection.settings();
        Map<Long, JsonNode> fields = PaperlessConnectionService.run(() -> client.objects(endpoint, "custom_fields"));
        String invoiceNumber = null;
        Amount amount = new Amount(null, null);
        boolean amountGiven = false;
        for (JsonNode value : document.path("custom_fields")) {
            JsonNode field = fields.get(value.path("field").asLong());
            if (field == null || value.path("value").isNull() || value.path("value").isMissingNode()) {
                continue;
            }
            String name = PaperlessInboxService.text(field, "name");
            String raw = value.path("value").isNumber() ? value.path("value").asString()
                    : PaperlessInboxService.text(value, "value");
            if (raw == null || raw.isBlank()) {
                continue;
            }
            if (settings.invoiceNumberField().equalsIgnoreCase(name)) {
                invoiceNumber = raw.strip().length() > 100 ? raw.strip().substring(0, 100) : raw.strip();
            } else if (settings.amountField().equalsIgnoreCase(name)) {
                amount = amount(raw);
                amountGiven = true;
            }
        }
        // Missing on the document, or Paperless-ngx has no custom field of that name at all (requirement 218).
        List<MissingField> missing = new ArrayList<>();
        List<String> missingNames = new ArrayList<>();
        if (invoiceNumber == null) {
            missing.add(MissingField.INVOICE_NUMBER);
            missingNames.add(settings.invoiceNumberField());
        }
        if (!amountGiven) {
            missing.add(MissingField.AMOUNT);
            missingNames.add(settings.amountField());
        }

        Long correspondentId = document.path("correspondent").isNumber() ? document.path("correspondent").asLong()
                : null;
        String correspondent = null;
        Long vendor = null;
        String vendorName = null;
        Source vendorSource = null;
        if (correspondentId != null) {
            correspondent = Optional.ofNullable(PaperlessConnectionService.run(
                    () -> client.objects(endpoint, "correspondents")).get(correspondentId))
                    .map(c -> PaperlessInboxService.text(c, "name")).orElse(null);
            vendor = inbox.correspondentContacts().get(correspondentId);
            if (vendor != null) {
                vendorSource = Source.ASSIGNED;
            } else if (correspondent != null) {
                Optional<Long> similar = similarContact(correspondent);
                if (similar.isPresent()) {
                    vendor = similar.get();
                    vendorSource = Source.SIMILAR;
                }
            }
            if (vendor != null) {
                vendorName = inbox.contactNames(List.of(vendor)).get(vendor);
            }
        }

        LastBill last = vendor == null ? null : lastBill(vendor).orElse(null);
        List<String> tagNames = new ArrayList<>();
        Map<Long, JsonNode> tags = PaperlessConnectionService.run(() -> client.objects(endpoint, "tags"));
        document.path("tags").forEach(t -> Optional.ofNullable(tags.get(t.asLong()))
                .map(tag -> PaperlessInboxService.text(tag, "name")).ifPresent(tagNames::add));
        PropertyName tagged = PaperlessInboxService.property(tagNames, inbox.properties());
        Long propertyId = tagged != null ? Long.valueOf(tagged.id()) : last == null ? null : last.propertyId();
        Source propertySource = tagged != null ? Source.TAG : last == null ? null : Source.LAST_BILL;
        boolean sameProperty = last != null && propertyId != null && propertyId.equals(last.propertyId());
        String title = PaperlessInboxService.text(document, "title");
        return new Proposal(title, invoiceNumber, PaperlessInboxService.date(PaperlessInboxService.text(document,
                "created")), PaperlessInboxService.date(PaperlessInboxService.text(document, "added")),
                amount.value(), amount.notTaken(), vendor, vendorName, vendorSource, propertyId, propertySource,
                sameProperty ? last.buildingId() : null, sameProperty ? last.unitId() : null,
                last == null ? null : last.costTypeId(), last == null ? null : last.apportionable(), correspondent,
                List.copyOf(missing), List.copyOf(missingNames));
    }

    /**
     * Records the bill saved from a Paperless document (decisions 436, 437): its document remembers the Paperless ID,
     * the correspondent is assigned to the vendor and the tags in Paperless are switched. Returns whether Paperless
     * took the tag change.
     */
    boolean billFiled(long id, long billId) {
        Connection connection = connections.require();
        Endpoint endpoint = connections.endpoint(connection);
        var bill = dsl.select(BILL.DOCUMENT_ID, BILL.VENDOR_CONTACT_ID).from(BILL).where(BILL.ID.eq(billId))
                .fetchOptional().orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        JsonNode document = PaperlessConnectionService.run(() -> client.document(endpoint, id));
        Optional<Filing> before = inbox.filing(id);
        String title = PaperlessInboxService.text(document, "title");
        Long documentId = bill.value1();
        transactions.executeWithoutResult(status -> {
            if (documentId != null) {
                archive.markFromPaperless(documentId, id);
            }
            if (before.isPresent()) {
                inbox.update(id, Outcome.FILED, shorten(title), documentId, billId);
            } else {
                inbox.insert(id, Outcome.FILED, shorten(title), documentId, billId);
            }
            if (document.path("correspondent").isNumber() && bill.value2() != null) {
                inbox.assignCorrespondent(document.path("correspondent").asLong(), bill.value2());
            }
            if (document.path("document_type").isNumber()) {
                inbox.assignDocumentType(document.path("document_type").asLong(), DocumentCategory.BILL);
            }
        });
        return inboxService.switchTags(connection, endpoint, id, Outcome.FILED);
    }

    /** A monetary custom field: "EUR1234.56" or "1234.56" is taken; another currency is named instead. */
    static Amount amount(String raw) {
        Matcher matcher = MONETARY.matcher(raw.strip().replace(",", "."));
        if (!matcher.matches()) {
            return new Amount(null, raw.strip());
        }
        String currency = matcher.group(1);
        BigDecimal value = new BigDecimal(matcher.group(2)).setScale(2, java.math.RoundingMode.UNNECESSARY);
        if ((currency != null && !currency.equals("EUR")) || value.signum() <= 0) {
            return new Amount(null, raw.strip());
        }
        return new Amount(value, null);
    }

    /** The contact whose name is most similar to the correspondent's, if similar enough (decision 433). */
    private Optional<Long> similarContact(String name) {
        Field<Double> similarity = DSL.field("similarity(ot_unaccent(lower({0})), ot_unaccent(lower({1})))",
                SQLDataType.DOUBLE, CONTACT.DISPLAY_NAME, DSL.val(name.toLowerCase(Locale.ROOT)));
        return dsl.select(CONTACT.ID, similarity).from(CONTACT)
                .where(CONTACT.DISPLAY_NAME.isNotNull(), similarity.ge(MIN_SIMILARITY))
                .orderBy(similarity.desc(), CONTACT.ID).limit(1).fetchOptional(CONTACT.ID);
    }

    private record LastBill(Long propertyId, Long buildingId, Long unitId, Long costTypeId, boolean apportionable) {
    }

    /** The vendor's most recent recorded bill of a property that is not archived (decision 434). */
    private Optional<LastBill> lastBill(long vendorContactId) {
        return dsl.select(BILL.PROPERTY_ID, BILL.BUILDING_ID, BILL.UNIT_ID, BILL.COST_TYPE_ID, BILL.GROSS_AMOUNT,
                        BILL.APPORTIONABLE_AMOUNT)
                .from(BILL).join(PROPERTY).on(PROPERTY.ID.eq(BILL.PROPERTY_ID))
                .where(BILL.VENDOR_CONTACT_ID.eq(vendorContactId), BILL.STATUS.eq("RECORDED"),
                        PROPERTY.ARCHIVED_AT.isNull())
                .orderBy(BILL.INVOICE_DATE.desc(), BILL.ID.desc()).limit(1)
                // Apportionable when the last bill passed anything on; partly apportionable bills (e.g. caretaker
                // with repairs) still suggest the cost type's default, only a bill with 0 suggests 0.
                .fetchOptional(r -> new LastBill(r.value1(), r.value2(), r.value3(), r.value4(),
                        r.value6() != null && r.value6().signum() > 0));
    }

    private static String shorten(String title) {
        return title == null ? null : title.length() > 300 ? title.substring(0, 300) : title;
    }
}
