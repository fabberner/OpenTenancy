package org.opentenancy.communication;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Locale;

import org.junit.jupiter.api.Test;
import org.springframework.context.support.ResourceBundleMessageSource;

/** The conditions of a permission letter with the surcharge note (requirement 220, decision 630). */
class RequestLettersTest {

    private static final String NOTE = "50.00 € a month from 01/09/2027 (§ 553 (2) BGB)";

    private final RequestLetters letters = new RequestLetters(null, messages());

    @Test
    void theSurchargeFollowsTheConditionsAsItsOwnParagraph() {
        assertThat(letters.conditionsText("Only the room facing the yard.", NOTE, Locale.ENGLISH))
                .isEqualTo("Only the room facing the yard.\n\nSubletting surcharge: " + NOTE);
        assertThat(letters.conditionsText("Nur das Zimmer zum Hof.", NOTE, Locale.GERMAN))
                .isEqualTo("Nur das Zimmer zum Hof.\n\nUntermietzuschlag: " + NOTE);
    }

    @Test
    void onlyASurchargeOrNeither() {
        assertThat(letters.conditionsText(null, NOTE, Locale.GERMAN)).isEqualTo("Untermietzuschlag: " + NOTE);
        assertThat(letters.conditionsText(" ", NOTE, Locale.ENGLISH)).isEqualTo("Subletting surcharge: " + NOTE);
        assertThat(letters.conditionsText("Only the room facing the yard.", null, Locale.ENGLISH))
                .isEqualTo("Only the room facing the yard.");
        assertThat(letters.conditionsText(null, " ", Locale.ENGLISH)).isEmpty();
    }

    private static ResourceBundleMessageSource messages() {
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        return messages;
    }
}
