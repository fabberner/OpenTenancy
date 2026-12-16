package org.opentenancy.tenancy;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.springframework.context.MessageSource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import org.opentenancy.documents.DocumentArchive;
import org.opentenancy.documents.DocumentCategory;
import org.opentenancy.jurisdiction.Jurisdiction;
import org.opentenancy.jurisdiction.Jurisdictions;
import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.ProblemCodes;
import org.opentenancy.shared.language.DocumentLanguage;
import org.opentenancy.shared.language.Language;
import org.opentenancy.shared.pdf.PdfRenderer;
import org.opentenancy.templates.DocumentTemplates;
import org.opentenancy.templates.DocumentType;
import org.opentenancy.templates.LetterFrames;
import org.opentenancy.tenancy.LeaseContractClause.ConditionState;
import org.opentenancy.tenancy.LeaseContractClause.FixedTermReason;
import org.opentenancy.tenancy.LeaseContractRepository.AttachmentFacts;
import org.opentenancy.tenancy.LeaseContractRepository.Party;
import org.opentenancy.tenancy.LeaseContractRepository.StoredContract;
import org.opentenancy.tenancy.LeaseContractRepository.UnitFacts;
import tools.jackson.databind.ObjectMapper;

/**
 * Lease contracts generated from the lease (requirement 065, ADR-034): the data and its gaps, the clauses that fit,
 * the PDF from the document template of the property's jurisdiction, storing and signing.
 */
@Service
@Transactional
class LeaseContractService {

    /** Statutory maximum of the deposit in base rents and its instalments (§ 551 BGB). */
    static final int DEPOSIT_INSTALMENTS = 3;
    /** Suggested limits of small repairs: per repair, and per year as percent of the annual base rent. */
    static final BigDecimal SMALL_REPAIR_DEFAULT = new BigDecimal("100.00");
    static final int SMALL_REPAIR_YEAR_PERCENT = 8;

    private static final Set<String> AREA_TYPES = Set.of("APARTMENT", "COMMERCIAL");

    private final LeaseService leases;
    private final LeaseContractRepository contracts;
    private final Jurisdictions jurisdictions;
    private final DocumentTemplates templates;
    private final LetterFrames frames;
    private final DocumentArchive documents;
    private final MessageSource messages;
    private final ObjectMapper json;
    private final Clock clock;

    @SuppressWarnings("java:S107") // The contract reads all parts of the lease.
    LeaseContractService(LeaseService leases, LeaseContractRepository contracts, Jurisdictions jurisdictions,
            DocumentTemplates templates, LetterFrames frames, DocumentArchive documents, MessageSource messages,
            ObjectMapper json, Clock clock) {
        this.leases = leases;
        this.contracts = contracts;
        this.jurisdictions = jurisdictions;
        this.templates = templates;
        this.frames = frames;
        this.documents = documents;
        this.messages = messages;
        this.json = json;
        this.clock = clock;
    }

    /** The condition of the flat at the handover and the keys (decision 212). */
    record Condition(ConditionState state, String text, List<String> equipment, List<Key> keys) {

        Condition {
            equipment = equipment == null ? List.of() : List.copyOf(equipment);
            keys = keys == null ? List.of() : List.copyOf(keys);
        }
    }

    /** A kind of key and how many the tenants receive. */
    record Key(String kind, int count) {
    }

    /** What the wizard sends. */
    record ContractInput(Set<LeaseContractClause> clauses, FixedTermReason fixedTermReason, Condition condition,
            BigDecimal smallRepairLimit, List<Long> attachmentIds, boolean translation) {

        ContractInput {
            clauses = clauses == null || clauses.isEmpty() ? EnumSet.noneOf(LeaseContractClause.class)
                    : EnumSet.copyOf(clauses);
            attachmentIds = attachmentIds == null ? List.of() : List.copyOf(attachmentIds);
        }
    }

    /** A clause offered in the wizard: optional ones can be chosen, the others follow from the lease. */
    record OfferedClause(LeaseContractClause clause, boolean optional, boolean chosenByDefault) {
    }

