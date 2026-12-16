package org.opentenancy.property;

import java.io.ByteArrayInputStream;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiFunction;

import org.opentenancy.communication.CorrespondenceLanguages;
import org.opentenancy.documents.DocumentArchive;
import org.opentenancy.documents.DocumentCategory;
import org.opentenancy.documents.PortalAudience;
import org.opentenancy.jurisdiction.Jurisdiction;
import org.opentenancy.jurisdiction.Jurisdictions;
import org.opentenancy.property.HouseRulesForm.Duty;
import org.opentenancy.property.HouseRulesText.Section;
import org.opentenancy.property.HouseRulesRepository.PropertyFacts;
import org.opentenancy.property.HouseRulesRepository.Version;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.ProblemCodes;
import org.opentenancy.shared.language.DocumentLanguage;
import org.opentenancy.shared.language.Language;
import org.opentenancy.templates.DocumentTemplates;
import org.opentenancy.templates.DocumentType;
import org.opentenancy.templates.LetterFrames;
import org.opentenancy.templates.LetterFrames.InfoRow;
import org.springframework.context.MessageSource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * House rules of a property (requirement 079, decision 248): a sample text filled with the property's details,
 * generated as PDF in the organization's language (template {@code HOUSE_RULES}) and stored as a property document of
 * the category HOUSE_RULES. Each save is a new version; only the current version is shared with the tenants and
 * owners of the property (requirement 136), the earlier ones stay as documents. Only the newest version can be deleted; the previous one becomes
 * current again.
 */
@Service
@Transactional
public class HouseRulesService {

    private final HouseRulesRepository repository;
    private final DocumentArchive archive;
    private final DocumentTemplates templates;
    private final LetterFrames frames;
    private final MessageSource messages;
    private final CorrespondenceLanguages languages;
    private final Jurisdictions jurisdictions;
    private final Clock clock;

    @SuppressWarnings("java:S107") // The document needs all of these.
    HouseRulesService(HouseRulesRepository repository, DocumentArchive archive, DocumentTemplates templates,
            LetterFrames frames, MessageSource messages, CorrespondenceLanguages languages,
            Jurisdictions jurisdictions, Clock clock) {
        this.repository = repository;
        this.archive = archive;
        this.templates = templates;
        this.frames = frames;
        this.messages = messages;
        this.languages = languages;
        this.jurisdictions = jurisdictions;
        this.clock = clock;
    }

    /** The versions, newest first, and the form of a new version: the newest one's or the defaults. */
    record Overview(List<Version> versions, HouseRulesForm form) {
    }

    @Transactional(readOnly = true)
    Overview overview(long propertyId) {
        facts(propertyId);
        List<Version> versions = repository.versions(propertyId);
        return new Overview(versions, versions.isEmpty() ? HouseRulesForm.defaults() : versions.getFirst().form());
    }

    /**
     * A text to edit (requirement 173): the form, the sections and the notes shown in the editor only ("Sample – not
     * legal advice", the framework note outside Germany; decision 463).
     */
    record Draft(HouseRulesForm form, List<Section> sections, List<String> notes) {
    }

    /** The sample text of the form, filled with the property's details, in the organization's language. */
    @Transactional(readOnly = true)
    Draft proposal(long propertyId, HouseRulesForm form) {
        PropertyFacts facts = facts(propertyId);
        Jurisdiction jurisdiction = jurisdictions.ofProperty(propertyId);
        return DocumentLanguage.call(languages.organization(), () -> new Draft(form,
                sample(facts, form, this::text), notes(jurisdiction)));
    }

    /** The text of a version to revise as a new one: as it was saved, or for older versions from their form. */
    @Transactional(readOnly = true)
    Draft draft(long propertyId, long versionId) {
        PropertyFacts facts = facts(propertyId);
        Version version = repository.versions(propertyId).stream().filter(v -> v.id() == versionId).findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        Jurisdiction jurisdiction = jurisdictions.ofProperty(propertyId);
        Language language = Language.of(version.language()).orElse(languages.organization());
        return DocumentLanguage.call(language, () -> new Draft(version.form(),
                version.content() != null ? version.content()
                        : sample(facts, version.form(), this::text),
                notes(jurisdiction)));
    }

    /** The PDF without storing it; without sections the sample text of the form. */
    @Transactional(readOnly = true)
    byte[] preview(long propertyId, HouseRulesForm form, List<Section> sections, LocalDate validFrom) {
        PropertyFacts facts = facts(propertyId);
        return render(facts, sections(facts, form, sections), validFrom(validFrom));
    }

