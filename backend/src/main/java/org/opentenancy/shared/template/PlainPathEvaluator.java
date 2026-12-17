package org.opentenancy.shared.template;

import java.util.Map;
import java.util.regex.Pattern;

import org.thymeleaf.context.IExpressionContext;
import org.thymeleaf.exceptions.TemplateProcessingException;
import org.thymeleaf.standard.expression.IStandardVariableExpression;
import org.thymeleaf.standard.expression.IStandardVariableExpressionEvaluator;
import org.thymeleaf.standard.expression.StandardExpressionExecutionContext;

/**
 * Evaluates the variable expressions of templates (ADR-027) without OGNL: only a plain path {@code a.b.c}, looked up
 * in the variables and then in maps. Anything else – method calls, {@code new}, static access, utility objects,
 * selections – is refused, so a template can only read prepared values even if it got past {@link TemplateChecker}.
 */
final class PlainPathEvaluator implements IStandardVariableExpressionEvaluator {

    static final PlainPathEvaluator INSTANCE = new PlainPathEvaluator();

    private static final Pattern PATH = Pattern.compile("[A-Za-z]\\w*+(?:\\.[A-Za-z]\\w*+)*+");

    private PlainPathEvaluator() {
    }

    @Override
    public Object evaluate(IExpressionContext context, IStandardVariableExpression expression,
            StandardExpressionExecutionContext expContext) {
        String path = expression.getExpression().strip();
        if (expression.getUseSelectionAsRoot() || !PATH.matcher(path).matches()) {
            // The expression is not echoed: it may come from a template and ends up in error responses.
            throw new TemplateProcessingException("Only plain variable paths are allowed in templates");
        }
        String[] parts = path.split("\\.");
        Object value = context.getVariable(parts[0]);
        for (int i = 1; i < parts.length && value != null; i++) {
            if (!(value instanceof Map<?, ?> map)) {
                throw new TemplateProcessingException("Only maps have fields in templates");
            }
            value = map.get(parts[i]);
        }
        return value;
    }
}
