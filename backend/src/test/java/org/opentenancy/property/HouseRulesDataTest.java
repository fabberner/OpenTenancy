package org.opentenancy.property;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.opentenancy.property.HouseRulesForm.Duty;
import org.opentenancy.property.HouseRulesForm.Grilling;
import org.opentenancy.property.HouseRulesRepository.PropertyFacts;
import org.junit.jupiter.api.Test;

/** The sample text of house rules from the form (requirements 079, 173); texts as "key[args]". */
class HouseRulesDataTest {

    private static final PropertyFacts FACTS = new PropertyFacts("Lindenhof", "Lindenstraße", "12", "10969",
            "Berlin", null, null, "Hausverwaltung Beispiel", "post@example.org", false);

    @Test
    void theFormDecidesWhichSentencesAppear() {
        HouseRulesForm form = new HouseRulesForm("22:00", "07:00", false, null, null, Duty.ROTA, Duty.NONE, " ",
                false, null, null, null, false, Grilling.NOT_ALLOWED, null, null, null, false, null, null,
                "Erste Zeile\n\nZweite Zeile");
        List<String> all = paragraphs(HouseRulesService.sample(FACTS, form,
                (key, args) -> key + Arrays.toString(args)));

        assertThat(all).contains("quiet.night[22:00, 07:00]", "cleaning.ROTA[]", "grilling.NOT_ALLOWED[]",
                        "laundry.noBalcony[]", "contacts.management[Hausverwaltung Beispiel · post@example.org]",
                        "Erste Zeile", "Zweite Zeile")
                .noneMatch(p -> p.startsWith("quiet.midday") || p.startsWith("winter.")
                        || p.startsWith("waste.location") || p.startsWith("waste.separation")
                        || p.startsWith("doors.night") || p.startsWith("contacts.responsible")
                        || p.startsWith("contacts.caretaker"));
    }

    @Test
    void theDefaultsGiveTheUsualSentences() {
        assertThat(paragraphs(HouseRulesService.sample(FACTS, HouseRulesForm.defaults(),
                (key, args) -> key + Arrays.toString(args))))
                .contains("winter.SERVICE[]", "doors.night[]", "waste.separation[]")
                .noneMatch(p -> p.startsWith("additions"));
    }

    @Test
    void theDocumentCarriesNoSampleNote() {
        // Decision 463: "Sample – not legal advice" and the framework note are shown in the editor only.
        Map<String, Object> data = HouseRulesService.data(FACTS, List.of(new HouseRulesText.Section("Ruhe", "Text")),
                (key, args) -> key + Arrays.toString(args));
        assertThat(data).containsOnlyKeys("title", "property", "address", "sections")
                .containsEntry("address", "Lindenstraße 12, 10969 Berlin");
    }

    private static List<String> paragraphs(List<HouseRulesText.Section> sections) {
        return sections.stream().flatMap(s -> Arrays.stream(s.text().split("\n\n"))).toList();
    }
}
