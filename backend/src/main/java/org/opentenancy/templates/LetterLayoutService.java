package org.opentenancy.templates;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.ProblemCodes;
import org.opentenancy.shared.pdf.PageFrame;
import org.opentenancy.shared.pdf.PdfRenderer;
import org.opentenancy.shared.pdf.RenderLimit;
import org.opentenancy.shared.template.TemplateChecker;
import org.opentenancy.shared.template.TemplateFinding;
import org.opentenancy.shared.template.TemplateInvalidException;
import org.opentenancy.shared.template.TemplateValidator;
import org.opentenancy.shared.template.TemplateVariable;
import org.opentenancy.templates.LayoutTemplates.Part;
import org.opentenancy.templates.LetterFrames.Content;
import org.opentenancy.templates.LetterFrames.InfoRow;
import org.opentenancy.templates.TemplateImageRepository.ImageInfo;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * The letter layout and the image library of the organization (requirement 055, decisions 154, 155): reading,
 * checking, saving and resetting the layout, a preview as images of the pages, and the images with their limits.
 */
@Service
@Transactional
class LetterLayoutService {

    /** The layout in use; {@code version} is null while the shipped layout is used. */
    record Loaded(LetterLayout layout, Integer version) {
    }

    static final int MAX_IMAGES = 20;
    /** Records offered for the preview with a real record (requirement 217). */
    static final int SAMPLE_RECORDS = 20;
    static final int MAX_LIBRARY_BYTES = 5 * 1024 * 1024;
    private static final Pattern COLOR = Pattern.compile("#[0-9a-f]{6}");
    private static final Pattern IMAGE_NAME = Pattern.compile("[a-z][a-z0-9]{0,39}");

    private final LetterLayoutRepository layouts;
    private final TemplateImageRepository images;
    private final LetterFrames frames;
    private final TemplateValidator validator;
    private final PdfRenderer pdf;
    private final RenderLimit limit;
    private final Map<LayoutSampleSource.Kind, LayoutSampleSource> samples = new EnumMap<>(
            LayoutSampleSource.Kind.class);

    @SuppressWarnings("java:S107") // Layout, images, check, rendering, limit and the record sources.
    LetterLayoutService(LetterLayoutRepository layouts, TemplateImageRepository images, LetterFrames frames,
            TemplateValidator validator, PdfRenderer pdf, RenderLimit limit, List<LayoutSampleSource> sources) {
        this.layouts = layouts;
        this.images = images;
        this.frames = frames;
        this.validator = validator;
        this.pdf = pdf;
        this.limit = limit;
        sources.forEach(source -> samples.put(source.kind(), source));
    }

    @Transactional(readOnly = true)
    Loaded get() {
        return layouts.find().map(s -> new Loaded(s.layout(), s.version()))
                .orElseGet(() -> new Loaded(LetterLayout.shipped(), null));
    }

    /** Saves the layout after the check; the first save of an organization has no version. */
    Loaded save(LetterLayout layout, Integer version) {
        validate(layout);
        boolean saved = version == null ? layouts.insert(layout) : layouts.update(layout, version);
        if (!saved) {
            throw new ConcurrentModificationException();
        }
        return get();
    }

    /** Back to the shipped neutral layout; the images stay in the library. */
    void reset(int version) {
        if (!layouts.delete(version)) {
            throw new ConcurrentModificationException();
        }
    }

    /** The findings of the own HTML and CSS, per part; nothing is saved. */
    @Transactional(readOnly = true)
    Map<String, List<TemplateFinding>> check(LetterLayout layout) {
        List<TemplateVariable> variables = LayoutTemplates.variables(images.list().stream()
                .map(ImageInfo::name).toList());
        Map<String, List<TemplateFinding>> findings = new LinkedHashMap<>();
        for (Part part : Part.values()) {
            String source = LayoutTemplates.source(layout, part);
            findings.put(key(part), part == Part.CSS ? TemplateChecker.checkStyleSheet(source)
                    : validator.validate(source, variables, LetterLayoutService::document));
        }
        return findings;
    }