    /** What the wizard shows before generating: the data, its gaps, the clauses and attachments that fit. */
    record Draft(LeaseDetails lease, Jurisdiction jurisdiction, List<String> gaps, List<Party> landlords,
            List<Party> tenants, List<UnitFacts> units, List<OfferedClause> clauses, List<AttachmentFacts> attachments,
            List<String> equipment, BigDecimal depositLimit, List<StoredContract> contracts) {
    }

    // Draft

    @Transactional(readOnly = true)
    Draft draft(long leaseId) {
        LeaseDetails lease = leases.get(leaseId);
        long propertyId = lease.lease().propertyId();
        Jurisdiction jurisdiction = jurisdictions.ofProperty(propertyId);
        LocalDate start = lease.lease().data().startDate();
        List<Party> landlords = contracts.landlords(leaseId, propertyId, start);
        List<Party> tenants = contracts.parties(leaseId, PartyRole.TENANT, start);
        List<UnitFacts> units = contracts.units(leaseId);
        return new Draft(lease, jurisdiction, gaps(lease, jurisdiction, landlords, tenants, units),
                landlords, tenants, units, offered(lease, jurisdiction), contracts.attachments(leaseId, propertyId),
                contracts.equipment(leaseId), baseRent(lease).multiply(BigDecimal.valueOf(DEPOSIT_INSTALMENTS)),
                contracts.contracts(leaseId));
    }

    /** Required data that is missing; generating is refused while there are gaps. */
    private List<String> gaps(LeaseDetails lease, Jurisdiction jurisdiction, List<Party> landlords,
            List<Party> tenants, List<UnitFacts> units) {
        List<String> gaps = new ArrayList<>();
        if (lease.lease().data().usage() != LeaseUsage.RESIDENTIAL) {
            gaps.add("COMMERCIAL");
        }
        if (jurisdiction == Jurisdiction.OTHER) {
            gaps.add("NO_TEMPLATE_FOR_COUNTRY");
        }
        if (lease.lease().status(today()) == LeaseStatus.ENDED) {
            gaps.add("LEASE_ENDED");
        }
        if (landlords.isEmpty()) {
            gaps.add("NO_OWNER");
        }
        if (tenants.isEmpty()) {
            gaps.add("NO_TENANT");
        }
        if (units.stream().filter(u -> AREA_TYPES.contains(u.type())).anyMatch(u -> u.area() == null)) {
            gaps.add("NO_AREA");
        }
        if (lease.rentTerms().isEmpty() || baseRent(lease).signum() <= 0) {
            gaps.add("NO_BASE_RENT");
        }
        if (contracts.bankAccount(lease.lease().propertyId()).isEmpty()) {
            gaps.add("NO_BANK_ACCOUNT");
        }
        if (lease.lease().data().rentType() == RentType.INDEX && lease.lease().data().indexBaseValue() == null) {
            gaps.add("NO_INDEX_BASE");
        }
        return gaps;
    }

    /** The clauses of the German template that fit the lease; the framework templates have none (decision 210). */
    private static List<OfferedClause> offered(LeaseDetails lease, Jurisdiction jurisdiction) {
        if (jurisdiction != Jurisdiction.DE) {
            return List.of();
        }
        List<OfferedClause> offered = new ArrayList<>();
        LeaseData data = lease.lease().data();
        if (data.endDate() != null) {
            offered.add(new OfferedClause(LeaseContractClause.FIXED_TERM, false, true));
        } else {
            offered.add(new OfferedClause(LeaseContractClause.TERMINATION_WAIVER, true, false));
        }
        if (data.rentType() == RentType.INDEX) {
            offered.add(new OfferedClause(LeaseContractClause.INDEX_RENT, false, true));
        }
        if (data.rentType() == RentType.STEPPED) {
            offered.add(new OfferedClause(LeaseContractClause.STEPPED_RENT, false, true));
        }
        offered.add(new OfferedClause(LeaseContractClause.COSMETIC_REPAIRS, true, false));
        offered.add(new OfferedClause(LeaseContractClause.SMALL_REPAIRS, true, true));
        offered.add(new OfferedClause(LeaseContractClause.PETS, true, true));
        offered.add(new OfferedClause(LeaseContractClause.GARDEN, true, false));
        offered.add(new OfferedClause(LeaseContractClause.HOUSE_RULES, true, true));
        offered.add(new OfferedClause(LeaseContractClause.SATELLITE, true, false));
        return offered;
    }

