package org.opentenancy.organization;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mock.env.MockEnvironment;

/** The first start of a self-hosted installation (requirement 081). */
@ExtendWith(OutputCaptureExtension.class)
class InstallationBootstrapTest {

    @TempDir
    Path folder;

    private final InvitationService invitations = mock(InvitationService.class);

    @Test
    void placeholderSecretsStopTheStart() {
        assertThatThrownBy(() -> InstallationBootstrap.requireRealSecrets(name -> Optional.of(
                name.equals("spring.datasource.password") ? "ot_app_dev_only" : "s3cr3t")))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("spring.datasource.password")
                .hasMessageNotContaining("dev_only\"");
        assertThatThrownBy(() -> InstallationBootstrap.requireRealSecrets(name -> Optional.of(
                name.equals("app.documents.storage.secret-key") ? "CHANGE-ME" : "x")))
                .hasMessageContaining("secret-key");
        assertThatThrownBy(() -> InstallationBootstrap.requireRealSecrets(name -> Optional.of(
                name.equals("app.secret-key") ? "change-me" : "x"))).hasMessageContaining("app.secret-key");
        InstallationBootstrap.requireRealSecrets(name -> Optional.of("Kq8wP2xV"));
    }

    @Test
    void aNewInstallationGetsItsOrganizationAndTheLinkForSetup(CapturedOutput output) throws IOException {
        when(invitations.inviteFirstAdministrator("chef@example.com"))
                .thenReturn("https://verwaltung.example.com/invitation?token=abc");
        Path link = folder.resolve("setup/first-admin-link");
        bootstrap("self-hosted", link, 42L).run(null);

        verify(invitations).inviteFirstAdministrator("chef@example.com");
        assertThat(Files.readString(link)).isEqualTo("https://verwaltung.example.com/invitation?token=abc\n");
        assertThat(Files.getPosixFilePermissions(link)).hasToString("[OWNER_READ, OWNER_WRITE]");
        assertThat(output.getAll()).contains("Invited the first administrator").doesNotContain("token=abc")
                .doesNotContain("chef@example.com");
    }

    @Test
    void aRestartOrTheDevelopmentModeCreatesNothing() {
        Path link = folder.resolve("first-admin-link");
        bootstrap("self-hosted", link, null).run(null);
        bootstrap("development", link, 42L).run(null);

        verify(invitations, never()).inviteFirstAdministrator(anyString());
        assertThat(link).doesNotExist();
    }

    private InstallationBootstrap bootstrap(String mode, Path link, Long newOrganization) {
        MockEnvironment environment = new MockEnvironment();
        Map.of("spring.datasource.password", "Kq8wP2xV", "spring.liquibase.password", "Zt5yR7nM")
                .forEach(environment::setProperty);
        return new InstallationBootstrap(environment, null, null, invitations, mode, "Hausverwaltung Müller",
                "chef@example.com", "de", link.toString()) {
            @Override
            Long createOrganization(String name, String language) {
                assertThat(name).isEqualTo("Hausverwaltung Müller");
                assertThat(language).isEqualTo("de");
                return newOrganization;
            }

            @Override
            Long organizationAwaitingAdmin() {
                return null;
            }
        };
    }
}
