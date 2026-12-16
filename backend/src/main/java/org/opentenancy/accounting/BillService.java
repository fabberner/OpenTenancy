package org.opentenancy.accounting;

import java.util.List;

import org.opentenancy.accounting.BillRepository.BillData;
import org.opentenancy.accounting.BillRepository.BillView;
import org.opentenancy.accounting.BillRepository.Filter;
import org.opentenancy.accounting.BillRepository.PaymentCandidate;
import org.opentenancy.accounting.PaymentRepository.Payment;
import org.opentenancy.documents.DocumentArchive;
import org.opentenancy.documents.DocumentCategory;
import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.api.ProblemCodes;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.core.io.InputStreamSource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Bills of properties and their link to outgoing payments (requirement 012, decision 49). */
@Service
@Transactional
class BillService {

    private final BillRepository bills;
    private final PaymentRepository payments;
    private final DocumentArchive documents;
    private final ApplicationEventPublisher events;
    private final EInvoiceService eInvoices;

    BillService(BillRepository bills, PaymentRepository payments, DocumentArchive documents,
            ApplicationEventPublisher events, EInvoiceService eInvoices) {
        this.eInvoices = eInvoices;
        this.bills = bills;
        this.payments = payments;
        this.documents = documents;
        this.events = events;
    }

    @Transactional(readOnly = true)
    PageResponse<BillView> list(Filter filter, PageQuery query) {
        return bills.list(filter, query);
    }

    @Transactional(readOnly = true)
    BillView get(long id) {
        return bills.find(id).orElseThrow(BillService::notFound);
    }

    BillView create(BillData data) {
        requireChangeable(data.propertyId());
        validate(data, null);
        long id = bills.insert(data);
        if (data.documentId() != null) {
            eInvoices.adopt(id, data.documentId(), data.propertyId(), data.unitId(), data.vendorContactId());
        }
        if (data.ticketId() != null) {
            events.publishEvent(new TicketBillLinked(data.ticketId(), id, data.invoiceNumber(), data.grossAmount()));
        }
        return get(id);
    }

    BillView update(long id, int version, BillData data) {
        BillView bill = requireRecorded(id);
        requireChangeable(bill.propertyId());
        if (data.propertyId() != bill.propertyId()) {
            requireChangeable(data.propertyId());
        }
        validate(data, bill);
        if (!bills.update(id, version, data, bill.paymentId() != null)) {
            throw new ConcurrentModificationException();
        }
        if (data.documentId() != null && !data.documentId().equals(bill.documentId())
                && !data.documentId().equals(bill.eInvoiceDocumentId())) {
            eInvoices.adopt(id, data.documentId(), data.propertyId(), data.unitId(), data.vendorContactId());
        }
        if (data.ticketId() != null && !data.ticketId().equals(bill.ticketId())) {
            events.publishEvent(new TicketBillLinked(data.ticketId(), id, data.invoiceNumber(), data.grossAmount()));
        }
        return get(id);
    }

    /** A void bill stays visible but does not count; a linked payment is released. */
    BillView voidBill(long id, int version) {
        BillView bill = requireRecorded(id);
        requireChangeable(bill.propertyId());
        int current = version;
        if (bill.paymentId() != null) {
            release(id, bill.paymentId(), current);
            current++;
        }
        if (!bills.setStatus(id, current, BillStatus.VOID)) {
            throw new ConcurrentModificationException();
        }
        return get(id);
    }

    /**
     * Stores the scanned bill as document of the property (of the unit for unit bills), category BILL, and links it;
     * a previously linked document stays in the property's documents.
     */
    BillView attachDocument(long id, String fileName, long size, InputStreamSource content) {
        BillView bill = requireRecorded(id);
        requireChangeable(bill.propertyId());
        long documentId = documents.storeForProperty(bill.propertyId(), bill.unitId(), fileName, size, content,
                DocumentCategory.BILL);
        bills.setDocument(id, documentId);
        eInvoices.adopt(id, documentId, bill.propertyId(), bill.unitId(), bill.vendorContactId());
        return get(id);
    }

    /** Links an open outgoing payment; the bill is paid on its booking date. */
    BillView linkPayment(long id, int version, long paymentId) {
        BillView bill = requireRecorded(id);
        payments.lock(paymentId);
        Payment payment = payments.find(paymentId).orElseThrow(() -> new FieldValidationException("paymentId",
                "PaymentExists"));
        boolean usable = payment.direction() == PaymentDirection.OUT
                && (payment.status() == PaymentStatus.OPEN || payment.status() == PaymentStatus.ALLOCATED);
        if (!usable) {
            throw new ConflictException(ProblemCodes.PAYMENT_NOT_OPEN,
                    "Only open outgoing payments can be linked to bills.");
        }
        if (bill.paymentId() != null && bill.paymentId() != paymentId) {
            release(id, bill.paymentId(), version);
            version++;
        }
        if (!bills.setPayment(id, version, paymentId, payment.bookingDate())) {
            throw new ConcurrentModificationException();
        }
        payments.assign(paymentId, null, null, PaymentStatus.ALLOCATED);
        return get(id);
    }

