package org.opentenancy.shared.jobs;

import java.time.Instant;
import java.util.List;

import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.jobs.OperatingProblems.Open;
import org.opentenancy.shared.security.Permissions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The open technical problems for the overview of administrators (requirement 208). */
@RestController
@RequestMapping(ApiPaths.BASE + "/operating-problems")
@Tag(name = "Operating problems")
class OperatingProblemController {

    private final OperatingProblems problems;

    OperatingProblemController(OperatingProblems problems) {
        this.problems = problems;
    }

    @Schema(name = "OperatingProblemResponse")
    record OperatingProblemResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) OperatingProblem problem,
            @Schema(requiredMode = RequiredMode.REQUIRED) Instant since,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "Records that failed; 0 when the job failed as a whole") int failed,
            @Schema(description = "One of the failed records") Long recordId) {

        static OperatingProblemResponse of(Open open) {
            return new OperatingProblemResponse(open.problem(), open.since(), open.failed(), open.recordId());
        }
    }

    @GetMapping
    @PreAuthorize(Permissions.ORGANIZATION_ADMIN)
    @Operation(operationId = "listOperatingProblems", summary = "Open technical problems, oldest first")
    List<OperatingProblemResponse> list() {
        return problems.open().stream().map(OperatingProblemResponse::of).toList();
    }
}
