package org.opentenancy.organization;

import java.util.List;

import org.opentenancy.shared.api.ApiPaths;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Users of the organization, e.g. to assign tasks (requirement 017). */
@RestController
@RequestMapping(ApiPaths.BASE + "/users")
@Tag(name = "Users")
class UserController {

    private final AppUserRepository users;

    UserController(AppUserRepository users) {
        this.users = users;
    }

    record UserResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(description = "Empty until the user has opened the application once") String displayName,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "False for deactivated users, who cannot "
                    + "be assigned anymore") boolean active) {

        @Override
        public String toString() {
            return "UserResponse[id=" + id + ", redacted]";
        }
    }

    @GetMapping
    @Operation(operationId = "listUsers", summary = "Users of the organization by name")
    @Transactional(readOnly = true)
    List<UserResponse> list() {
        return users.findAll().stream().map(u -> new UserResponse(u.userId(), u.displayName(), u.active())).toList();
    }
}