    BillView unlinkPayment(long id, int version) {
        BillView bill = get(id);
        if (bill.paymentId() == null) {
            throw new ConflictException(ProblemCodes.PAYMENT_NOT_ALLOCATED, "No payment is linked to the bill.");
        }
        release(id, bill.paymentId(), version);
        return get(id);
    }

    @Transactional(readOnly = true)
    List<PaymentCandidate> paymentSuggestions(long id) {
        BillView bill = get(id);
        return bills.paymentCandidates(bill.grossAmount(), bill.vendorContactId(), bill.invoiceDate());
    }

    /** Unlinks the payment from the bill; the payment is open again if no other bill uses it. */
    private void release(long billId, long paymentId, Integer version) {
        payments.lock(paymentId);
        if (!bills.setPayment(billId, version, null, null)) {
            throw new ConcurrentModificationException();
        }
        if (!bills.paymentLinked(paymentId)) {
            payments.assign(paymentId, null, null, PaymentStatus.OPEN);
        }
    }

    private void validate(BillData data, BillView existing) {
        if (data.buildingId() != null && data.unitId() != null) {
            throw new FieldValidationException("unitId", "OneScope");
        }
        if (data.buildingId() != null && !bills.buildingOfProperty(data.buildingId(), data.propertyId())) {
            throw new FieldValidationException("buildingId", "UnitOfProperty");
        }
        if (data.unitId() != null && !bills.unitOfProperty(data.unitId(), data.propertyId())) {
            throw new FieldValidationException("unitId", "UnitOfProperty");
        }
        if (data.vendorContactId() != null && !bills.contactExists(data.vendorContactId())) {
            throw new FieldValidationException("vendorContactId", "ContactExists");
        }
        boolean active = bills.costTypeActive(data.costTypeId())
                .orElseThrow(() -> new FieldValidationException("costTypeId", "CostTypeExists"));
        boolean unchanged = existing != null && existing.costTypeId() == data.costTypeId();
        if (!active && !unchanged) {
            throw new FieldValidationException("costTypeId", "CostTypeInactive");
        }
        if ((data.servicePeriodFrom() == null) != (data.servicePeriodTo() == null)) {
            throw new FieldValidationException(data.servicePeriodFrom() == null ? "servicePeriodFrom"
                    : "servicePeriodTo", "NotNull");
        }
        if (data.servicePeriodFrom() != null && data.servicePeriodFrom().isAfter(data.servicePeriodTo())) {
            throw new FieldValidationException("servicePeriodTo", "ValidPeriod");
        }
        if (data.apportionableAmount().compareTo(data.grossAmount()) > 0) {
            throw new FieldValidationException("apportionableAmount", "AtMostGross");
        }
        if (data.apportionableAmount().signum() > 0
                && !bills.costTypeGroup(data.costTypeId()).map(ExpenseGroup::apportionable).orElse(true)) {
            // Requirement 067: maintenance, management and other landlord expenses are never passed on.
            throw new FieldValidationException("apportionableAmount", "NotApportionableGroup");
        }
        if (data.spreadYears() != null
                && bills.costTypeTaxCategory(data.costTypeId()).orElse(null) != TaxCategory.MAINTENANCE) {
            // Requirement 071: only maintenance may be spread (§ 82b EStDV).
            throw new FieldValidationException("spreadYears", "MaintenanceOnly");
        }
        if (data.fuel().co2Costs() != null && data.fuel().co2Costs().compareTo(data.apportionableAmount()) > 0) {
            throw new FieldValidationException("co2Costs", "AtMostApportionable");
        }
        if (data.laborCost() != null && data.laborCost().compareTo(data.apportionableAmount()) > 0) {
            throw new FieldValidationException("laborCost", "AtMostApportionable");
        }
        if (data.documentId() != null && !bills.documentOfProperty(data.documentId(), data.propertyId())) {
            throw new FieldValidationException("documentId", "DocumentOfProperty");
        }
        if (data.ticketId() != null && !bills.ticketOfProperty(data.ticketId(), data.propertyId())) {
            throw new FieldValidationException("ticketId", "TicketOfProperty");
        }
        if (data.serviceContractId() != null
                && !bills.serviceContractOfProperty(data.serviceContractId(), data.propertyId())) {
            throw new FieldValidationException("serviceContractId", "ContractOfProperty");
        }
        if (data.reserveId() != null && !bills.reserveOfProperty(data.reserveId(), data.propertyId())) {
            throw new FieldValidationException("reserveId", "ReserveOfCommunity");
        }
    }

    private BillView requireRecorded(long id) {
        BillView bill = get(id);
        if (bill.status() == BillStatus.VOID) {
            throw new ConflictException(ProblemCodes.BILL_VOID, "A void bill cannot be changed.");
        }
        return bill;
    }

    private void requireChangeable(long propertyId) {
        boolean archived = bills.propertyArchived(propertyId)
                .orElseThrow(() -> new FieldValidationException("propertyId", "PropertyExists"));
        if (archived) {
            throw new ConflictException(ProblemCodes.PROPERTY_ARCHIVED, "Archived properties are read-only.");
        }
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
