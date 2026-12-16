package org.opentenancy.app;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;
import java.util.function.Function;
import org.junit.Test;

/** Files in the app (decision 353); the same cases as FileHandoffTests.swift. */
public class HandedFileTest {

    private static final Function<String, String> EXTENSIONS =
            Map.of("application/pdf", "pdf", "image/jpeg", "jpg")::get;

    @Test
    public void readsAFileAndATooLargeOne() {
        String data = Base64.getEncoder().encodeToString("a;b".getBytes(StandardCharsets.UTF_8));
        HandedFile file = HandedFile.parse("{\"name\":\"leases.csv\",\"type\":\"text/csv\",\"data\":\"" + data + "\"}");
        assertEquals("leases.csv", file.name);
        assertEquals("text/csv", file.type);
        assertArrayEquals("a;b".getBytes(StandardCharsets.UTF_8), file.data);

        HandedFile large = HandedFile.parse("{\"name\":\"datev.zip\",\"tooLarge\":true}");
        assertEquals("datev.zip", large.name);
        assertTrue(large.tooLarge());
    }

    @Test
    public void ignoresAnythingElse() {
        assertNull(HandedFile.parse("not json"));
        assertNull(HandedFile.parse("{\"type\":\"text/csv\",\"data\":\"\"}"));
        assertNull(HandedFile.parse("{\"name\":\"a.pdf\",\"data\":\"%%%\"}"));
        assertNull(HandedFile.parse("{\"name\":\"a.pdf\"}"));
    }

    @Test
    public void previewsPdfsAndPicturesOnly() {
        assertTrue(HandedFile.preview("application/pdf", "x"));
        assertTrue(HandedFile.preview("image/jpeg", "x"));
        assertTrue(HandedFile.preview("", "Abrechnung.PDF"));
        assertFalse(HandedFile.preview("text/csv", "leases.csv"));
        assertFalse(HandedFile.preview("", "datev.zip"));
    }

    @Test
    public void keepsNamesInsideTheFolder() {
        assertEquals("passwd.pdf", HandedFile.safeName("../../etc/passwd.pdf", "", EXTENSIONS));
        assertEquals("c.csv", HandedFile.safeName("a\\b\\c.csv", "", EXTENSIONS));
        assertEquals("file", HandedFile.safeName("..", "", EXTENSIONS));
        assertEquals("file.pdf", HandedFile.safeName("", "application/pdf", EXTENSIONS));
        assertEquals("Fotos Keller-12.jpg", HandedFile.safeName("Fotos Keller-12", "image/jpeg", EXTENSIONS));
        assertEquals("ab.csv", HandedFile.safeName("a:b\u0000.csv", "", EXTENSIONS));
    }
}
