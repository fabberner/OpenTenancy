package org.opentenancy.organization;

import java.time.Clock;
import java.util.Optional;
import java.util.Set;

import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.security.Permission;
import org.opentenancy.shared.tour.TourState;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Information about the logged-in user; contains no personal data beyond internal IDs. Opening the application takes
 * over the user's name and email from the identity provider, so others can assign tasks to them (requirement 017) and
 * administrators see who is who (requirement 022).
 */
@RestController
@RequestMapping(ApiPaths.BASE + "/me")
@Tag(name = "Me")
class MeController {

    private static final int MAX_NAME = 200;
    private static final int MAX_EMAIL = 320;

    private final AppUserRepository users;
    private final OrganizationRepository organizations;
    private final Clock clock;
    private final SetupRepository setup;

    MeController(AppUserRepository users, OrganizationRepository organizations, Clock clock, SetupRepository setup) {
        this.setup = setup;
        this.users = users;
        this.organizations = organizations;
        this.clock = clock;
    }

    record MeResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long userId,
            @Schema(requiredMode = RequiredMode.REQUIRED) long organizationId,
            @Schema(requiredMode = RequiredMode.REQUIRED) Set<Role> roles,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "What the user may do (ADR-016)")
            Set<Permission> permissions,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Interactive tour (requirement 052)")
            TourState tour,
            @Schema(description = "UI language chosen by the user (de, en); empty until they choose one (requirement 087)")
            String language,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "Language of the organization (de, en), the default for users without a choice")
            String organizationLanguage,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "Minutes without activity until the automatic logout (requirement 113)")
            int sessionTimeoutMinutes,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "Colour scheme of the organization (requirement 126): BLUE, GREEN, TEAL, VIOLET, "
                            + "BURGUNDY or GRAPHITE")
            String colourScheme,
            @Schema(description = "Id of the tour step where the tour was ended, to continue there (requirement 140)")
            String tourProgress,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "An administrator whose organization has not finished the setup assistant (requirement 154)")
            boolean setupPending) {
    }

    @Schema(name = "LanguageRequest")
    record LanguageRequest(
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "de or en") @NotNull @Pattern(regexp = "de|en")
            String language) {
    }

    @Schema(name = "TourRequest")
    record TourRequest(@Schema(requiredMode = RequiredMode.REQUIRED) @NotNull TourState state,
            @Schema(description = "Step where the tour was ended; empty when finished (requirement 140)")
            @Pattern(regexp = "[A-Za-z0-9.]{1,80}") String progress) {
    }

    @GetMapping
    @Operation(operationId = "getMe", summary = "Logged-in user with organization, roles and permissions")
    @Transactional
    MeResponse me(UserAuthentication authentication) {
        CurrentUser user = authentication.user();
        Jwt token = authentication.getToken();
        String name = claim(token, "name", MAX_NAME);
        if (name == null) {
            name = claim(token, "preferred_username", MAX_NAME);
        }
        users.recordLogin(user.userId(), name, claim(token, "email", MAX_EMAIL), clock.instant());
        Optional<Organization> organization = organizations.find(user.tenantId());
        return new MeResponse(user.userId(), user.tenantId(), user.roles(), user.permissions(),
                users.tour(user.userId()), users.language(user.userId()),
                organization.map(Organization::language).orElse("de"),
                organization.map(Organization::sessionTimeoutMinutes).orElse(30),
                organization.map(Organization::colourScheme).orElse(OrganizationNames.DEFAULT_SCHEME),
                users.tourProgress(user.userId()),
                user.permissions().contains(Permission.ORGANIZATION_ADMIN) && !setup.find().completed());
    }

    @PutMapping("/tour")
    @Operation(operationId = "setTour",
            summary = "Mark the interactive tour as seen or postponed, or offer it again (NEW)")
    @Transactional
    ResponseEntity<Void> setTour(@Valid @RequestBody TourRequest request, UserAuthentication authentication) {
        users.setTour(authentication.user().userId(), request.state(), request.progress(), clock.instant());
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/language")
    @Operation(operationId = "setLanguage", summary = "Store the UI language of the logged-in user (requirement 087)")
    @Transactional
    ResponseEntity<Void> setLanguage(@Valid @RequestBody LanguageRequest request,
            UserAuthentication authentication) {
        users.setLanguage(authentication.user().userId(), request.language());
        return ResponseEntity.noContent().build();
    }

    private static String claim(Jwt token, String name, int maxLength) {
        String value = token.getClaimAsString(name);
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.strip();
        return trimmed.length() > maxLength ? trimmed.substring(0, maxLength) : trimmed;
    }
}