    /**
     * Stores a new version with its text (without sections the sample text of the form) and shares it with tenants
     * and owners instead of the previous one.
     */
    Version create(long propertyId, HouseRulesForm form, List<Section> sections, LocalDate validFrom) {
        PropertyFacts facts = facts(propertyId);
        if (facts.archived()) {
            throw new ConflictException(ProblemCodes.PROPERTY_ARCHIVED,
                    "The property is archived. Restore it before changing it.");
        }
        LocalDate from = validFrom(validFrom);
        List<Version> versions = repository.versions(propertyId);
        if (!versions.isEmpty() && from.isBefore(versions.getFirst().validFrom())) {
            throw new FieldValidationException("validFrom", "AfterCurrentVersion");
        }
        Language language = languages.organization();
        List<Section> text = sections(facts, form, sections);
        byte[] pdf = render(facts, text, from);
        String fileName = DocumentLanguage.call(language, () -> text("fileName")) + "-" + from + ".pdf";
        long documentId = archive.storeForProperty(propertyId, null, fileName, pdf.length,
                () -> new ByteArrayInputStream(pdf), DocumentCategory.HOUSE_RULES, PortalAudience.BOTH);
        versions.stream().map(Version::documentId).filter(Objects::nonNull).forEach(id -> archive.share(id,
                PortalAudience.NONE));
        long id = repository.insert(propertyId, from, form, text, documentId, language.code());
        return repository.versions(propertyId).stream().filter(v -> v.id() == id).findFirst().orElseThrow();
    }

    private List<Section> sections(PropertyFacts facts, HouseRulesForm form, List<Section> sections) {
        if (sections != null) {
            return sections;
        }
        return DocumentLanguage.call(languages.organization(),
                () -> sample(facts, form, this::text));
    }

    private List<String> notes(Jurisdiction jurisdiction) {
        List<String> notes = new ArrayList<>();
        notes.add(text("sample"));
        if (jurisdiction != Jurisdiction.DE) {
            notes.add(text("framework", text("jurisdiction." + jurisdiction.name())));
        }
        return notes;
    }

