package org.opentenancy.accounting;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.opentenancy.accounting.EInvoiceChecks.Warning;
import org.opentenancy.accounting.EInvoiceRepository.Contract;
import org.opentenancy.accounting.EInvoiceRepository.LastBill;
import org.opentenancy.accounting.EInvoiceRepository.Place;
import org.opentenancy.accounting.EInvoiceRepository.TicketScope;
import org.opentenancy.accounting.EInvoiceRepository.Vendor;
import org.opentenancy.contacts.VendorVatIds;
import org.opentenancy.documents.DocumentArchive;
import org.opentenancy.documents.DocumentArchive.StoredFile;
import org.opentenancy.documents.DocumentCategory;
import org.opentenancy.shared.language.DocumentLanguage;
import org.opentenancy.shared.language.LetterFormat;
import org.opentenancy.shared.pdf.PdfRenderer;
import org.springframework.context.MessageSource;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Bills from e-invoices (requirement 182, decisions 516–520): reads the invoice, proposes vendor, ticket, property,
 * cost type and allocation, checks it, and after the bill is saved files a readable PDF view beside a pure XML.
 */
@Service
@Transactional
class EInvoiceService {

    /** A ticket reference such as "T-000123" in the buyer or order reference (decision 518). */
    private static final Pattern TICKET = Pattern.compile("(?i)\\bT-?(\\d{1,9})\\b");

    /** Where a proposed value comes from. */
    enum Source {
        VAT_ID, IBAN, NAME, TICKET, DELIVERY_ADDRESS, LAST_BILL, CONTRACT
    }

    /** The prefill of the bill dialog and the read invoice; every value may be empty. */
    record Proposal(EInvoice invoice, List<Warning> warnings, Long vendorContactId, String vendorName,
            Source vendorSource, Long propertyId, Source propertySource, Long buildingId, Long unitId,
            Long ticketId, Integer ticketNumber, Long costTypeId, Source costTypeSource, Boolean apportionable,
            Long serviceContractId, BigDecimal grossAmount, BigDecimal laborCost, Long duplicateBillId) {

        @Override
        public String toString() {
            return "Proposal[redacted]";
        }
    }

    private final EInvoiceRepository repository;
    private final DocumentArchive documents;
    private final VendorVatIds vatIds;
    private final PdfRenderer pdf;
    private final MessageSource messages;
    private final Clock clock;

    EInvoiceService(EInvoiceRepository repository, DocumentArchive documents, VendorVatIds vatIds, PdfRenderer pdf,
            MessageSource messages, Clock clock) {
        this.repository = repository;
        this.documents = documents;
        this.vatIds = vatIds;
        this.pdf = pdf;
        this.messages = messages;
        this.clock = clock;
    }

    /** The proposal for an uploaded file; {@link EInvoiceReader.NotReadableException} if it is no e-invoice. */
    @Transactional(readOnly = true)
    Proposal read(byte[] file) {
        return propose(EInvoiceReader.read(file), null);
    }

    /** The proposal for a stored document (e.g. a mailbox or inbox document). */
    @Transactional(readOnly = true)
    Proposal readDocument(long documentId) {
        byte[] content = documents.read(documentId);
        return propose(EInvoiceReader.read(content), documents.describe(documentId));
    }

