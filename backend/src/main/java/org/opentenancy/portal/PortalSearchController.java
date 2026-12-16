package org.opentenancy.portal;

import org.opentenancy.documents.DocumentArchive;
import org.opentenancy.documents.PortalDocuments.SharedDocument;
import org.opentenancy.portal.PortalRequestRepository.StoredRequest;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.tickets.PortalTickets.PortalTicket;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.function.Function;
import java.util.stream.Stream;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The small search of the portals (requirement 141, decision 377): the user's own documents, requests and damage
 * reports, in the same look as the staff search. It searches only what the portal lists already return, so it never
 * shows more than they do.
 */
@RestController
@RequestMapping(ApiPaths.BASE + "/portal/search")
@Tag(name = "Portal")
class PortalSearchController {

    private static final int LIMIT = 8;

    private final PortalService portal;
    private final PortalRequestService requests;
    private final DocumentArchive archive;

    PortalSearchController(PortalService portal, PortalRequestService requests, DocumentArchive archive) {
        this.portal = portal;
        this.requests = requests;
        this.archive = archive;
    }

    enum PortalSearchKind {
        DOCUMENT,
        REQUEST,
        TICKET
    }

    record PortalSearchHitResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) PortalSearchKind kind,
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(description = "Documents and tickets: title; requests: empty, the type names them") String label,
            @Schema(description = "Second line: file name, property or unit") String detail,
            @Schema(description = "Category of a document, type of a request") String type,
            @Schema(description = "Status of a ticket or request") String status,
            @Schema(description = "Documents found by their text: the passage, the words found between "
                    + "\u27E6 and \u27E7 (requirement 167)") String passage) {

        @Override
        public String toString() {
            return "PortalSearchHitResponse[kind=" + kind + ", id=" + id + ", redacted]";
        }
    }

    record PortalSearchGroupResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) PortalSearchKind kind,
            @Schema(requiredMode = RequiredMode.REQUIRED) int total,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<PortalSearchHitResponse> hits) {
    }

    @GetMapping
    @Operation(operationId = "searchPortal",
            summary = "Search the own documents, requests and damage reports of the portal user (requirement 141)")
    List<PortalSearchGroupResponse> search(PortalAuthentication authentication,
            @RequestParam @NotBlank @Size(min = 2, max = 100) String q) {
        String text = normalize(q.strip());
        List<PortalSearchGroupResponse> groups = new ArrayList<>();

        PageResponse<SharedDocument> documents = portal.documents(authentication,
                new PageQuery(0, LIMIT, null, q.strip()));
        // Documents are found by their text as well (requirement 167, decision 443); those show the passage.
        Map<Long, String> passages = archive.passages(documents.items().stream().map(SharedDocument::id).toList(),
                q.strip());
        add(groups, PortalSearchKind.DOCUMENT, (int) documents.totalItems(), documents.items().stream()
                .map(d -> new PortalSearchHitResponse(PortalSearchKind.DOCUMENT, d.id(),
                        d.description() == null || d.description().isBlank() ? d.fileName() : d.description(),
                        d.fileName(), d.category().name(), null, passages.get(d.id()))).toList());

        List<StoredRequest> ownRequests = requests.listOwn(authentication).stream()
                .filter(r -> matches(text, "#" + r.id(), r.type().name().replace('_', ' '), r.propertyName(),
                        r.unitName(), r.leaseReference()))
                .toList();
        add(groups, PortalSearchKind.REQUEST, ownRequests.size(), first(ownRequests,
                r -> new PortalSearchHitResponse(PortalSearchKind.REQUEST, r.id(), null,
                        join(r.propertyName(), r.unitName()), r.type().name(), r.status().name(), null)));

        List<PortalTicket> tickets = portal.tickets(authentication).stream()
                .filter(t -> matches(text, t.reference(), t.title(), t.propertyName(), t.unitName()))
                .toList();
        add(groups, PortalSearchKind.TICKET, tickets.size(), first(tickets,
                t -> new PortalSearchHitResponse(PortalSearchKind.TICKET, t.id(),
                        join(t.reference(), t.title()), join(t.propertyName(), t.unitName()), null,
                        t.status().name(), null)));
        return groups;
    }

    private static void add(List<PortalSearchGroupResponse> groups, PortalSearchKind kind, int total,
            List<PortalSearchHitResponse> hits) {
        if (total > 0) {
            groups.add(new PortalSearchGroupResponse(kind, total, hits));
        }
    }

    private static <T> List<PortalSearchHitResponse> first(List<T> items, Function<T, PortalSearchHitResponse> map) {
        return items.stream().limit(LIMIT).map(map).toList();
    }

    private static boolean matches(String text, String... values) {
        return Stream.of(values).anyMatch(v -> v != null && normalize(v).contains(text));
    }

    /** Lower case without accents, "ß" as "ss" – like {@code ot_unaccent} in the database. */
    static String normalize(String value) {
        String decomposed = Normalizer.normalize(value.replace("ß", "ss").replace("ẞ", "SS"), Normalizer.Form.NFD);
        return decomposed.replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }

    private static String join(String first, String second) {
        if (first == null) {
            return second;
        }
        return second == null ? first : first + " · " + second;
    }
}
