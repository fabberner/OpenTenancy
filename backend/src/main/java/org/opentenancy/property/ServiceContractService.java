package org.opentenancy.property;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

import org.opentenancy.property.ContractTerms.PossibleEnd;
import org.opentenancy.property.ServiceContractRepository.AmountPeriod;
import org.opentenancy.property.ServiceContractRepository.Contract;
import org.opentenancy.property.ServiceContractRepository.ContractData;
import org.opentenancy.property.ServiceContractRepository.ContractDocument;
import org.opentenancy.property.ServiceContractRepository.Filter;
import org.opentenancy.property.ServiceContractRepository.Status;
import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.api.ProblemCodes;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Service contracts (requirement 174, decisions 474–477). */
@Service
@Transactional
class ServiceContractService {

    private final ServiceContractRepository contracts;
    private final Clock clock;

    ServiceContractService(ServiceContractRepository contracts, Clock clock) {
        this.contracts = contracts;
        this.clock = clock;
    }

    LocalDate today() {
        return LocalDate.now(clock);
    }

    /** A contract with what follows from its terms today. */
    record Details(Contract contract, Status status, LocalDate endWithoutNotice, PossibleEnd nextEnd,
            ServiceContractRepository.Amount currentAmount, List<ContractDocument> documents) {
    }

    /** The first amount of a new contract. */
    record FirstAmount(BigDecimal amount, AmountPeriod period) {
    }

    @Transactional(readOnly = true)
    PageResponse<Details> list(Long propertyId, Long contactId, String trade, Status status, PageQuery query) {
        return contracts.list(new Filter(propertyId, contactId, trade, status, today()), query)
                .map(c -> details(c, List.of()));
    }

    @Transactional(readOnly = true)
    Details get(long id) {
        Contract contract = contracts.find(id).orElseThrow(ServiceContractService::notFound);
        return details(contract, contracts.documents(id));
    }

    private Details details(Contract c, List<ContractDocument> documents) {
        LocalDate today = today();
        ContractTerms terms = c.data().terms();
        LocalDate end = terms.endWithoutNotice();
        Status status = end != null && end.isBefore(today) ? Status.ENDED
                : c.noticeDate() != null ? Status.NOTICE_GIVEN : Status.RUNNING;
        PossibleEnd next = status == Status.RUNNING ? terms.nextEnd(today) : null;
        return new Details(c, status, end, next, c.amountOn(today).orElse(null), documents);
    }

    long create(ContractData data, List<Long> buildingIds, List<Long> unitIds, FirstAmount amount) {
        validate(data, buildingIds, unitIds);
        long id = contracts.insert(data);
        contracts.replaceScope(id, buildingIds, unitIds);
        if (amount != null && amount.amount() != null) {
            contracts.insertAmount(id, data.startDate(), amount.amount(), amount.period());
        }
        return id;
    }

    void update(long id, int version, ContractData data, List<Long> buildingIds, List<Long> unitIds) {
        Contract current = get(id).contract();
        if (current.data().propertyId() != data.propertyId()) {
            throw new FieldValidationException("propertyId", "Unchangeable");
        }
        validate(data, buildingIds, unitIds);
        if (!contracts.update(id, version, data)) {
            throw new ConcurrentModificationException();
        }
        contracts.replaceScope(id, buildingIds, unitIds);
    }

    /** The end a notice received on the day reaches (suggestion for the notice dialog). */
    @Transactional(readOnly = true)
    LocalDate suggestedEnd(long id, LocalDate noticeDate) {
        ContractTerms terms = get(id).contract().data().terms();
        LocalDate end = terms.endWithoutNotice();
        if (end != null) {
            return end;
        }
        PossibleEnd next = terms.nextEnd(noticeDate);
        return next == null ? null : next.end();
    }

    void recordNotice(long id, int version, LocalDate noticeDate, LocalDate endDate) {
        Contract contract = get(id).contract();
        if (endDate.isBefore(noticeDate)) {
            throw new FieldValidationException("endDate", "NotBeforeNotice");
        }
        if (endDate.isBefore(contract.data().startDate())) {
            throw new FieldValidationException("endDate", "NotBeforeStart");
        }
        if (!contracts.recordNotice(id, version, noticeDate, endDate)) {
            throw new ConcurrentModificationException();
        }
    }

    void addAmount(long id, LocalDate validFrom, BigDecimal amount, AmountPeriod period) {
        Contract contract = get(id).contract();
        if (validFrom.isBefore(contract.data().startDate())) {
            throw new FieldValidationException("validFrom", "NotBeforeStart");
        }
        if (contract.amounts().stream().anyMatch(a -> a.validFrom().equals(validFrom))) {
            throw new FieldValidationException("validFrom", "Unique");
        }
        contracts.insertAmount(id, validFrom, amount, period);
    }

    void deleteAmount(long id, long amountId, int version) {
        get(id);
        if (!contracts.deleteAmount(id, amountId, version)) {
            throw new ConcurrentModificationException();
        }
    }

    void delete(long id, int version) {
        get(id);
        if (contracts.hasBills(id)) {
            throw new ConflictException(ProblemCodes.CONTRACT_HAS_BILLS,
                    "A contract with bills cannot be deleted; record its end instead.");
        }
        if (!contracts.delete(id, version)) {
            throw new ConcurrentModificationException();
        }
    }

    void linkDocument(long id, long documentId) {
        Contract contract = get(id).contract();
        if (!contracts.linkDocument(id, contract.data().propertyId(), documentId)) {
            throw new FieldValidationException("documentId", "DocumentOfProperty");
        }
    }

    void unlinkDocument(long id, long documentId) {
        get(id);
        contracts.unlinkDocument(id, documentId);
    }

    private void validate(ContractData data, List<Long> buildingIds, List<Long> unitIds) {
        if (!contracts.propertyExists(data.propertyId())) {
            throw new FieldValidationException("propertyId", "PropertyExists");
        }
        if (!contracts.isServiceProvider(data.contactId())) {
            throw new FieldValidationException("contactId", "ServiceProvider");
        }
        if (data.costTypeId() != null && !contracts.costTypeExists(data.costTypeId())) {
            throw new FieldValidationException("costTypeId", "CostTypeExists");
        }
        if (data.endDate() != null && data.endDate().isBefore(data.startDate())) {
            throw new FieldValidationException("endDate", "NotBeforeStart");
        }
        if ((data.noticeAmount() == null) != (data.noticeUnit() == null)) {
            throw new FieldValidationException("noticeUnit", "NotNull");
        }
        if (data.renewalMonths() > 0 && data.minimumTermMonths() == null) {
            throw new FieldValidationException("minimumTermMonths", "NotNull");
        }
        for (Long buildingId : buildingIds) {
            if (!contracts.buildingOfProperty(buildingId, data.propertyId())) {
                throw new FieldValidationException("buildingIds", "BuildingOfProperty");
            }
        }
        for (Long unitId : unitIds) {
            if (!contracts.unitOfProperty(unitId, data.propertyId())) {
                throw new FieldValidationException("unitIds", "UnitOfProperty");
            }
        }
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
