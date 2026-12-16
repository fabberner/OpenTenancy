package org.opentenancy.desktop;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.opentenancy.organization.LocalLogins;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * First start of the desktop app (requirement 100): the app passes organization, name and email of the first
 * administrator, and the password in a file readable only by the user, which is deleted afterwards. While the
 * installation has an organization, nothing happens.
 */
@Component
@Profile("desktop")
class DesktopBootstrap implements ApplicationRunner {

    private static final Logger LOG = LoggerFactory.getLogger(DesktopBootstrap.class);

    private final LocalLogins logins;
    private final String organizationName;
    private final String language;
    private final String adminName;
    private final String adminEmail;
    private final String passwordFile;

    DesktopBootstrap(LocalLogins logins, @Value("${app.setup.organization-name:}") String organizationName,
            @Value("${app.setup.admin-language:de}") String language,
            @Value("${app.setup.admin-name:}") String adminName,
            @Value("${app.setup.admin-email:}") String adminEmail,
            @Value("${app.setup.admin-password-file:}") String passwordFile) {
        this.logins = logins;
        this.organizationName = organizationName;
        this.language = language;
        this.adminName = adminName;
        this.adminEmail = adminEmail;
        this.passwordFile = passwordFile;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (passwordFile.isBlank() || organizationName.isBlank() || adminEmail.isBlank() || adminName.isBlank()) {
            return;
        }
        Path file = Path.of(passwordFile);
        if (!Files.exists(file)) {
            return;
        }
        try {
            String password = Files.readString(file, StandardCharsets.UTF_8).strip();
            boolean created = logins.bootstrap(organizationName, "en".equals(language) ? "en" : "de", adminName,
                    adminEmail, password);
            LOG.info(created ? "Created the organization and its first administrator."
                    : "The installation has an organization already.");
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read the password of the first administrator", e);
        } finally {
            try {
                Files.deleteIfExists(file);
            } catch (IOException _) {
                LOG.warn("Could not delete the password file of the first start");
            }
        }
    }
}
