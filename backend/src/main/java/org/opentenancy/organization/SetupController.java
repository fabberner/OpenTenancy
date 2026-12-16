package org.opentenancy.organization;

import java.time.Clock;
import java.util.List;

import org.opentenancy.organization.SetupRepository.SetupState;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.security.Permissions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The setup assistant of a new organization (requirement 154, decisions 406 and 407): which of its steps are done and
 * whether the setup is finished. Administrators only.
 */
@RestController
@RequestMapping(ApiPaths.BASE + "/organization/setup")
@Tag(name = "Organization")
@PreAuthorize(Permissions.ORGANIZATION_ADMIN)
class SetupController {

    /** The steps of the assistant (decision 407). */
    enum SetupStep {
        ORGANIZATION,
        USERS,
        TEMPLATES,
        EMAIL
    }

    record SetupResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) List<SetupStep> steps,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean completed) {

        static SetupResponse of(SetupState state) {
            return new SetupResponse(state.steps().stream().map(SetupStep::valueOf).toList(), state.completed());
        }
    }

    private final SetupRepository setup;
    private final Clock clock;

    SetupController(SetupRepository setup, Clock clock) {
        this.setup = setup;
        this.clock = clock;
    }

    @GetMapping
    @Operation(operationId = "getSetup", summary = "The state of the setup assistant")
    @Transactional(readOnly = true)
    SetupResponse get() {
        return SetupResponse.of(setup.find());
    }

    @PutMapping("/steps/{step}")
    @Operation(operationId = "completeSetupStep", summary = "Mark a step of the setup assistant as done")
    @Transactional
    SetupResponse step(@PathVariable SetupStep step) {
        setup.markStep(step.name());
        return SetupResponse.of(setup.find());
    }

    @PostMapping("/completion")
    @Operation(operationId = "finishSetup",
            summary = "Finish the setup assistant; it no longer opens by itself and the overview card disappears")
    @Transactional
    SetupResponse finish() {
        setup.complete(clock.instant());
        return SetupResponse.of(setup.find());
    }
}
