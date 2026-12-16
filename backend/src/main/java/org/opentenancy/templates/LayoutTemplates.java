package org.opentenancy.templates;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.opentenancy.shared.template.TemplateVariable;

/**
 * The parts of the letter layout (requirement 055): the shipped templates of letterhead, header of following pages and
 * footer, the frame CSS, and the variables these templates may use (ADR-027).
 */
final class LayoutTemplates {

    /** The editable parts; also the keys of the findings. */
    enum Part {
        LETTERHEAD("letterhead"),
        FOLLOW_HEADER("follow-header"),
        FOOTER("footer"),
        CSS(null);

        private final String file;

        Part(String file) {
            this.file = file;
        }
    }

    static final String FRAME_CSS = load("frame.css");
    private static final Pattern IMAGE_REFERENCE = Pattern.compile("\\bimages\\.([a-z][a-z0-9]*)");

    private LayoutTemplates() {
    }

    static String shipped(Part part) {
        return part == Part.CSS ? "" : load(part.file + ".html");
    }

    /** The source of a part: the organization's own HTML or CSS, else the shipped one. */
    static String source(LetterLayout layout, Part part) {
        String own = switch (part) {
            case LETTERHEAD -> layout.letterheadHtml();
            case FOLLOW_HEADER -> layout.followHeaderHtml();
            case FOOTER -> layout.footerHtml();
            case CSS -> layout.css();
        };
        return own == null || own.isBlank() ? shipped(part) : own;
    }

    /** The library images the parts of a layout refer to by name ({@code images.<name>}). */
    static Set<String> referencedImages(LetterLayout layout) {
        Set<String> names = new LinkedHashSet<>();
        for (Part part : Part.values()) {
            Matcher matcher = IMAGE_REFERENCE.matcher(source(layout, part));
            while (matcher.find()) {
                names.add(matcher.group(1));
            }
        }
        return names;
    }

    /** The variables of the layout templates; {@code images} has one entry per image of the library. */
    static List<TemplateVariable> variables(Collection<String> imageNames) {
        List<TemplateVariable> images = new ArrayList<>();
        imageNames.forEach(name -> images.add(TemplateVariable.image(name, "Bild „" + name + "“ der Bilderbibliothek",
                "Image \"" + name + "\" of the image library")));
        return List.of(
                TemplateVariable.map("layout", "Briefbild", "Letter layout",
                        TemplateVariable.text("name", "Name der Organisation (Absender)",
                                "Name of the organization (sender)", "Demo Hausverwaltung A"),
                        TemplateVariable.text("senderLine", "Absenderzeile über der Anschrift",
                                "Sender line above the address", "Demo Hausverwaltung A · Lindenstraße 12 · 10115 Berlin"),
                        TemplateVariable.image("logo", "Logo (leer ohne Logo)", "Logo (empty without logo)"),
                        TemplateVariable.text("letterheadClass", "CSS-Klassen des Briefkopfs (Position des Logos)",
                                "CSS classes of the letterhead (position of the logo)",
                                "ot-letterhead-inner ot-logo-right"),
                        TemplateVariable.flag("hasFooterColumns", "Fußzeile hat Spalten", "Footer has columns"),
                        TemplateVariable.list("footerColumns", "Spalten der Fußzeile", "Columns of the footer", null,
                                TemplateVariable.list("lines", "Zeilen einer Spalte", "Lines of a column",
                                        "Telefon +49 30 1234567")),
                        TemplateVariable.flag("pageNumbers", "Seitenzahlen anzeigen", "Show page numbers")),
                new TemplateVariable("images", TemplateVariable.Kind.MAP, "Bilder der Bilderbibliothek",
                        "Images of the image library", null, images));
    }

    private static String load(String file) {
        try (InputStream in = LayoutTemplates.class.getClassLoader()
                .getResourceAsStream("templates/layout/" + file)) {
            if (in == null) {
                throw new IllegalStateException("Layout file missing: " + file);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
