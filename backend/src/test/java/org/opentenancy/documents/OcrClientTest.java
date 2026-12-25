package org.opentenancy.documents;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The address of the text recognition container (requirement 168). */
class OcrClientTest {

    @ParameterizedTest
    @CsvSource({"http://ocr:8090,http://ocr:8090", "http://ocr:8090/,http://ocr:8090",
            "' http://ocr:8090/a//b/// ',http://ocr:8090/a//b"})
    void theAddressHasNoSlashAtItsEnd(String configured, String expected) {
        OcrClient client = new OcrClient(configured);

        assertThat(client.url()).isEqualTo(expected);
        assertThat(client.available()).isTrue();
    }

    @Test
    void withoutAnAddressThereIsNoTextRecognition() {
        assertThat(new OcrClient(null).available()).isFalse();
        assertThat(new OcrClient(" ").available()).isFalse();
    }
}
