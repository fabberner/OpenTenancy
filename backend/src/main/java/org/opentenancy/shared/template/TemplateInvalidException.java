package org.opentenancy.shared.template;

import java.util.List;
import java.util.Map;

import org.opentenancy.shared.api.ProblemCodes;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/**
 * A template (or a part of the letter layout) has errors: 400 with code {@code TEMPLATE_INVALID} and the findings per
 * part ({@code findings}), so the editor can mark them. The findings hold no personal data.
 */
public class TemplateInvalidException extends ErrorResponseException {

    private final transient Map<String, List<TemplateFinding>> findings;

    public TemplateInvalidException(Map<String, List<TemplateFinding>> findings) {
        super(HttpStatus.BAD_REQUEST, problem(findings), null);
        this.findings = Map.copyOf(findings);
    }

    public Map<String, List<TemplateFinding>> findings() {
        return findings;
    }

    private static ProblemDetail problem(Map<String, List<TemplateFinding>> findings) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "The template has errors.");
        problem.setProperty("code", ProblemCodes.TEMPLATE_INVALID);
        problem.setProperty("findings", findings);
        return problem;
    }
}
