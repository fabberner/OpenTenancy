package org.opentenancy.communication;

import java.util.Locale;

import org.opentenancy.communication.EmailTest.Problem;
import org.opentenancy.organization.StaffDirectory;
import org.opentenancy.organization.UserAuthentication;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.ProblemCodes;
import org.opentenancy.shared.security.Permissions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The email configuration of the installation and its test email (requirement 146); administrators only. */
@RestController
@RequestMapping(ApiPaths.BASE + "/organization")
@Tag(name = "Organization")
class EmailTestController {

    private final EmailTest test;
    private final StaffDirectory staff;
    private final SystemMailRoute route;

    EmailTestController(EmailTest test, StaffDirectory staff, SystemMailRoute route) {
        this.test = test;
        this.staff = staff;
        this.route = route;
    }

    record SystemMailboxResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) String address) {
    }

    record EmailSettingsResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Sender address of all emails") String from,
            @Schema(description = "SMTP server; empty when none is configured") String host,
            @Schema(requiredMode = RequiredMode.REQUIRED) int port,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "False: emails cannot be sent")
            boolean configured,
            @Schema(description = "The shared mailbox that sends the emails of the organization instead of the "
                    + "installation's server (requirement 218); empty: the installation's server")
            SystemMailboxResponse systemMailbox) {
    }

    record EmailTestResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean sent,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "The administrator's own address") String to,
            @Schema(description = "Why it failed") Problem problem) {

        @Override
        public String toString() {
            return "EmailTestResponse[sent=" + sent + ", problem=" + problem + ", redacted]";
        }
    }

    @GetMapping("/email")
    @Operation(operationId = "getEmailSettings", summary = "Sender and SMTP server of the installation")
    @PreAuthorize(Permissions.ORGANIZATION_ADMIN)
    EmailSettingsResponse settings() {
        EmailTest.Settings s = test.settings();
        return new EmailSettingsResponse(s.from(), s.host(), s.port(), s.configured(),
                route.sender().map(m -> new SystemMailboxResponse(m.mailboxId(), m.address())).orElse(null));
    }

    @PostMapping("/email-test")
    @Operation(operationId = "sendTestEmail",
            summary = "Send a test email to the administrator's own address, past the outbox (requirement 146)")
    @PreAuthorize(Permissions.ORGANIZATION_ADMIN)
    EmailTestResponse send(UserAuthentication authentication, Locale locale) {
        String to = staff.active(authentication.userId()).map(StaffDirectory.StaffMember::email)
                .filter(email -> !email.isBlank())
                .orElseThrow(() -> new ConflictException(ProblemCodes.NO_EMAIL_ADDRESS,
                        "Your user has no email address."));
        java.util.Optional<Problem> problem = test.send(to, locale);
        return new EmailTestResponse(problem.isEmpty(), to, problem.orElse(null));
    }
}
