package org.opentenancy.communication;

import java.util.List;

import org.opentenancy.communication.LetterTemplateRepository.LetterTemplate;
import org.opentenancy.communication.LetterTemplateRepository.TemplateData;
import org.opentenancy.communication.ShippedTemplates.Shipped;
import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.ProblemCodes;
import org.jooq.DSLContext;
import org.jooq.Record1;
import org.jooq.impl.DSL;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Letter templates (requirement 019, ADR-015): the shipped ones are created on first use, can be changed, deactivated
 * and reset; own templates can be added and deleted. Placeholders outside the category's whitelist are rejected.
 */
@Service
@Transactional
class LetterTemplateService {

    private final LetterTemplateRepository templates;
    private final DSLContext dsl;

    LetterTemplateService(LetterTemplateRepository templates, DSLContext dsl) {
        this.templates = templates;
        this.dsl = dsl;
    }

    List<LetterTemplate> list() {
        templates.insertMissing(ShippedTemplates.ALL);
        return templates.list();
    }

    /** The shipped template with the same code in another language (requirement 057); none for own templates. */
    java.util.Optional<LetterTemplate> twin(LetterTemplate template, String language) {
        if (template.code() == null || template.language().equals(language)) {
            return template.language().equals(language) ? java.util.Optional.of(template) : java.util.Optional.empty();
        }
        templates.insertMissing(ShippedTemplates.ALL);
        return templates.list().stream()
                .filter(t -> template.code().equals(t.code()) && t.language().equals(language)).findFirst();
    }

    /** The organization's version of a shipped template in a language (requirement 150). */
    java.util.Optional<LetterTemplate> shipped(String code, String language) {
        templates.insertMissing(ShippedTemplates.ALL);
        return templates.list().stream().filter(t -> code.equals(t.code()) && t.language().equals(language))
                .findFirst();
    }

    LetterTemplate get(long id) {
        return templates.find(id).orElseThrow(LetterTemplateService::notFound);
    }

    LetterTemplate create(TemplateData data) {
        validate(data);
        return get(templates.insert(data));
    }

    LetterTemplate update(long id, int version, TemplateData data) {
        LetterTemplate template = get(id);
        if (template.shipped() && template.category() != data.category()) {
            throw new FieldValidationException("category", "ShippedCategory");
        }
        validate(data);
        if (!templates.update(id, version, data, template.shipped())) {
            throw new ConcurrentModificationException();
        }
        return get(id);
    }

    /** Restores the shipped text of a shipped template. */
    LetterTemplate reset(long id, int version) {
        LetterTemplate template = get(id);
        Shipped shipped = ShippedTemplates.byCode(template.code() == null ? "" : template.code(), template.language())
                .orElseThrow(() -> new ConflictException(ProblemCodes.TEMPLATE_SHIPPED,
                        "Only shipped templates can be reset."));
        TemplateData data = new TemplateData(shipped.name(), shipped.category(), shipped.subject(), shipped.body(),
                true, shipped.language());
        if (!templates.update(id, version, data, true)) {
            throw new ConcurrentModificationException();
        }
        return get(id);
    }

    /**
     * Switches a shipped template on or off in every language (requirement 222, decision 638): a switched-off template
     * is not offered for letters, whatever the contact's letter language.
     */
    void setShippedActive(String code, boolean active) {
        if (ShippedTemplates.ALL.stream().noneMatch(s -> s.code().equals(code))) {
            throw notFound();
        }
        templates.insertMissing(ShippedTemplates.ALL);
        templates.setShippedActive(code, active);
    }

    void delete(long id, int version) {
        if (get(id).shipped()) {
            throw new ConflictException(ProblemCodes.TEMPLATE_SHIPPED,
                    "Shipped templates cannot be deleted. Deactivate the template instead.");
        }
        if (!templates.delete(id, version)) {
            throw new ConcurrentModificationException();
        }
    }

    /** Organizations for the email job. */
    @Transactional(readOnly = true)
    List<Long> organizationIds() {
        return dsl.select(DSL.field("organization_ids", Long.class))
                .from(DSL.table("organization_ids()")).fetch(Record1::value1);
    }

    static void validate(TemplateData data) {
        if (!TemplateRenderer.unknown(data.subject(), data.category()).isEmpty()) {
            throw new FieldValidationException("subject", "UnknownPlaceholder");
        }
        if (!TemplateRenderer.unknown(data.body(), data.category()).isEmpty()) {
            throw new FieldValidationException("body", "UnknownPlaceholder");
        }
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
