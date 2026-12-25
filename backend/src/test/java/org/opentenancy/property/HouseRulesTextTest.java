package org.opentenancy.property;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

/** Paragraphs and lists of edited house rules (requirement 173, decision 466). */
class HouseRulesTextTest {

    @Test
    void blankLinesSeparateParagraphsAndDashLinesAreListItems() {
        String text = """
                Abstellen nur hier:
                - im Fahrradkeller
                * im Hof rechts
                • vor Haus B

                Bitte nicht im Treppenhaus,
                auch nicht kurz.
                """;

        assertThat(HouseRulesText.blocks(text)).containsExactly(
                HouseRulesText.block("Abstellen nur hier:", null),
                HouseRulesText.block(null, List.of("im Fahrradkeller", "im Hof rechts", "vor Haus B")),
                HouseRulesText.block("Bitte nicht im Treppenhaus, auch nicht kurz.", null));
    }

    @Test
    void aParagraphAfterAListInTheSameChunkIsItsOwnBlock() {
        assertThat(HouseRulesText.blocks("- a\n- b\nDanach Text.\r\n\r\n\r\nEnde")).containsExactly(
                HouseRulesText.block(null, List.of("a", "b")),
                HouseRulesText.block("Danach Text.", null),
                HouseRulesText.block("Ende", null));
        // A dash inside a sentence or without a space after it is no list item.
        assertThat(HouseRulesText.blocks("Ruhe 22-6 Uhr\n-kein Punkt")).containsExactly(
                HouseRulesText.block("Ruhe 22-6 Uhr -kein Punkt", null));
        assertThat(HouseRulesText.blocks("  \n ")).isEmpty();
    }

    @Test
    void templatesWithoutListsGetTheItemsAsParagraphsWithABullet() {
        Map<String, Object> data = HouseRulesText.templateData(
                new HouseRulesText.Section(" Fahrräder ", "Nur hier:\n- im Keller\n- im Hof"));

        assertThat(data).containsEntry("title", "Fahrräder")
                .containsEntry("paragraphs", List.of("Nur hier:", "• im Keller", "• im Hof"));
    }

    @Test
    void theSampleJoinsItsParagraphsWithBlankLines() {
        assertThat(HouseRulesText.of("Ruhezeiten", List.of("Nachtruhe 22–6 Uhr.", "Sonntags Ruhe.")).text())
                .isEqualTo("Nachtruhe 22–6 Uhr.\n\nSonntags Ruhe.");
    }

    @Test
    void severalBlankLinesWithSpacesAreOneSeparator() {
        assertThat(HouseRulesText.blocks("a\n \t\n\f\n\r\n  b\nc")).containsExactly(
                HouseRulesText.block("a", null),
                HouseRulesText.block("b c", null));
    }

    @Test
    void manyBlankLinesAndSpacesAreReadQuickly() {
        String text = "a\n-" + " ".repeat(100_000) + "b" + "\n ".repeat(50_000) + "c";

        assertThat(assertTimeoutPreemptively(Duration.ofSeconds(2), () -> HouseRulesText.blocks(text)))
                .containsExactly(HouseRulesText.block("a", null),
                        HouseRulesText.block(null, List.of("b")), HouseRulesText.block("c", null));
    }

    @Test
    void aSingleWindowsLineBreakDoesNotSeparateParagraphs() {
        String text = "Bitte nicht im Treppenhaus,\r\nauch nicht kurz.\r\n \r\nDanke.\r\n- a\r\n- b";

        assertThat(HouseRulesText.blocks(text))
                .containsExactly(HouseRulesText.block("Bitte nicht im Treppenhaus, auch nicht kurz.", null),
                        HouseRulesText.block("Danke.", null), HouseRulesText.block(null, List.of("a", "b")));
    }
}
