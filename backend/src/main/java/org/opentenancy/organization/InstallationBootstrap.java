package org.opentenancy.organization;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import org.opentenancy.shared.tenant.TenantContext;
import org.jooq.DSLContext;
import org.jooq.impl.DSL;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Start of a self-hosted installation (requirement 081, decision 251):
 *
 * <ul>
 *   <li>refuses to start while a secret still has a placeholder value ({@code change-me}, {@code dev_only});</li>
 *   <li>creates the first organization and invites its administrator, only while the installation has no
 *   organization yet, so a restart creates nothing twice; when the first invitation expired unused, the next
 *   start invites again. The invitation link is written to a file for
 *   {@code setup.sh} (owner-readable only) and never logged.</li>
 * </ul>
 * In the mode {@code development} (default) it does nothing.
 */
@Component
class InstallationBootstrap implements ApplicationRunner {

    private static final Logger LOG = LoggerFactory.getLogger(InstallationBootstrap.class);

    /** Settings that hold secrets and must not keep a placeholder in production. */
    static final List<String> SECRETS = List.of("spring.datasource.password", "spring.liquibase.password",
            "app.documents.storage.secret-key", "spring.mail.password", "app.secret-key");
    private static final List<String> PLACEHOLDERS = List.of("change-me", "dev_only");

    private final Environment environment;
    private final DSLContext dsl;
    private final TransactionTemplate transactions;
    private final InvitationService invitations;
    private final String mode;
    private final String organizationName;
    private final String adminEmail;
    private final String adminLanguage;
    private final Path linkFile;

    @SuppressWarnings("java:S107") // The settings of the first start.
    InstallationBootstrap(Environment environment, DSLContext dsl, TransactionTemplate transactions,
            InvitationService invitations, @Value("${app.installation.mode:development}") String mode,
            @Value("${app.setup.organization-name:}") String organizationName,
            @Value("${app.setup.admin-email:}") String adminEmail,
            @Value("${app.setup.admin-language:de}") String adminLanguage,
            @Value("${app.setup.link-file:/run/ot-setup/first-admin-link}") String linkFile) {
        this.environment = environment;
        this.dsl = dsl;
        this.transactions = transactions;
        this.invitations = invitations;
        this.mode = mode;
        this.organizationName = organizationName;
        this.adminEmail = adminEmail;
        this.adminLanguage = adminLanguage;
        this.linkFile = Path.of(linkFile);
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!"self-hosted".equals(mode)) {
            return;
        }
        requireRealSecrets(name -> Optional.ofNullable(environment.getProperty(name)));
        if (organizationName.isBlank() || adminEmail.isBlank()) {
            return;
        }
        Long tenant = createOrganization(organizationName.strip(), language());
        if (tenant != null) {
            LOG.info("Created the first organization.");
        } else {
            tenant = organizationAwaitingAdmin();
            if (tenant == null) {
                LOG.info("Installation has an organization with an administrator or an open invitation already.");
                return;
            }
        }
        String link = TenantContext.callWithTenant(tenant, () -> invitations.inviteFirstAdministrator(adminEmail));
        writeLink(link);
        LOG.info("Invited the first administrator.");
    }

    /** The new organization's ID, or null when the installation has one already (database function, 0100). */
    Long createOrganization(String name, String language) {
        return transactions.execute(_ -> dsl.select(DSL.field("bootstrap_organization(?, ?)", Long.class,
                name, language)).fetchOne(0, Long.class));
    }

    /**
     * The only organization while it has no active administrator and no open invitation for one (the first
     * invitation expired, requirement 081), else null.
     */
    Long organizationAwaitingAdmin() {
        return transactions.execute(_ -> dsl.select(DSL.field("organization_awaiting_admin()", Long.class))
                .fetchOne(0, Long.class));
    }

    /** Fails the start when a secret is still a placeholder (requirement 081). */
    static void requireRealSecrets(java.util.function.Function<String, Optional<String>> property) {
        for (String name : SECRETS) {
            String value = property.apply(name).orElse("").toLowerCase(Locale.ROOT);
            if (PLACEHOLDERS.stream().anyMatch(value::contains)) {
                throw new IllegalStateException("The setting " + name
                        + " still has a placeholder value; run setup.sh or set a real secret in .env.");
            }
        }
    }

    private String language() {
        String language = adminLanguage.strip().toLowerCase(Locale.ROOT);
        return Map.of("de", "de", "en", "en").getOrDefault(language, "de");
    }

    private void writeLink(String link) {
        try {
            Files.createDirectories(linkFile.getParent());
            Files.writeString(linkFile, link + "\n", StandardCharsets.UTF_8, StandardOpenOption.CREATE,
                    StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);
            try {
                Files.setPosixFilePermissions(linkFile, PosixFilePermissions.fromString("rw-------"));
            } catch (UnsupportedOperationException _) {
                LOG.debug("No POSIX permissions for the link file");
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Could not write the invitation link for setup.sh", e);
        }
    }
}
