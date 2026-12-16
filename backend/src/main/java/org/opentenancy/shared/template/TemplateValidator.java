package org.opentenancy.shared.template;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.UnaryOperator;

import org.opentenancy.shared.pdf.PdfRenderer;
import org.opentenancy.shared.pdf.RenderLimit;
import org.opentenancy.shared.template.TemplateFinding.Code;
import org.springframework.stereotype.Component;

/**
 * The full check before a template is saved (requirement 054): the rules of {@link TemplateChecker}, then a render
 * with example data to a PDF, which finds markup OpenHTMLtoPDF cannot lay out. The test render has the time limit of
 * previews; over it, it is a warning and the template can still be saved (requirement 217, decision 618).
 */
@Component
public class TemplateValidator {

    private static final int MAX_REASON = 200;

    private final SafeTemplateEngine engine;
    private final PdfRenderer pdf;
    private final RenderLimit limit;

    public TemplateValidator(SafeTemplateEngine engine, PdfRenderer pdf, RenderLimit limit) {
        this.engine = engine;
        this.pdf = pdf;
        this.limit = limit;
    }

    public List<TemplateFinding> validate(String source, List<TemplateVariable> variables) {
        return validate(source, variables, UnaryOperator.identity());
    }

    /**
     * Checks a template; {@code document} turns its HTML into a whole document for the test render (e.g. a footer
     * placed into the letter frame).
     */
    public List<TemplateFinding> validate(String source, List<TemplateVariable> variables,
            UnaryOperator<String> document) {
        TemplateChecker.Result result = TemplateChecker.check(source, variables);
        if (!result.ok()) {
            return result.findings();
        }
        List<TemplateFinding> findings = new ArrayList<>(result.findings());
        Map<String, Object> data = ExampleData.of(variables);
        try {
            limit.call(() -> pdf.pdf(document.apply(engine.render(result.template().orElseThrow(), data,
                    Locale.GERMANY))));
        } catch (RuntimeException e) {
            findings.add(finding(e));
        }
        return List.copyOf(findings);
    }

    /** A failed test render: an error, or over the time limit a warning (decision 618). */
    public static TemplateFinding finding(RuntimeException e) {
        if (RenderLimit.isTimeout(e)) {
            return TemplateFinding.warning(1, 1, Code.RENDER_TIMEOUT, Map.of());
        }
        return TemplateFinding.error(1, 1, Code.RENDER_FAILED, Map.of("reason", reason(e)));
    }

    /** The innermost message, shortened; example data only, so it holds no personal data. */
    private static String reason(Throwable e) {
        Throwable root = e;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        String message = root.getMessage() == null ? root.getClass().getSimpleName() : root.getMessage();
        message = message.lines().findFirst().orElse("");
        return message.length() > MAX_REASON ? message.substring(0, MAX_REASON) + "…" : message;
    }
}
