package org.opentenancy.sales;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.opentenancy.communication.CorrespondenceLanguages;
import org.opentenancy.communication.SaleLetters;
import org.opentenancy.condominium.UnitAccountChanges.CommunityInfo;
import org.opentenancy.condominium.UnitAccountChanges;
import org.opentenancy.jurisdiction.Jurisdiction;
import org.opentenancy.jurisdiction.Jurisdictions;
import org.opentenancy.jurisdiction.LegalArea;
import org.opentenancy.processes.SaleProcesses;
import org.opentenancy.property.OwnershipChanges.OwnershipRow;
import org.opentenancy.property.OwnershipChanges;
import org.opentenancy.sales.SalePlan.Buyer;
import org.opentenancy.sales.SalePlan.Fraction;
import org.opentenancy.sales.SalePlan.Item;
import org.opentenancy.sales.SalePlan.ItemPlan;
import org.opentenancy.sales.SalePlan.NewOwnership;
import org.opentenancy.sales.SalePlan.Seller;
import org.opentenancy.sales.SaleRepository.ItemView;
import org.opentenancy.sales.SaleRepository.LeaseInfo;
import org.opentenancy.sales.SaleRepository.OwnerStatementInfo;
import org.opentenancy.sales.SaleRepository.SaleView;
import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.ProblemCodes;
import org.opentenancy.shared.process.ProcessSignal;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.MessageSource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Records sales (requirement 063, decisions 190-194): the ownerships change at the transfer of benefits and burdens,
 * WEG unit accounts split there, and the process "Change of owner" starts with the steps that do not apply skipped.
 * A sale can be undone while only its first step is done.
 */
@Service
@Transactional
class SaleService {

    private final SaleRepository sales;
    private final OwnershipChanges ownerships;
    private final UnitAccountChanges unitAccounts;
    private final SaleProcesses processes;
    private final SaleLetters letters;
    private final CorrespondenceLanguages languages;
    private final MessageSource messages;
    private final ApplicationEventPublisher events;
    private final Jurisdictions jurisdictions;
    private final Clock clock;

    @SuppressWarnings("java:S107") // A sale touches all of these modules.
    SaleService(SaleRepository sales, OwnershipChanges ownerships, UnitAccountChanges unitAccounts,
            SaleProcesses processes, SaleLetters letters, CorrespondenceLanguages languages, MessageSource messages,
            ApplicationEventPublisher events, Jurisdictions jurisdictions, Clock clock) {
        this.sales = sales;
        this.jurisdictions = jurisdictions;
        this.ownerships = ownerships;
        this.unitAccounts = unitAccounts;
        this.processes = processes;
        this.letters = letters;
        this.languages = languages;
        this.messages = messages;
        this.events = events;
        this.clock = clock;
    }

    /** What the wizard sends. */
    record SaleInput(LocalDate contractDate, LocalDate transferDate, LocalDate landRegisterDate,
            boolean firstSaleAfterDivision, String description, List<ItemInput> items) {
    }

    record ItemInput(long sellerOwnershipId, int soldNumerator, int soldDenominator, List<BuyerInput> buyers) {
    }

    record BuyerInput(long contactId, int shareNumerator, int shareDenominator) {
    }

    /** A warning of the check: a code with its parameters (no personal data). */
    record Warning(String code, Map<String, String> params) {
    }

    /** A split of a WEG unit account at the transfer, with the seller's open amount staying on the old account. */
    record AccountSplit(long unitId, String unitName, String reference, BigDecimal openAtTransfer) {
    }

    /** The check of the wizard: the planned changes, the leases and accounts concerned and the warnings. */
    record Check(List<ItemPlan> plans, Map<Long, String> unitNames, Map<Long, String> contactNames,
            Map<Long, OwnershipRow> sellers, List<LeaseInfo> leases, List<AccountSplit> accounts,
            List<Warning> warnings, Map<String, String> notApplicable) {
    }

    // Reading