    // Generating

    /** The contract as PDF without storing it (the wizard's preview). */
    @Transactional(readOnly = true)
    byte[] preview(long leaseId, ContractInput input) {
        Draft draft = draft(leaseId);
        requireComplete(draft);
        return pdf(draft, effectiveClauses(draft, input), input);
    }

    /** Generates and stores the contract; a new version while the lease's contracts are not signed (decision 217). */
    StoredContract create(long leaseId, ContractInput input) {
        Draft draft = draft(leaseId);
        requireComplete(draft);
        if (draft.contracts().stream().anyMatch(c -> c.signedOn() != null)) {
            throw new ConflictException(ProblemCodes.LEASE_CONTRACT_SIGNED,
                    "The lease contract is signed; write an addendum instead.");
        }
        Set<LeaseContractClause> clauses = effectiveClauses(draft, input);
        byte[] pdf = pdf(draft, clauses, input);
        Language language = language(draft.jurisdiction());
        String title = text("contract.title", language.locale());
        String fileName = title.replace(' ', '-') + "-" + unitNames(draft) + "-" + today() + ".pdf";
        long documentId = documents.storeForLease(leaseId, fileName, pdf, DocumentCategory.CONTRACT, title);
        long id = contracts.insert(leaseId, documentId, draft.jurisdiction().name(), language.code(),
                input.translation(), templates.shippedHash(type(draft.jurisdiction())),
                write(clauses.stream().map(Enum::name).toList()), write(conditionJson(input)),
                write(input.attachmentIds()));
        return contracts.contract(id).orElseThrow();
    }

