package org.opentenancy.portal;

import java.time.LocalDate;
import java.util.List;

import org.opentenancy.property.KeyQuery;
import org.opentenancy.shared.api.ApiPaths;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** "My keys" in the portal (requirement 176, decision 481): the keys issued to a lease of the tenant, read only. */
@RestController
@RequestMapping(ApiPaths.BASE + "/portal")
@Tag(name = "Portal")
class PortalKeyController {

    private final PortalScope scopes;
    private final KeyQuery keys;

    PortalKeyController(PortalScope scopes, KeyQuery keys) {
        this.scopes = scopes;
        this.keys = keys;
    }

    record PortalKeyResponse(@Schema(requiredMode = RequiredMode.REQUIRED) String keyTypeName,
            @Schema(requiredMode = RequiredMode.REQUIRED) String kind,
            @Schema(requiredMode = RequiredMode.REQUIRED) String number, LocalDate issuedOn) {
    }

    @GetMapping("/leases/{leaseId}/keys")
    @Operation(operationId = "listPortalLeaseKeys", summary = "Keys issued to a lease of the portal user")
    @Transactional(readOnly = true)
    List<PortalKeyResponse> keys(PortalAuthentication authentication, @PathVariable long leaseId) {
        scopes.of(authentication).requireLease(leaseId);
        return keys.ofLease(leaseId).stream()
                .map(k -> new PortalKeyResponse(k.keyTypeName(), k.kind(), k.number(), k.issuedOn())).toList();
    }
}