    /**
     * The pages of a sample letter in the given (unsaved) layout, as PNG data URIs; rendering has the time limit of
     * previews (requirement 217, L6).
     */
    @Transactional(readOnly = true)
    List<String> preview(LetterLayout layout, Locale locale) {
        validate(layout);
        boolean german = Locale.GERMAN.getLanguage().equals(locale.getLanguage());
        PageFrame frame = frames.build(layout, new Content(sampleRecipient(german), List.of(
                new InfoRow(german ? "Datum" : "Date", german ? "01.03.2027" : "01/03/2027"),
                new InfoRow(german ? "Mietvertrag" : "Lease", "M-000001"))), locale);
        Map<String, Object> variables = Map.of(
                "subject", german ? "Beispielbrief für das Briefbild" : "Sample letter for the letter layout",
                "paragraphs", sampleParagraphs(german));
        return limit.call(() -> PdfPages.images(pdf.render("layout-sample", variables, locale, frame)));
    }

    /**
     * The pages of a real record's letter in the given (unsaved) layout, as PNG data URIs (requirement 217, L54): the
     * record is loaded and rendered on the request thread like the real letter, in the recipient's language; the
     * page images have the time limit of previews. Nothing is stored.
     */
    @Transactional(readOnly = true)
    List<String> preview(LetterLayout layout, LayoutSampleSource.Kind kind, long recordId) {
        byte[] file = previewPdf(layout, kind, recordId);
        return limit.call(() -> PdfPages.images(file));
    }

    /** The PDF of a real record's letter in the given (unsaved) layout. */
    byte[] previewPdf(LetterLayout layout, LayoutSampleSource.Kind kind, long recordId) {
        validate(layout);
        LayoutSampleSource source = source(kind);
        return ScopedValue.where(LetterFrames.PREVIEW_LAYOUT, layout).call(() -> source.render(recordId));
    }

    /** The newest records of a kind for the preview, labelled without names. */
    @Transactional(readOnly = true)
    List<LayoutSampleSource.Sample> sampleRecords(LayoutSampleSource.Kind kind) {
        return source(kind).recent(SAMPLE_RECORDS);
    }

    private LayoutSampleSource source(LayoutSampleSource.Kind kind) {
        LayoutSampleSource source = samples.get(kind);
        if (source == null) {
            throw new IllegalStateException("No layout sample source for " + kind);
        }
        return source;
    }

    @Transactional(readOnly = true)
    List<TemplateVariable> variables() {
        return LayoutTemplates.variables(images.list().stream().map(ImageInfo::name).toList());
    }

    // --- image library ---

    @Transactional(readOnly = true)
    List<ImageInfo> images() {
        return images.list();
    }

    ImageInfo upload(String name, byte[] file) {
        String checkedName = imageName(name, null);
        ProcessedImage image = ProcessedImage.of(file);
        int[] usage = images.usage();
        if (usage[0] >= MAX_IMAGES || usage[1] + image.content().length > MAX_LIBRARY_BYTES) {
            throw new ConflictException(ProblemCodes.TEMPLATE_IMAGE_LIMIT,
                    "The image library holds at most 20 images and 5 MB.");
        }
        long id = images.insert(checkedName, image);
        return images.find(id).orElseThrow();
    }

    ImageInfo rename(long id, int version, String name) {
        ImageInfo image = image(id);
        String checkedName = imageName(name, id);
        if (!checkedName.equals(image.name())) {
            List<String> usages = usages(image, false);
            if (!usages.isEmpty()) {
                throw inUse(usages);
            }
        }
        if (!images.rename(id, version, checkedName)) {
            throw new ConcurrentModificationException();
        }
        return image(id);
    }

    void delete(long id, int version) {
        List<String> usages = usages(image(id), true);
        if (!usages.isEmpty()) {
            throw inUse(usages);
        }
        if (!images.delete(id, version)) {
            throw new ConcurrentModificationException();
        }
    }