    @Transactional(readOnly = true)
    SaleView get(long saleId) {
        return sales.find(saleId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    @Transactional(readOnly = true)
    List<SaleView> list(long propertyId, Long unitId) {
        return sales.list(propertyId, unitId);
    }

    /** The leases of the sold units that run at the transfer or later, with their deposits. */
    @Transactional(readOnly = true)
    List<LeaseInfo> leases(SaleView sale) {
        return sales.leases(soldUnits(sale.propertyId(), sale.items().stream().map(ItemView::unitId).toList()),
                sale.transferDate());
    }

    @Transactional(readOnly = true)
    Optional<Long> processId(long saleId) {
        return processes.processOf(saleId);
    }

    @Transactional(readOnly = true)
    boolean undoable(SaleView sale) {
        return "RECORDED".equals(sale.status()) && processes.undoable(sale.id());
    }

    // Check and record

    @Transactional(readOnly = true)
    Check check(long propertyId, SaleInput input) {
        Map<Long, OwnershipRow> sellers = new LinkedHashMap<>();
        List<Item> items = new ArrayList<>();
        for (int i = 0; i < input.items().size(); i++) {
            ItemInput item = input.items().get(i);
            OwnershipRow seller = ownerships.find(item.sellerOwnershipId())
                    .filter(o -> o.propertyId() == propertyId)
                    .orElseThrow(() -> new FieldValidationException("items", "OwnershipOfProperty"));
            if (sellers.put(seller.id(), seller) != null) {
                throw new FieldValidationException("items", "Unique");
            }
            for (BuyerInput buyer : item.buyers()) {
                if (!sales.contactExists(buyer.contactId())) {
                    throw new FieldValidationException("items[" + i + "].buyers", "ContactExists");
                }
                if (buyer.shareNumerator() <= 0 || buyer.shareDenominator() <= 0) {
                    throw new FieldValidationException("items[" + i + "].buyers", "SharesEqualSold");
                }
            }
            if (item.soldNumerator() <= 0 || item.soldDenominator() <= 0) {
                throw new FieldValidationException("items[" + i + "].soldShare", "AtMostSellerShare");
            }
            items.add(new Item(new Seller(seller.id(), seller.unitId(), seller.ownerContactId(),
                    Fraction.of(seller.shareNumerator(), seller.shareDenominator()), seller.validFrom(),
                    seller.validTo()), Fraction.of(item.soldNumerator(), item.soldDenominator()),
                    item.buyers().stream().map(b -> new Buyer(b.contactId(),
                            Fraction.of(b.shareNumerator(), b.shareDenominator()))).toList()));
        }
        if (input.contractDate() != null && input.contractDate().isAfter(input.transferDate())) {
            throw new FieldValidationException("contractDate", "NotAfterTransfer");
        }
        List<ItemPlan> plans = SalePlan.plan(items, input.transferDate());
        for (ItemPlan plan : plans) {
            if (sales.laterSaleExists(propertyId, plan.item().seller().unitId(), input.transferDate())) {
                throw new ConflictException(ProblemCodes.LATER_SALE_EXISTS,
                        "A later sale of the unit or share is recorded.");
            }
        }
        Map<Long, String> unitNames = sales.unitNames(propertyId);
        Set<Long> contacts = new LinkedHashSet<>();
        sellers.values().forEach(s -> contacts.add(s.ownerContactId()));
        plans.forEach(p -> p.buyers().forEach(b -> contacts.add(b.contactId())));
        List<Long> units = soldUnits(propertyId, plans.stream().map(p -> p.item().seller().unitId()).toList());
        List<LeaseInfo> leases = sales.leases(units, input.transferDate());
        Optional<CommunityInfo> community = unitAccounts.community(propertyId);
        List<AccountSplit> accounts = new ArrayList<>();
        List<Warning> warnings = new ArrayList<>();
        if (community.isPresent()) {
            for (ItemPlan plan : plans) {
                Long unitId = plan.item().seller().unitId();
                if (unitId == null) {
                    continue;
                }
                unitAccounts.sellerAccount(unitId, input.transferDate()).ifPresent(a -> {
                    accounts.add(new AccountSplit(unitId, unitNames.get(unitId), a.reference(), a.openAtTransfer()));
                    if (a.openAtTransfer().signum() > 0) {
                        warnings.add(new Warning("HOUSE_MONEY_ARREARS", Map.of("unit", unitNames.get(unitId),
                                "amount", a.openAtTransfer().toPlainString())));
                    }
                });
            }
        }
        for (OwnerStatementInfo statement : sales.ownerStatements(propertyId, input.transferDate())) {
            warnings.add(new Warning("FINAL".equals(statement.status()) ? "OWNER_STATEMENT_FINAL"
                    : "OWNER_STATEMENT_DRAFT", Map.of("from", statement.periodFrom().toString(),
                    "to", statement.periodTo().toString())));
        }
        int running = sales.runningProcesses(units);
        if (running > 0) {
            warnings.add(new Warning("RUNNING_PROCESSES", Map.of("count", String.valueOf(running))));
        }
        sharesAfter(propertyId, plans, input.transferDate(), unitNames).forEach(warnings::add);
        return new Check(plans, unitNames, sales.contactNames(contacts), sellers, leases, accounts, warnings,
                notApplicable(community, leases, input.firstSaleAfterDivision(),
                        jurisdictions.ofProperty(propertyId)));
    }

    /** Saves the sale and the changed ownerships in one transaction and starts the process. */
    SaleView record(long propertyId, SaleInput input, long userId) {
        ownerships.lockChangeable(propertyId);
        Check check = check(propertyId, input);
        long saleId = sales.insertSale(propertyId, input.contractDate(), input.transferDate(),
                input.landRegisterDate(), input.firstSaleAfterDivision(), blankToNull(input.description()));
        Optional<CommunityInfo> community = unitAccounts.community(propertyId);
        for (ItemPlan plan : check.plans()) {
            Seller seller = plan.item().seller();
            OwnershipRow stored = check.sellers().get(seller.ownershipId());
            ownerships.setValidTo(seller.ownershipId(), plan.sellerEnds());
            Long remaining = plan.remaining() == null ? null : create(propertyId, plan.remaining());
            boolean split = seller.unitId() != null && community.isPresent()
                    && unitAccounts.split(community.get().id(), seller.unitId(), input.transferDate());
            long itemId = sales.insertItem(saleId, seller.unitId(), seller.ownershipId(), stored.validTo(),
                    plan.item().sold().intNumerator(), plan.item().sold().intDenominator(), remaining, split);
            for (NewOwnership buyer : plan.buyers()) {
                sales.insertBuyer(itemId, buyer.contactId(), buyer.share().intNumerator(),
                        buyer.share().intDenominator(), create(propertyId, buyer));
            }
        }
        processes.start(saleId, userId, check.notApplicable());
        if (input.landRegisterDate() != null) {
            landRegisterSignal(get(saleId));
        }
        return get(saleId);
    }

    private long create(long propertyId, NewOwnership o) {
        return ownerships.create(propertyId, o.unitId(), o.contactId(), o.share().intNumerator(),
                o.share().intDenominator(), o.validFrom(), o.validTo());
    }

    // After the sale

    SaleView setLandRegisterDate(long saleId, int version, LocalDate date) {
        SaleView sale = requireRecorded(saleId);
        if (date.isBefore(sale.contractDate() == null ? LocalDate.MIN : sale.contractDate())) {
            throw new FieldValidationException("landRegisterDate", "NotBeforeContract");
        }
        if (!sales.setLandRegisterDate(saleId, version, date)) {
            throw new ConcurrentModificationException();
        }
        processes.datesChanged(saleId);
        landRegisterSignal(get(saleId));
        return get(saleId);
    }

    private void landRegisterSignal(SaleView sale) {
        events.publishEvent(ProcessSignal.sale("LAND_REGISTER", null, sale.id(), sale.propertyId(), "SALE",
                sale.id()));
    }

    /** The change of landlord to every lease of the sold units (§ 566 BGB); returns the number of letters. */
    int writeTenantLetters(long saleId) {
        SaleView sale = requireRecorded(saleId);
        jurisdictions.ofProperty(sale.propertyId()).require(LegalArea.SALE);
        List<LeaseInfo> leases = leases(sale);
        if (leases.isEmpty()) {
            throw new ConflictException(ProblemCodes.NO_CURRENT_LEASE, "No lease of the sold units runs.");
        }
        SaleLetters.SaleFacts facts = facts(sale);
        Long last = null;
        for (LeaseInfo lease : leases) {
            last = letters.writeToTenants(lease.leaseId(), facts);
        }
        events.publishEvent(ProcessSignal.sale("WRITE_LETTER", SaleLetters.CHANGE_OF_LANDLORD, saleId,
                sale.propertyId(), "DOCUMENT", last));
        return leases.size();
    }

    /** The administrator's consent (§ 12 WEG) to the contact; returns the archived document. */
    long writeConsentLetter(long saleId, long contactId) {
        SaleView sale = requireRecorded(saleId);
        jurisdictions.ofProperty(sale.propertyId()).require(LegalArea.SALE);
        if (!sales.contactExists(contactId)) {
            throw new FieldValidationException("contactId", "ContactExists");
        }
        long document = letters.writeConsent(contactId, facts(sale));
        events.publishEvent(ProcessSignal.sale("WRITE_LETTER", SaleLetters.WEG_SALE_CONSENT, saleId,
                sale.propertyId(), "DOCUMENT", document));
        return document;
    }

    /**
     * Undoes the sale while only the first step of its process is done: the ownerships and unit accounts are as
     * before, the process is cancelled.
     */
    SaleView cancel(long saleId, int version, String reason, long userId) {
        SaleView sale = requireRecorded(saleId);
        ownerships.lockChangeable(sale.propertyId());
        if (!processes.undoable(saleId)) {
            throw new ConflictException(ProblemCodes.SALE_NOT_UNDOABLE,
                    "A step after the purchase contract is done; correct the ownerships by hand.");
        }
        if (reason == null || reason.isBlank()) {
            throw new FieldValidationException("reason", "NotBlank");
        }
        for (ItemView item : sale.items()) {
            item.buyers().stream().map(SaleRepository.BuyerView::ownershipId).filter(java.util.Objects::nonNull)
                    .forEach(ownerships::delete);
            if (item.remainingOwnershipId() != null) {
                ownerships.delete(item.remainingOwnershipId());
            }
            ownerships.setValidTo(item.sellerOwnershipId(), item.sellerPreviousValidTo());
            if (item.unitAccountSplit() && item.unitId() != null) {
                unitAccounts.undoSplit(item.unitId(), sale.transferDate());
            }
        }
        if (!sales.cancel(saleId, version)) {
            throw new ConcurrentModificationException();
        }
        processes.cancel(saleId, reason.strip(), userId);
        return get(saleId);
    }

    // Helpers

    private SaleView requireRecorded(long saleId) {
        sales.lock(saleId);
        SaleView sale = get(saleId);
        if (!"RECORDED".equals(sale.status())) {
            throw new ConflictException(ProblemCodes.SALE_CANCELLED, "The sale was undone.");
        }
        return sale;
    }

    /** The units concerned: those sold, or all units of the property for a share of the whole property. */
    private List<Long> soldUnits(long propertyId, List<Long> itemUnits) {
        if (itemUnits.stream().anyMatch(java.util.Objects::isNull)) {
            return List.copyOf(sales.unitNames(propertyId).keySet());
        }
        return itemUnits.stream().distinct().toList();
    }

    /** Steps of the process that do not apply, with the reason in the organization's language. */
    private Map<String, String> notApplicable(Optional<CommunityInfo> community, List<LeaseInfo> leases,
            boolean firstSaleAfterDivision, Jurisdiction jurisdiction) {
        Map<String, String> skip = new HashMap<>();
        var locale = languages.organization().locale();
        if (!jurisdiction.covers(LegalArea.SALE)) {
            // Consent (§ 12 WEG) and pre-emption right (§ 577 BGB) are German law (requirement 064).
            String reason = messages.getMessage("jurisdiction.notCovered",
                    new Object[] {messages.getMessage("jurisdiction." + jurisdiction.name(), null, locale)}, locale);
            skip.put(SaleProcesses.WEG_CONSENT, reason);
            skip.put(SaleProcesses.PRE_EMPTION, reason);
        }
        if (community.isEmpty()) {
            skip.put(SaleProcesses.WEG, messages.getMessage("sale.skip.noWeg", null, locale));
        }
        if ((community.isEmpty() || !community.get().saleConsentRequired())
                && !skip.containsKey(SaleProcesses.WEG_CONSENT)) {
            skip.put(SaleProcesses.WEG_CONSENT, messages.getMessage("sale.skip.noConsent", null, locale));
        }
        if (leases.isEmpty()) {
            skip.put(SaleProcesses.LET, messages.getMessage("sale.skip.noLease", null, locale));
        }
        if ((leases.isEmpty() || !firstSaleAfterDivision) && !skip.containsKey(SaleProcesses.PRE_EMPTION)) {
            skip.put(SaleProcesses.PRE_EMPTION, messages.getMessage("sale.skip.noPreEmption", null, locale));
        }
        return skip;
    }

    /** Warns when the shares of a scope do not add up to 1/1 on the transfer after the sale (decision 13). */
    private List<Warning> sharesAfter(long propertyId, List<ItemPlan> plans, LocalDate transfer,
            Map<Long, String> unitNames) {
        Set<Long> ended = new LinkedHashSet<>();
        plans.forEach(p -> ended.add(p.item().seller().ownershipId()));
        Map<Long, Fraction> totals = new LinkedHashMap<>();
        Set<Long> scopes = new LinkedHashSet<>();
        plans.forEach(p -> scopes.add(scopeKey(p.item().seller().unitId())));
        for (OwnershipRow row : ownerships.ofProperty(propertyId)) {
            if (!ended.contains(row.id()) && row.validOn(transfer) && scopes.contains(scopeKey(row.unitId()))) {
                totals.merge(scopeKey(row.unitId()), Fraction.of(row.shareNumerator(), row.shareDenominator()),
                        Fraction::plus);
            }
        }
        for (ItemPlan plan : plans) {
            List<NewOwnership> added = new ArrayList<>(plan.buyers());
            if (plan.remaining() != null) {
                added.add(plan.remaining());
            }
            added.forEach(o -> totals.merge(scopeKey(o.unitId()), o.share(), Fraction::plus));
        }
        List<Warning> warnings = new ArrayList<>();
        totals.forEach((scope, total) -> {
            if (total.compareTo(Fraction.of(1, 1)) != 0) {
                warnings.add(new Warning("SHARES_INCOMPLETE", Map.of("scope",
                        scope == 0 ? "" : unitNames.getOrDefault(scope, ""), "total", total.toString())));
            }
        });
        return warnings;
    }

    private static long scopeKey(Long unitId) {
        return unitId == null ? 0 : unitId;
    }

    private SaleLetters.SaleFacts facts(SaleView sale) {
        Set<String> buyers = new LinkedHashSet<>();
        Set<String> sellers = new LinkedHashSet<>();
        Set<String> units = new LinkedHashSet<>();
        for (ItemView item : sale.items()) {
            sellers.add(item.sellerName());
            item.buyers().forEach(b -> buyers.add(b.name()));
            units.add(item.unitName() == null ? sale.propertyName() : item.unitName());
        }
        return new SaleLetters.SaleFacts(sale.transferDate(), sale.landRegisterDate(), List.copyOf(buyers),
                List.copyOf(sellers), List.copyOf(units), sale.propertyName(), sale.propertyAddress());
    }

    LocalDate today() {
        return LocalDate.now(clock);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