    private Proposal propose(EInvoice invoice, StoredFile stored) {
        List<Warning> warnings = new ArrayList<>(EInvoiceChecks.check(invoice, LocalDate.now(clock)));

        Optional<TicketScope> ticket = ticketNumber(invoice).flatMap(repository::ticket);
        if (ticket.isEmpty() && stored != null && stored.ticketId() != null) {
            // Requirement 184: an invoice uploaded through the contractor link belongs to its ticket.
            ticket = repository.ticketById(stored.ticketId());
        }

        Vendor vendor = null;
        Source vendorSource = null;
        String vatId = VendorVatIds.normalize(invoice.seller().vatId());
        if (vatId != null) {
            vendor = repository.vendorByVatId(vatId).orElse(null);
            vendorSource = vendor == null ? null : Source.VAT_ID;
        }
        if (vendor == null) {
            vendor = repository.vendorByIban(invoice.seller().ibans()).orElse(null);
            vendorSource = vendor == null ? null : Source.IBAN;
        }
        if (vendor == null && invoice.seller().name() != null) {
            vendor = repository.vendorByName(invoice.seller().name()).orElse(null);
            vendorSource = vendor == null ? null : Source.NAME;
        }

        Long propertyId = null;
        Long buildingId = null;
        Long unitId = null;
        Source propertySource = null;
        Optional<Place> place = invoice.delivery() == null ? Optional.empty()
                : repository.placeAt(invoice.delivery().street(), invoice.delivery().zip());
        if (place.isPresent()) {
            propertyId = place.get().propertyId();
            buildingId = place.get().buildingId();
            propertySource = Source.DELIVERY_ADDRESS;
        } else if (ticket.isPresent()) {
            propertyId = ticket.get().propertyId();
            buildingId = ticket.get().buildingId();
            unitId = ticket.get().unitId();
            propertySource = Source.TICKET;
        } else if (stored != null && stored.propertyId() != null) {
            propertyId = stored.propertyId();
            unitId = stored.unitId();
        }

        Long costTypeId = null;
        Source costTypeSource = null;
        Boolean apportionable = null;
        Long contractId = null;
        if (vendor != null) {
            Optional<LastBill> last = repository.lastBill(vendor.id(), propertyId);
            if (propertyId == null && last.isPresent()) {
                propertyId = last.get().propertyId();
                buildingId = last.get().buildingId();
                unitId = last.get().unitId();
                propertySource = Source.LAST_BILL;
            }
            Optional<Contract> contract = propertyId == null ? Optional.empty()
                    : repository.contract(vendor.id(), propertyId);
            if (contract.isPresent()) {
                costTypeId = contract.get().costTypeId();
                apportionable = contract.get().apportionable();
                contractId = contract.get().id();
                costTypeSource = Source.CONTRACT;
            } else if (last.isPresent()) {
                costTypeId = last.get().costTypeId();
                apportionable = last.get().apportionable();
                costTypeSource = Source.LAST_BILL;
            }
        }

        Long duplicate = vendor == null || invoice.number() == null ? null
                : repository.duplicate(vendor.id(), invoice.number()).orElse(null);
        boolean usableAmount = !invoice.creditNote() && euro(invoice) && invoice.totals().grandTotal() != null
                && invoice.totals().grandTotal().signum() > 0;
        return new Proposal(invoice, List.copyOf(warnings), vendor == null ? null : vendor.id(),
                vendor == null ? null : vendor.name(), vendorSource, propertyId, propertySource, buildingId, unitId,
                ticket.map(TicketScope::id).orElse(null), ticket.map(TicketScope::number).orElse(null), costTypeId,
                costTypeSource, apportionable, contractId, usableAmount ? invoice.totals().grandTotal() : null,
                usableAmount ? laborCost(invoice) : null, duplicate);
    }

    /**
     * After a bill was saved with an e-invoice as its document (decision 519): a pure XML stays the original and a
     * readable PDF view becomes the bill's document; the vendor learns the VAT identification number.
     */
    void adopt(long billId, long documentId, long propertyId, Long unitId, Long vendorContactId) {
        StoredFile stored = documents.describe(documentId);
        if (!stored.eInvoice()) {
            return;
        }
        EInvoice invoice;
        try {
            // The bill references the document; a contact's invoice is read like a generated letter.
            invoice = EInvoiceReader.read(documents.readGenerated(documentId));
        } catch (EInvoiceReader.NotReadableException _) {
            return;
        }
        if (vendorContactId != null) {
            vatIds.remember(vendorContactId, invoice.seller().vatId());
        }
        if (!"application/xml".equals(stored.mimeType())) {
            return;
        }
        byte[] view = view(invoice);
        String name = stored.fileName().replaceAll("(?i)\\.xml$", "") + ".pdf";
        long viewId = documents.storeForProperty(propertyId, unitId, name, view.length, new ByteArrayResource(view),
                DocumentCategory.BILL);
        repository.setEInvoiceDocuments(billId, viewId, documentId);
    }

