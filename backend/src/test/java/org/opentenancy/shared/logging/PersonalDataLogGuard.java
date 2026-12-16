package org.opentenancy.shared.logging;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.IThrowableProxy;
import ch.qos.logback.core.AppenderBase;
import org.junit.jupiter.api.extension.AfterAllCallback;
import org.junit.jupiter.api.extension.BeforeEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.slf4j.LoggerFactory;

/**
 * Requirement 128: no personal data in the log. Watches every log line of every integration test (registered by
 * {@code @IntegrationTest}) for email addresses, IBANs and the names of the demo and test data, and fails the test
 * class that logged one. Log messages and exception messages of the application and its libraries are checked; the
 * test infrastructure (GreenMail, Testcontainers) is not.
 */
public class PersonalDataLogGuard implements BeforeEachCallback, AfterAllCallback {

    private static final String NAME = "personal-data-guard";
    private static final Pattern EMAIL = Pattern.compile("[\\w.+-]+@[\\w-]+(\\.[\\w-]+)+");
    private static final Pattern IBAN =
            Pattern.compile("\\b[A-Z]{2}\\d{2}(?: ?[A-Z0-9]{4}){3,7}(?: ?[A-Z0-9]{1,4})?\\b");
    /** Names of the demo data (application-dev) and of fixtures used across tests. */
    private static final Pattern NAMES = Pattern.compile(
            "Jonas Schulz|Olivia Ahorn|Alice Admin|Mia Manager|Max Mustermann|Erika Mustermann|Lena Neu");
    private static final Guard GUARD = new Guard();

    @Override
    public void beforeEach(ExtensionContext context) {
        // Spring Boot resets the logging system when the first context starts; attach again if needed.
        Logger root = (Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
        if (root.getAppender(NAME) == null) {
            GUARD.setContext((LoggerContext) LoggerFactory.getILoggerFactory());
            GUARD.setName(NAME);
            GUARD.start();
            root.addAppender(GUARD);
        }
    }

    @Override
    public void afterAll(ExtensionContext context) {
        List<String> found = GUARD.drain();
        if (!found.isEmpty()) {
            throw new AssertionError("Personal data in the log of " + context.getDisplayName() + ": " + found);
        }
    }

    /** Whether a log text contains something that looks like personal data. */
    static boolean personal(String text) {
        return text != null && (EMAIL.matcher(text).find() || IBAN.matcher(text).find()
                || NAMES.matcher(text).find());
    }

    private static final class Guard extends AppenderBase<ILoggingEvent> {

        private final List<String> found = new ArrayList<>();

        @Override
        protected synchronized void append(ILoggingEvent event) {
            // The test infrastructure (the mail server of the tests, containers) is not the application.
            String logger = event.getLoggerName();
            if (logger.startsWith("com.icegreen.") || logger.startsWith("org.testcontainers.")) {
                return;
            }
            if (personal(event.getFormattedMessage())) {
                found.add(event.getLoggerName() + ": " + event.getFormattedMessage());
            }
            for (IThrowableProxy t = event.getThrowableProxy(); t != null; t = t.getCause()) {
                if (personal(t.getMessage())) {
                    found.add(event.getLoggerName() + ": " + t.getClassName() + ": " + t.getMessage());
                }
            }
        }

        synchronized List<String> drain() {
            List<String> copy = List.copyOf(found);
            found.clear();
            return copy;
        }
    }
}
