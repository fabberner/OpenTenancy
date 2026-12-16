package org.opentenancy.communication;

import java.time.Clock;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.opentenancy.communication.LetterDataRepository.IncreaseInfo;
import org.opentenancy.communication.LetterRepository.Channel;
import org.opentenancy.communication.LetterRepository.Letter;
import org.opentenancy.communication.LetterService.Draft;
import org.opentenancy.communication.LetterService.Target;
import org.opentenancy.communication.LetterTemplateRepository.LetterTemplate;
import org.opentenancy.documents.DocumentArchive;
import org.opentenancy.shared.api.ProblemCodes;
import org.opentenancy.shared.bulk.BulkAction;
import org.opentenancy.shared.bulk.BulkKind;
import org.opentenancy.shared.bulk.BulkOutcome;
import org.opentenancy.shared.bulk.BulkParameters;
import org.opentenancy.shared.bulk.BulkTarget;
import org.opentenancy.shared.language.Language;
import org.opentenancy.shared.pdf.PdfRenderer;
import org.opentenancy.shared.security.Permission;
import org.springframework.stereotype.Component;

/**
 * Serial letters for rent increases (requirement 026): one letter per draft or declared increase from the shipped
 * template of its kind (decision 33). By email, leases without any tenant email address get the letter by post; the
 * letters by post are one PDF for printing.
 */
@Component
class IncreaseLetterBulkAction implements BulkAction {

    private static final Map<String, String> TEMPLATE_CODES = Map.of("INDEX", "RENT_INCREASE_INDEX",
            "COMPARATIVE_RENT", "RENT_INCREASE_COMPARATIVE");

    private final LetterService letters;
    private final LetterRepository letterRepository;
    private final LetterTemplateRepository templates;
    private final LetterTemplateService templateService;
    private final LetterDataRepository data;
    private final DocumentArchive documents;
    private final CorrespondenceLanguages languages;
    private final Clock clock;

    @SuppressWarnings("java:S107") // Writing, finding and merging letters touch all of these.
    IncreaseLetterBulkAction(LetterService letters, LetterRepository letterRepository,
            LetterTemplateRepository templates, LetterTemplateService templateService, LetterDataRepository data,
            DocumentArchive documents, CorrespondenceLanguages languages, Clock clock) {
        this.letters = letters;
        this.letterRepository = letterRepository;
        this.templates = templates;
        this.templateService = templateService;
        this.data = data;
        this.documents = documents;
        this.languages = languages;
        this.clock = clock;
    }

    @Override
    public BulkKind kind() {
        return BulkKind.INCREASE_LETTERS;
    }

    @Override
    public BulkTarget target() {
        return BulkTarget.RENT_INCREASE;
    }

    @Override
    public Permission permission() {
        return Permission.LEASE_APPROVE;
    }

    @Override
    public void validate(BulkParameters parameters) {
        parameters.enumValue("channel", Channel.class, Channel.POST);
    }

    @Override
    public void requireReady(BulkParameters parameters) {
        letters.requireTemplates();
    }

    @Override
    public Map<Long, String> labels(List<Long> targetIds) {
        Map<Long, String> labels = new LinkedHashMap<>();
        data.increases(targetIds).forEach((id, info) -> labels.put(id, info.label()));
        return labels;
    }

    @Override
    public BulkOutcome preview(BulkParameters parameters, long increaseId) {
        IncreaseInfo increase = data.increases(List.of(increaseId)).get(increaseId);
        String skip = skip(increase, templates.list());
        if (skip != null) {
            return BulkOutcome.skipped(skip);
        }
        return BulkOutcome.ready(Map.of("channel", channel(parameters, increase).name(), "leaseId",
                String.valueOf(increase.leaseId())));
    }

    @Override
    public BulkOutcome execute(BulkParameters parameters, long increaseId) {
        IncreaseInfo increase = data.increases(List.of(increaseId)).get(increaseId);
        List<LetterTemplate> available = templateService.list();
        String skip = skip(increase, available);
        if (skip != null) {
            return BulkOutcome.skipped(skip);
        }
        // The letter in the tenants' language, from the template of that language (requirement 057).
        Language language = languages.forLease(increase.leaseId());
        LetterTemplate template = available.stream()
                .filter(t -> t.language().equals(language.code()))
                .filter(t -> t.active() && TEMPLATE_CODES.get(increase.kind()).equals(t.code())).findFirst()
                .orElseGet(() -> template(increase, available).orElseThrow());
        Channel channel = channel(parameters, increase);
        LetterService.Written written = letters.write(new Target(null, null, null, increaseId),
                new Draft(template.id(), template.subject(), template.body()), channel, language, false);
        boolean english = Language.EN.code().equals(written.letter().language());
        return BulkOutcome.done(written.letter().id(), BulkOutcome.withLetters(Map.of("channel", channel.name(),
                "leaseId", String.valueOf(increase.leaseId())), english ? 0 : 1, english ? 1 : 0));
    }

    /** The letters by post as one PDF for printing. */
    @Override
    public Optional<Document> document(BulkParameters parameters, List<Long> letterIds) {
        List<byte[]> files = letterRepository.findAll(letterIds).stream()
                .filter(l -> l.channel() == Channel.POST && l.documentId() != null)
                .map(Letter::documentId).map(id -> documents.attachment(id).content()).toList();
        return files.isEmpty() ? Optional.empty()
                : Optional.of(new Document("rent-increase-letters.pdf", PdfRenderer.merge(files)));
    }

    private String skip(IncreaseInfo increase, List<LetterTemplate> available) {
        if (increase == null) {
            return "NOT_FOUND";
        }
        if (!"DRAFT".equals(increase.status()) && !"DECLARED".equals(increase.status())) {
            return ProblemCodes.RENT_INCREASE_STATUS;
        }
        if (letterRepository.existsForIncrease(increase.id())) {
            return "ALREADY_WRITTEN";
        }
        // A shipped template not stored yet is stored on execution (LetterTemplateService.list).
        String code = TEMPLATE_CODES.get(increase.kind());
        boolean stored = available.stream().anyMatch(t -> code.equals(t.code()));
        return stored && template(increase, available).isEmpty() ? "TEMPLATE_MISSING" : null;
    }

    private static Optional<LetterTemplate> template(IncreaseInfo increase, List<LetterTemplate> available) {
        String code = TEMPLATE_CODES.get(increase.kind());
        return available.stream().filter(t -> t.active() && code.equals(t.code())).findFirst();
    }

    /** By email only if a tenant of the lease has an email address; otherwise by post. */
    private Channel channel(BulkParameters parameters, IncreaseInfo increase) {
        Channel requested = parameters.enumValue("channel", Channel.class, Channel.POST);
        if (requested == Channel.EMAIL && data.forLease(increase.leaseId(), LocalDate.now(clock))
                .map(l -> l.recipient().emails().isEmpty()).orElse(true)) {
            return Channel.POST;
        }
        return requested;
    }
}
