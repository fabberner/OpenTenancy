package org.opentenancy.organization;

import java.time.LocalDate;

import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.security.Permissions;
import org.opentenancy.shared.validation.EmailAddress;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Master data of the logged-in user's organization. All roles may read, only admins may change. */
@RestController
@RequestMapping(ApiPaths.BASE + "/organization")
@Tag(name = "Organization")
class OrganizationController {

    static final int NAME_MAX_LENGTH = 200;
    static final int SESSION_TIMEOUT_MIN = 5;
    static final int SESSION_TIMEOUT_MAX = 480;

    record OrganizationResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) String name,
            @Schema(description = "Charges are generated from this month on; empty for the start of each lease")
            LocalDate accountingStartDate,
            @Schema(description = "Sender name of letters and emails; empty: the name") String senderName,
            @Schema(description = "Reply-to address of emails") String replyToEmail,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "Language of letters to contacts without their own: de or en (requirement 057)")
            String language,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "Owners of rented units see charts in the owner portal (requirement 073)")
            boolean ownerPortalCharts,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "Minutes without activity until the automatic logout, 5-480 (requirement 113)")
            int sessionTimeoutMinutes,
            @Schema(requiredMode = RequiredMode.REQUIRED, allowableValues = {"BLUE", "GREEN", "TEAL", "VIOLET",
                    "BURGUNDY", "GRAPHITE"}, description = "Colour scheme of staff area and portal (requirement 126)")
            String colourScheme,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "Letters appear in the portal of their recipients (requirement 136)")
            boolean showLettersInPortal,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Send back unchanged with the next update")
            int version) {

        static OrganizationResponse of(Organization organization) {
            return new OrganizationResponse(organization.id(), organization.name(),
                    organization.accountingStartDate(), organization.senderName(), organization.replyToEmail(),
                    organization.language(), organization.ownerPortalCharts(), organization.sessionTimeoutMinutes(),
                    organization.colourScheme(), organization.showLettersInPortal(), organization.version());
        }
    }

    record OrganizationUpdateRequest(
            @NotBlank @Size(max = NAME_MAX_LENGTH) String name,
            @Schema(description = "Charges are generated from this month on (requirement 007)")
            LocalDate accountingStartDate,
            @Schema(description = "Sender name of letters and emails (requirement 019)") @Size(max = 200)
            String senderName,
            @Schema(description = "Reply-to address of emails") @Email(regexp = EmailAddress.REGEXP) @Size(max = 200)
            String replyToEmail,
            @Schema(description = "de or en; empty: unchanged") @Pattern(regexp = "de|en") String language,
            @Schema(description = "Charts in the owner portal; empty: unchanged") Boolean ownerPortalCharts,
            @Schema(description = "Minutes without activity until the automatic logout (5-480); empty: unchanged")
            @Min(SESSION_TIMEOUT_MIN) @Max(SESSION_TIMEOUT_MAX) Integer sessionTimeoutMinutes,
            @Schema(description = "Colour scheme (requirement 126); empty: unchanged")
            @Pattern(regexp = "BLUE|GREEN|TEAL|VIOLET|BURGUNDY|GRAPHITE") String colourScheme,
            @Schema(description = "Letters in the portal (requirement 136); empty: unchanged") Boolean showLettersInPortal,
            @NotNull @Schema(description = "Version of the loaded organization (optimistic locking)") Integer version) {
    }

    private final OrganizationRepository organizations;

    OrganizationController(OrganizationRepository organizations) {
        this.organizations = organizations;
    }

    @GetMapping
    @Operation(operationId = "getOrganization", summary = "Organization of the logged-in user")
    OrganizationResponse get(UserAuthentication authentication) {
        return organizations.find(authentication.tenantId())
                .map(OrganizationResponse::of)
                .orElseThrow(OrganizationController::notFound);
    }

    @PutMapping
    @Operation(operationId = "updateOrganization", summary = "Change the organization (ADMIN only)")
    @PreAuthorize(Permissions.ORGANIZATION_ADMIN)
    OrganizationResponse update(UserAuthentication authentication,
            @Valid @RequestBody OrganizationUpdateRequest request) {
        long id = authentication.tenantId();
        LocalDate accountingStart = request.accountingStartDate() == null ? null
                : request.accountingStartDate().withDayOfMonth(1);
        String language = request.language() != null ? request.language()
                : organizations.find(id).map(Organization::language).orElse("de");
        boolean charts = request.ownerPortalCharts() != null ? request.ownerPortalCharts()
                : organizations.find(id).map(Organization::ownerPortalCharts).orElse(true);
        int sessionTimeout = request.sessionTimeoutMinutes() != null ? request.sessionTimeoutMinutes()
                : organizations.find(id).map(Organization::sessionTimeoutMinutes).orElse(30);
        String colourScheme = request.colourScheme() != null ? request.colourScheme()
                : organizations.find(id).map(Organization::colourScheme).orElse(OrganizationNames.DEFAULT_SCHEME);
        boolean letters = request.showLettersInPortal() != null ? request.showLettersInPortal()
                : organizations.find(id).map(Organization::showLettersInPortal).orElse(true);
        return organizations.update(id, request.version(), request.name().strip(), accountingStart,
                        blankToNull(request.senderName()), blankToNull(request.replyToEmail()), language, charts,
                        sessionTimeout, colourScheme, letters)
                .map(OrganizationResponse::of)
                .orElseThrow(() -> organizations.find(id).isPresent()
                        ? new ConcurrentModificationException()
                        : notFound());
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
