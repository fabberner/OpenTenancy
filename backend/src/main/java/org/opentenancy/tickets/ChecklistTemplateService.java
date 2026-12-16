package org.opentenancy.tickets;

import java.util.List;

import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.tickets.ChecklistTemplateRepository.ChecklistTemplate;
import org.opentenancy.tickets.ShippedChecklists.Section;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Checklist templates of site inspections (requirement 179, decision 494): the shipped "General inspection" in German
 * and English, changed and own templates; edited by administrators.
 */
@Service
@Transactional
class ChecklistTemplateService {

    private final ChecklistTemplateRepository templates;

    ChecklistTemplateService(ChecklistTemplateRepository templates) {
        this.templates = templates;
    }

    /** All templates; the shipped ones are created on first use. */
    List<ChecklistTemplate> list() {
        templates.insertMissing(ShippedChecklists.ALL);
        return templates.list();
    }

    ChecklistTemplate get(long id) {
        templates.insertMissing(ShippedChecklists.ALL);
        return templates.find(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    long create(String name, String language, List<Section> sections) {
        return templates.insert(name, language, valid(sections));
    }

    void update(long id, int version, String name, List<Section> sections) {
        get(id);
        if (!templates.update(id, version, name, valid(sections))) {
            throw new ConcurrentModificationException();
        }
    }

    /** Own templates are deleted; a shipped one can only be reset. */
    void delete(long id, int version) {
        if (get(id).shippedKey() != null) {
            throw new FieldValidationException("id", "Shipped");
        }
        if (!templates.delete(id, version)) {
            throw new ConcurrentModificationException();
        }
    }

    /** Sets a shipped template back to the shipped name and points. */
    void reset(long id, int version) {
        ChecklistTemplate template = get(id);
        if (template.shippedKey() == null) {
            throw new FieldValidationException("id", "NotShipped");
        }
        var shipped = ShippedChecklists.of(template.shippedKey(), template.language());
        if (!templates.update(id, version, shipped.name(), shipped.sections())) {
            throw new ConcurrentModificationException();
        }
    }

    private static List<Section> valid(List<Section> sections) {
        if (sections.stream().allMatch(s -> s.points().isEmpty())) {
            throw new FieldValidationException("sections", "NoPoints");
        }
        return sections.stream().filter(s -> !s.points().isEmpty()).toList();
    }
}