    @Transactional(readOnly = true)
    TemplateImageRepository.Image content(long id) {
        return images.byId(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private ImageInfo image(long id) {
        return images.find(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    /** Where the image is used: as logo (by id) and by name in own HTML or CSS of the layout. */
    private List<String> usages(ImageInfo image, boolean includingLogo) {
        LetterLayout layout = get().layout();
        List<String> usages = new ArrayList<>();
        if (includingLogo && Long.valueOf(image.id()).equals(layout.logoImageId())) {
            usages.add("letter layout: logo");
        }
        if (LayoutTemplates.referencedImages(layout).contains(image.name())) {
            usages.add("letter layout");
        }
        return usages;
    }

    private String imageName(String name, Long exceptId) {
        String n = name == null ? "" : name.strip();
        if (!IMAGE_NAME.matcher(n).matches()) {
            throw new FieldValidationException("name", "ImageName");
        }
        if (images.nameTaken(n, exceptId)) {
            throw new ConflictException(ProblemCodes.TEMPLATE_IMAGE_NAME_TAKEN, "An image with this name exists.");
        }
        return n;
    }

    private static ConflictException inUse(List<String> usages) {
        return new ConflictException(ProblemCodes.TEMPLATE_IMAGE_IN_USE,
                "The image is used by: " + String.join(", ", usages));
    }

    private void validate(LetterLayout layout) {
        if (layout.senderLine() != null && layout.senderLine().length() > 200) {
            throw new FieldValidationException("senderLine", "Size");
        }
        if (!COLOR.matcher(layout.accentColor()).matches()) {
            throw new FieldValidationException("accentColor", "Pattern");
        }
        if (layout.footerColumns().size() > LetterLayout.MAX_COLUMNS
                || layout.footerColumns().stream().anyMatch(c -> c.size() > LetterLayout.MAX_LINES
                        || c.stream().anyMatch(line -> line == null || line.length() > LetterLayout.MAX_LINE_LENGTH))) {
            throw new FieldValidationException("footerColumns", "Size");
        }
        if (layout.logoImageId() != null && images.find(layout.logoImageId()).isEmpty()) {
            throw new FieldValidationException("logoImageId", "NotFound");
        }
        Map<String, List<TemplateFinding>> findings = check(layout);
        if (findings.values().stream().flatMap(List::stream).anyMatch(TemplateFinding::isError)) {
            throw new TemplateInvalidException(findings);
        }
    }

    static String key(Part part) {
        return switch (part) {
            case LETTERHEAD -> "letterhead";
            case FOLLOW_HEADER -> "followHeader";
            case FOOTER -> "footer";
            case CSS -> "css";
        };
    }

    /** A part of the layout as a whole document, for the test render of the check. */
    private static String document(String html) {
        return "<html><head><style>body { font-family: '" + PdfRenderer.FONT_FAMILY + "'; }"
                + LayoutTemplates.FRAME_CSS + "</style></head><body>"
                + "<div class=\"ot-frame-first ot-frame-letter\"><div class=\"ot-letterhead\">" + html
                + "</div></div><div class=\"ot-frame-content\"><p>Text</p></div></body></html>";
    }

    private static List<String> sampleRecipient(boolean german) {
        return german ? List.of("Frau", "Mia Beispiel", "Musterweg 3", "10115 Berlin")
                : List.of("Ms Mia Example", "Musterweg 3", "10115 Berlin");
    }

    /** Enough text for two pages, so the header of following pages shows. */
    private static List<String> sampleParagraphs(boolean german) {
        String salutation = german ? "Sehr geehrte Frau Beispiel," : "Dear Ms Example,";
        String text = german
                ? "dies ist ein Beispieltext, der zeigt, wie Ihre Briefe mit dem Briefbild aussehen: Briefkopf, "
                        + "Anschriftfeld für Fensterumschläge, Informationsblock, Fußzeile und Seitenzahlen. Der Text "
                        + "wird fortgesetzt, damit auch die zweite Seite mit der Kopfzeile der Folgeseiten sichtbar "
                        + "wird."
                : "this is a sample text showing how your letters look in the letter layout: letterhead, address "
                        + "field for window envelopes, information block, footer and page numbers. The text goes on "
                        + "so that the second page with the header of following pages shows as well.";
        List<String> paragraphs = new ArrayList<>();
        paragraphs.add(salutation);
        for (int i = 0; i < 12; i++) {
            paragraphs.add(text);
        }
        paragraphs.add(german ? "Mit freundlichen Grüßen" : "Kind regards");
        return paragraphs;
    }
}
