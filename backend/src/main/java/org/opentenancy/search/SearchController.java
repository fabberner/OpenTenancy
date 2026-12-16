package org.opentenancy.search;

import org.opentenancy.organization.UserAuthentication;
import org.opentenancy.search.SearchRepository.Group;
import org.opentenancy.search.SearchRepository.Hit;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.security.Permission;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import io.swagger.v3.oas.annotations.tags.Tag;

/**
 * The global search of the staff app (requirement 141, ADR-046): one call returns the hits grouped by kind, at most
 * {@code limit} per kind with the total, hits starting with the text first. Contacts are found by email and phone only
 * with PERSONAL_DATA_READ (decision 376). Every staff role may search; the hits carry only what the pages show.
 */
@RestController
@RequestMapping(ApiPaths.BASE + "/search")
@Tag(name = "Search")
class SearchController {

    private final SearchRepository search;

    SearchController(SearchRepository search) {
        this.search = search;
    }

    record SearchHitResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) SearchKind kind,
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "First line: name, number and title")
            String label,
            @Schema(description = "Second line: address, property or file name") String detail,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean archived,
            @Schema(description = "Kind of unit or contact, type of request, category of document") String type,
            @Schema(description = "Status of a ticket or request") String status,
            @Schema(description = "Documents: the record that holds the document") SearchKind ownerKind,
            Long ownerId,
            @Schema(description = "Documents found by their text: the passage, the words found between "
                    + "\u27E6 and \u27E7 (requirement 167)") String passage) {

        static SearchHitResponse of(Hit hit) {
            return new SearchHitResponse(hit.kind(), hit.id(), hit.label() == null ? "" : hit.label(), hit.detail(),
                    hit.archived(), hit.type(), hit.status(), hit.ownerKind(), hit.ownerId(),
                    hit.passage() == null || hit.passage().isBlank() ? null : hit.passage());
        }

        @Override
        public String toString() {
            return "SearchHitResponse[kind=" + kind + ", id=" + id + ", redacted]";
        }
    }

    record SearchGroupResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) SearchKind kind,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Hits of this kind in all") int total,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<SearchHitResponse> hits) {

        static SearchGroupResponse of(Group group) {
            return new SearchGroupResponse(group.kind(), group.total(),
                    group.hits().stream().map(SearchHitResponse::of).toList());
        }
    }

    @GetMapping
    @Operation(operationId = "search", summary = "Global search over properties, units, contacts, leases, tickets, "
            + "requests and documents, grouped by kind (requirement 141)")
    @Transactional(readOnly = true)
    List<SearchGroupResponse> search(UserAuthentication authentication,
            @RequestParam @NotBlank @Size(min = 2, max = 100) String q,
            @RequestParam(required = false) Set<SearchKind> kinds,
            @RequestParam(defaultValue = "5") @Min(1) @Max(50) int limit) {
        String text = q.strip();
        Set<SearchKind> wanted = kinds == null || kinds.isEmpty() ? EnumSet.allOf(SearchKind.class) : kinds;
        boolean personalData = authentication.user().has(Permission.PERSONAL_DATA_READ);
        List<Group> groups = new ArrayList<>();
        for (SearchKind kind : SearchKind.values()) {
            if (!wanted.contains(kind)) {
                continue;
            }
            groups.add(switch (kind) {
                case PROPERTY -> search.properties(text, limit);
                case UNIT -> search.units(text, limit);
                case CONTACT -> search.contacts(text, limit, personalData);
                case LEASE -> search.leases(text, limit);
                case TICKET -> search.tickets(text, limit);
                case REQUEST -> search.requests(text, limit);
                case DOCUMENT -> search.documents(text, limit, personalData);
            });
        }
        return groups.stream().filter(g -> g.total() > 0).map(SearchGroupResponse::of).toList();
    }
}