    /** Deletes the newest version with its document; the previous version is shared again. */
    void deleteNewest(long propertyId, long versionId) {
        facts(propertyId);
        List<Version> versions = repository.versions(propertyId);
        if (versions.isEmpty() || versions.stream().noneMatch(v -> v.id() == versionId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        if (versions.getFirst().id() != versionId) {
            throw new ConflictException(ProblemCodes.HOUSE_RULES_NOT_NEWEST,
                    "Only the newest version of the house rules can be deleted.");
        }
        Version newest = versions.getFirst();
        repository.delete(newest.id());
        if (newest.documentId() != null) {
            archive.delete(newest.documentId());
        }
        if (versions.size() > 1 && versions.get(1).documentId() != null) {
            archive.share(versions.get(1).documentId(), PortalAudience.BOTH);
        }
    }

    private byte[] render(PropertyFacts facts, List<Section> sections, LocalDate validFrom) {
        return DocumentLanguage.call(languages.organization(), () -> {
            Map<String, Object> data = data(facts, sections, this::text);
            List<InfoRow> info = List.of(new InfoRow(text("validFromLabel"),
                    DocumentLanguage.format().date(validFrom)));
            return templates.render(DocumentType.HOUSE_RULES, data, DocumentLanguage.locale(),
                    frames.document(info, DocumentLanguage.locale()));
        });
    }

    /**
     * The template data: title, property and the sections with their blocks (paragraphs and lists). The notes
     * "Sample – not legal advice" are shown in the editor only (decision 463).
     */
    static Map<String, Object> data(PropertyFacts facts, List<Section> sections,
            BiFunction<String, Object[], String> text) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("title", text.apply("title", new Object[0]));
        data.put("property", facts.name());
        data.put("address", address(facts));
        data.put("sections", sections.stream().map(HouseRulesText::templateData).toList());
        return data;
    }

    private static String address(PropertyFacts facts) {
        return facts.street() + " " + facts.houseNumber() + ", " + facts.zipCode() + " " + facts.city();
    }

    /** The sample text (requirement 079) filled with the form and the property's details, by section. */
    static List<Section> sample(PropertyFacts facts, HouseRulesForm form, BiFunction<String, Object[], String> text) {
        Texts t = new Texts(text);
        String address = address(facts);
        List<Section> sections = new ArrayList<>();
        sections.add(section(t.get("intro.title"), t.get("intro.text", facts.name(), address)));
        List<String> quiet = new ArrayList<>();
        quiet.add(t.get("quiet.night", form.quietNightFrom(), form.quietNightTo()));
        if (form.middayRest() && form.middayFrom() != null && form.middayTo() != null) {
            quiet.add(t.get("quiet.midday", form.middayFrom(), form.middayTo()));
        }
        quiet.add(t.get("quiet.sunday"));
        quiet.add(t.get("quiet.note"));
        sections.add(section(t.get("quiet.title"), quiet));
        List<String> cleaning = new ArrayList<>();
        cleaning.add(t.get("cleaning." + form.cleaning().name()));
        if (form.winterService() != Duty.NONE) {
            cleaning.add(t.get("winter." + form.winterService().name()));
        }
        cleaning.add(t.get("cleaning.own"));
        sections.add(section(t.get("cleaning.title"), cleaning));
        List<String> waste = new ArrayList<>();
        optional(waste, form.wasteLocation(), v -> t.get("waste.location", v));
        if (form.wasteSeparation()) {
            waste.add(t.get("waste.separation"));
        }
        optional(waste, form.bulkyWaste(), v -> t.get("waste.bulky", v));
        waste.add(t.get("waste.common"));
        sections.add(section(t.get("waste.title"), waste));
        List<String> laundry = new ArrayList<>();
        optional(laundry, form.laundryRoom(), v -> t.get("laundry.room", v));
        optional(laundry, form.dryingRoom(), v -> t.get("laundry.drying", v));
        laundry.add(t.get(form.balconyDrying() ? "laundry.balcony" : "laundry.noBalcony"));
        sections.add(section(t.get("laundry.title"), laundry));
        sections.add(section(t.get("heating.title"), List.of(t.get("heating.text"), t.get("heating.mould"))));
        sections.add(section(t.get("balcony.title"), List.of(t.get("grilling." + form.grilling().name()),
                t.get("balcony.text"))));
        sections.add(section(t.get("pets.title"), t.get("pets.text")));
        List<String> children = new ArrayList<>();
        children.add(t.get("children.text"));
        optional(children, form.playAreas(), v -> t.get("children.areas", v));
        sections.add(section(t.get("children.title"), children));
        List<String> bicycles = new ArrayList<>();
        optional(bicycles, form.bicycles(), v -> t.get("bicycles.place", v));
        optional(bicycles, form.parking(), v -> t.get("parking.place", v));
        bicycles.add(t.get("bicycles.escape"));
        sections.add(section(t.get("bicycles.title"), bicycles));
        List<String> doors = new ArrayList<>();
        if (form.frontDoorLockedAtNight()) {
            doors.add(t.get("doors.night"));
        }
        doors.add(t.get("doors.keys"));
        sections.add(section(t.get("doors.title"), doors));
        List<String> contacts = new ArrayList<>();
        contacts.add(t.get("contacts.management", facts.organization()
                + (facts.organizationEmail() == null ? "" : " · " + facts.organizationEmail())));
        if (facts.responsibleName() != null) {
            contacts.add(t.get("contacts.responsible", facts.responsibleName()
                    + (facts.responsibleEmail() == null ? "" : " · " + facts.responsibleEmail())));
        }
        optional(contacts, form.caretaker(), v -> t.get("contacts.caretaker", v));
        optional(contacts, form.emergency(), v -> t.get("contacts.emergency", v));
        sections.add(section(t.get("contacts.title"), contacts));
        if (form.additions() != null && !form.additions().isBlank()) {
            sections.add(section(t.get("additions.title"), form.additions().strip().lines()
                    .filter(line -> !line.isBlank()).toList()));
        }
        return sections;
    }

    private static void optional(List<String> lines, String value, java.util.function.UnaryOperator<String> line) {
        if (value != null && !value.isBlank()) {
            lines.add(line.apply(value.strip()));
        }
    }

    private static Section section(String title, String paragraph) {
        return section(title, List.of(paragraph));
    }

    private static Section section(String title, List<String> paragraphs) {
        return HouseRulesText.of(title, paragraphs);
    }

    private PropertyFacts facts(long propertyId) {
        return repository.facts(propertyId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private LocalDate validFrom(LocalDate validFrom) {
        return validFrom == null ? LocalDate.now(clock) : validFrom;
    }

    private String text(String key, Object... args) {
        return messages.getMessage("houseRules." + key, args, DocumentLanguage.locale());
    }

    /** The texts of the document by key ("houseRules." is added). */
    private record Texts(BiFunction<String, Object[], String> text) {

        String get(String key, Object... args) {
            return text.apply(key, args);
        }
    }
}