    /** The readable PDF view of an e-invoice: seller, buyer, lines, totals, payment terms (decision 519). */
    byte[] view(EInvoice invoice) {
        Locale locale = DocumentLanguage.locale();
        LetterFormat format = DocumentLanguage.format();
        Map<String, Object> data = new HashMap<>();
        data.put("title", text(locale, invoice.creditNote() ? "creditNote" : "invoice"));
        Map<String, Object> seller = new HashMap<>();
        EInvoice.Party party = invoice.seller();
        seller.put("name", party.name());
        seller.put("street", party.street());
        seller.put("zip", party.zip());
        seller.put("city", party.city());
        seller.put("vatId", party.vatId());
        seller.put("taxId", party.taxId());
        seller.put("ibans", party.ibans());
        data.put("seller", seller);
        data.put("number", invoice.number());
        data.put("buyerName", invoice.buyerName());
        data.put("buyerReference", invoice.buyerReference());
        data.put("orderReference", invoice.orderReference());
        data.put("paymentTerms", invoice.paymentTerms());
        data.put("issueDate", date(format, invoice.issueDate()));
        data.put("dueDate", date(format, invoice.dueDate()));
        data.put("deliveryDate", date(format, invoice.deliveryDate()));
        data.put("period", invoice.periodFrom() == null ? null
                : date(format, invoice.periodFrom()) + " – " + date(format, invoice.periodTo()));
        List<Map<String, String>> lines = new ArrayList<>();
        for (EInvoice.Line line : invoice.lines()) {
            Map<String, String> row = new HashMap<>();
            row.put("name", line.name() == null ? "" : line.name());
            row.put("quantity", line.quantity() == null ? "" : line.quantity().toPlainString()
                    + (line.unit() == null ? "" : " " + line.unit()));
            row.put("vat", line.vatPercent() == null ? "" : line.vatPercent().toPlainString() + " %");
            row.put("net", format.money(line.netAmount()));
            lines.add(row);
        }
        data.put("lines", lines);
        EInvoice.Totals totals = invoice.totals();
        data.put("taxBasis", money(format, totals.taxBasis()));
        data.put("vatTotal", money(format, totals.vatTotal()));
        data.put("grandTotal", money(format, totals.grandTotal()));
        data.put("duePayable", money(format, totals.duePayable()));
        data.put("currency", invoice.currency() == null || "EUR".equals(invoice.currency()) ? null
                : invoice.currency());
        Map<String, String> labels = new HashMap<>();
        for (String key : List.of("seller", "buyer", "number", "issueDate", "dueDate", "deliveryDate", "period",
                "buyerReference", "orderReference", "vatId", "taxId", "iban", "item", "quantity", "vat", "net",
                "taxBasis", "vatTotal", "grandTotal", "duePayable", "paymentTerms", "currency", "note")) {
            labels.put(key, text(locale, "label." + key));
        }
        data.put("label", labels);
        return pdf.render("e-invoice", data, locale);
    }

    /** Labour lines gross (§ 35a EStG counts labour including VAT), only when the invoice states them (520). */
    static BigDecimal laborCost(EInvoice invoice) {
        BigDecimal sum = BigDecimal.ZERO;
        boolean any = false;
        for (EInvoice.Line line : invoice.lines()) {
            if (line.labour()) {
                any = true;
                BigDecimal rate = line.vatPercent() == null ? BigDecimal.ZERO : line.vatPercent();
                sum = sum.add(line.netAmount().multiply(BigDecimal.ONE.add(rate.movePointLeft(2))));
            }
        }
        return any ? sum.setScale(2, RoundingMode.HALF_UP) : null;
    }

    static Optional<Integer> ticketNumber(EInvoice invoice) {
        for (String reference : new String[] {invoice.buyerReference(), invoice.orderReference()}) {
            if (reference != null) {
                Matcher matcher = TICKET.matcher(reference);
                if (matcher.find()) {
                    return Optional.of(Integer.parseInt(matcher.group(1)));
                }
            }
        }
        return Optional.empty();
    }

    private static boolean euro(EInvoice invoice) {
        return invoice.currency() == null || "EUR".equalsIgnoreCase(invoice.currency());
    }

    private String text(Locale locale, String key) {
        return messages.getMessage("eInvoice.view." + key, null, locale);
    }

    private static String date(LetterFormat format, LocalDate date) {
        return date == null ? null : format.date(date);
    }

    private static String money(LetterFormat format, BigDecimal amount) {
        return amount == null ? null : format.money(amount);
    }
}