    /**
     * Records the signing (decision 216): the lease's contract date is set if empty, the signed scan (a document of
     * the lease) can be named.
     */
    StoredContract sign(long leaseId, long contractId, int version, LocalDate signedOn, Long signedDocumentId) {
        contracts.contract(contractId).filter(c -> c.leaseId() == leaseId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (signedOn.isAfter(today())) {
            throw new FieldValidationException("signedOn", "PastOrPresent");
        }
        if (!contracts.sign(contractId, version, signedOn, signedDocumentId)) {
            throw new ConcurrentModificationException();
        }
        contracts.setContractDateIfEmpty(leaseId, signedOn);
        return contracts.contract(contractId).orElseThrow();
    }

    private static void requireComplete(Draft draft) {
        if (!draft.gaps().isEmpty()) {
            throw new ConflictException(ProblemCodes.LEASE_CONTRACT_INCOMPLETE,
                    "Required data of the contract is missing: " + String.join(", ", draft.gaps()));
        }
    }

    /**
     * The clauses of the contract: the automatic ones of the lease and the chosen optional ones that are offered;
     * cosmetic repairs only for a flat handed over renovated (decision 211).
     */
    static Set<LeaseContractClause> effectiveClauses(Draft draft, ContractInput input) {
        Set<LeaseContractClause> clauses = EnumSet.noneOf(LeaseContractClause.class);
        boolean renovated = input.condition() != null && input.condition().state() == ConditionState.RENOVATED;
        for (OfferedClause offered : draft.clauses()) {
            LeaseContractClause clause = offered.clause();
            if (!offered.optional()) {
                clauses.add(clause);
            } else if (input.clauses().contains(clause)
                    && (clause != LeaseContractClause.COSMETIC_REPAIRS || renovated)) {
                clauses.add(clause);
            }
        }
        if (clauses.contains(LeaseContractClause.FIXED_TERM) && input.fixedTermReason() == null) {
            throw new FieldValidationException("fixedTermReason", "NotNull");
        }
        return clauses;
    }

    private byte[] pdf(Draft draft, Set<LeaseContractClause> clauses, ContractInput input) {
        Language language = language(draft.jurisdiction());
        List<byte[]> parts = new ArrayList<>();
        parts.add(render(draft, clauses, input, language, false));
        if (input.translation() && language == Language.DE) {
            parts.add(render(draft, clauses, input, Language.EN, true));
        }
        for (Long id : input.attachmentIds()) {
            AttachmentFacts attachment = draft.attachments().stream().filter(a -> a.documentId() == id).findFirst()
                    .orElseThrow(() -> new FieldValidationException("attachmentIds", "AttachmentOfLease"));
            if ("application/pdf".equals(attachment.mimeType())) {
                parts.add(documents.read(id));
            }
        }
        return parts.size() == 1 ? parts.getFirst() : PdfRenderer.merge(parts);
    }

    private byte[] render(Draft draft, Set<LeaseContractClause> clauses, ContractInput input, Language language,
            boolean translation) {
        return DocumentLanguage.call(language, () -> {
            Locale locale = language.locale();
            Map<String, Object> data = LeaseContractData.of(draft, clauses, input, facts(draft), translation,
                    (key, args) -> text(key, locale, args));
            return templates.render(type(draft.jurisdiction()), data, locale, frames.document(List.of(), locale));
        });
    }

    /** What the data builder reads besides the lease. */
    record Facts(String address, String place, String management, String contactPerson, String accountName,
            String iban, List<LeaseContractRepository.CostTypeFacts> costTypes, Integer heatingPercent,
            List<Party> guarantors, LocalDate today) {

        @Override
        public String toString() {
            return "Facts[redacted]";
        }
    }

    private Facts facts(Draft draft) {
        long propertyId = draft.lease().lease().propertyId();
        LocalDate start = draft.lease().lease().data().startDate();
        var account = contracts.bankAccount(propertyId).orElseThrow();
        return new Facts(contracts.propertyAddress(propertyId), contracts.propertyCity(propertyId),
                contracts.management(), contracts.contactPerson(propertyId).orElse(null), account.getKey(),
                account.getValue(), contracts.costTypes(propertyId, start),
                contracts.heatingPercent(propertyId, start).orElse(null),
                contracts.parties(draft.lease().lease().id(), PartyRole.GUARANTOR, start), today());
    }

    /** The template of the jurisdiction; other countries have none (deviation, see requirement 065). */
    static DocumentType type(Jurisdiction jurisdiction) {
        return switch (jurisdiction) {
            case DE -> DocumentType.LEASE_CONTRACT_DE;
            case AT -> DocumentType.LEASE_CONTRACT_AT;
            case CH -> DocumentType.LEASE_CONTRACT_CH;
            case OTHER -> throw new ConflictException(ProblemCodes.LEASE_CONTRACT_INCOMPLETE,
                    "No contract template for this country.");
        };
    }

    /** German for Germany, Austria and Switzerland (decision 214). */
    private static Language language(Jurisdiction jurisdiction) { // NOSONAR java:S1172 – hook for other jurisdictions (decision 214)
        return Language.DE;
    }

    static BigDecimal baseRent(LeaseDetails lease) {
        return lease.rentTerms().isEmpty() ? BigDecimal.ZERO
                : lease.rentTerms().getFirst().amountOf(RentComponentType.BASE_RENT);
    }

    private static String unitNames(Draft draft) {
        return String.join("-", draft.units().stream().map(u -> u.name().replaceAll("[^\\p{L}\\p{N}]+", ""))
                .toList());
    }

    private static Map<String, Object> conditionJson(ContractInput input) {
        Map<String, Object> condition = new LinkedHashMap<>();
        Condition c = input.condition();
        condition.put("state", c == null || c.state() == null ? null : c.state().name());
        condition.put("text", c == null ? null : c.text());
        condition.put("equipment", c == null ? List.of() : c.equipment());
        condition.put("keys", c == null ? List.of() : c.keys());
        condition.put("fixedTermReason", input.fixedTermReason() == null ? null : input.fixedTermReason().name());
        condition.put("smallRepairLimit", input.smallRepairLimit());
        return condition;
    }

    private String write(Object value) {
        return json.writeValueAsString(value);
    }

    private String text(String key, Locale locale, Object... args) {
        return messages.getMessage(key, args, locale);
    }

    private LocalDate today() {
        return LocalDate.now(clock);
    }

    static BigDecimal perSqm(BigDecimal rent, BigDecimal area) {
        return area == null || area.signum() == 0 ? null : rent.divide(area, 2, RoundingMode.HALF_UP);
    }
}
