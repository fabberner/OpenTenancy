package org.opentenancy.contacts;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import org.opentenancy.contacts.SelectionListRepository.Stored;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.security.Permissions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Selection lists of the contact form (decision 130): every role reads them, ADMIN and MANAGER change them. A list
 * an organization has not changed yet has the application's defaults and no version.
 */
@RestController
@RequestMapping(ApiPaths.BASE + "/selection-lists")
@Tag(name = "Selection lists")
class SelectionListController {

    record SelectionListResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) SelectionList list,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "In the order shown") List<String> entries,
            @Schema(description = "Empty while the list has the defaults; send back unchanged with the next update")
            Integer version) {

        static SelectionListResponse of(SelectionList list, Stored stored) {
            return stored == null
                    ? new SelectionListResponse(list, list.defaults(), null)
                    : new SelectionListResponse(list, stored.entries(), stored.version());
        }
    }

    record SelectionListsResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) List<SelectionListResponse> lists,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "All ISO 3166-1 alpha-2 country codes")
            List<String> countryCodes) {
    }

    record SelectionListRequest(
            @NotNull @Schema(requiredMode = RequiredMode.REQUIRED) List<@NotNull String> entries,
            @Schema(description = "Version of the loaded list; empty if it had the defaults") Integer version) {
    }

    private final SelectionListRepository lists;

    SelectionListController(SelectionListRepository lists) {
        this.lists = lists;
    }

    @GetMapping
    @Operation(operationId = "listSelectionLists", summary = "Salutations, academic titles and frequent countries")
    SelectionListsResponse all() {
        Map<SelectionList, Stored> stored = lists.findAll();
        return new SelectionListsResponse(
                Arrays.stream(SelectionList.values()).map(l -> SelectionListResponse.of(l, stored.get(l))).toList(),
                SelectionList.COUNTRY_CODES);
    }

    @PutMapping("/{list}")
    @Operation(operationId = "updateSelectionList", summary = "Replace the entries of a selection list")
    @PreAuthorize(Permissions.SELECTION_LISTS_WRITE)
    @Transactional
    SelectionListResponse update(@PathVariable SelectionList list,
            @Valid @RequestBody SelectionListRequest request) {
        List<String> entries = request.entries().stream().map(String::strip).toList();
        check(list, entries);
        boolean saved = request.version() == null
                ? lists.insert(list, entries)
                : lists.update(list, entries, request.version());
        if (!saved) {
            throw new ConcurrentModificationException();
        }
        return SelectionListResponse.of(list, lists.find(list).orElseThrow());
    }

    private static void check(SelectionList list, List<String> entries) {
        if (entries.isEmpty() || entries.size() > SelectionList.MAX_ENTRIES) {
            throw new FieldValidationException("entries", "Size");
        }
        if (new HashSet<>(entries).size() != entries.size()) {
            throw new FieldValidationException("entries", "DuplicateEntry");
        }
        if (!entries.stream().allMatch(list::accepts)) {
            throw new FieldValidationException("entries", "InvalidEntry");
        }
    }
}
