package org.opentenancy.templates;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Optional;
import java.util.Properties;

/**
 * Descriptions of template variables in German and English (requirement 056), from
 * {@code templates/variables*.properties}: looked up as {@code <file>.<path>}, then {@code <path>}, then shorter and
 * shorter ends of the path ({@code rows.amount} → {@code amount}); texts of the language file ({@code text.*}) share
 * one description.
 */
final class VariableDescriptions {

    private static final Properties ENGLISH = load("templates/variables.properties");
    private static final Properties GERMAN = load("templates/variables_de.properties");

    private VariableDescriptions() {
    }

    static String describe(String file, String path, Locale locale) {
        return find(file, path, locale).orElse(path);
    }

    static Optional<String> find(String file, String path, Locale locale) {
        Properties properties = Locale.GERMAN.getLanguage().equals(locale.getLanguage()) ? GERMAN : ENGLISH;
        if (path.equals("text") || path.startsWith("text.")) {
            return Optional.ofNullable(properties.getProperty("text"));
        }
        String specific = properties.getProperty(file + "." + path);
        if (specific != null) {
            return Optional.of(specific);
        }
        String rest = path;
        while (true) {
            String found = properties.getProperty(rest);
            if (found != null) {
                return Optional.of(found);
            }
            int dot = rest.indexOf('.');
            if (dot < 0) {
                return Optional.empty();
            }
            rest = rest.substring(dot + 1);
        }
    }

    private static Properties load(String resource) {
        Properties properties = new Properties();
        try (InputStream in = VariableDescriptions.class.getClassLoader().getResourceAsStream(resource)) {
            if (in == null) {
                throw new IllegalStateException("Missing " + resource);
            }
            properties.load(new InputStreamReader(in, StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return properties;
    }
}
