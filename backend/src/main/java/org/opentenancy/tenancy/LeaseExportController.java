package org.opentenancy.tenancy;

import static org.opentenancy.shared.export.ExportTable.Type.AMOUNT;
import static org.opentenancy.shared.export.ExportTable.Type.DATE;
import static org.opentenancy.shared.export.ExportTable.Type.TEXT;

import java.util.List;
import java.util.Locale;

import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.export.ExportFormat;
import org.opentenancy.shared.export.ExportResponses;
import org.opentenancy.shared.export.ExportTable;
import org.opentenancy.shared.export.Exports;
import org.opentenancy.shared.security.Permissions;
import org.opentenancy.tenancy.LeaseApi.LeaseSummaryResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The lease list as Excel or CSV with the filters and sorting of the screen (requirement 069). */
@RestController
@RequestMapping(ApiPaths.BASE)
@Tag(name = "Leases")
class LeaseExportController {

    private final LeaseService service;
    private final Exports exports;

    LeaseExportController(LeaseService service, Exports exports) {
        this.service = service;
        this.exports = exports;
    }

    @GetMapping(path = "/leases/export", produces = MediaType.APPLICATION_OCTET_STREAM_VALUE)
    @PreAuthorize(Permissions.REPORT_EXPORT)
    @Operation(operationId = "exportLeases", summary = "The lease list as Excel or CSV")
    ResponseEntity<byte[]> export(@Valid @ParameterObject PageQuery query,
            @RequestParam(required = false) List<LeaseStatus> status,
            @RequestParam(required = false) Long propertyId,
            @RequestParam(defaultValue = "XLSX") ExportFormat format,
            @RequestParam(required = false) String language) {
        Locale locale = ExportResponses.locale(language);
        List<LeaseSummaryResponse> rows = service.list(Exports.allRows(query), status == null ? List.of() : status,
                propertyId == null ? List.of() : List.of(propertyId)).map(s -> LeaseSummaryResponse.of(s, service.today())).items();
        ExportTable.Builder table = exports.table("LEASES", locale)
                .column(exports.text("export.col.lease", locale), TEXT)
                .column(exports.text("export.col.property", locale), TEXT)
                .column(exports.text("export.col.units", locale), TEXT)
                .column(exports.text("export.col.tenants", locale), TEXT)
                .column(exports.text("export.col.start", locale), DATE)
                .column(exports.text("export.col.end", locale), DATE)
                .column(exports.text("export.col.status", locale), TEXT)
                .column(exports.text("export.col.totalRent", locale), AMOUNT);
        if (query.q() != null) {
            table.filter(exports.text("export.filter.search", locale) + ": " + query.q());
        }
        for (LeaseSummaryResponse l : rows) {
            table.row(l.reference(), l.propertyName(), String.join(", ", l.unitNames()),
                    String.join("; ", l.tenantNames()), l.startDate(), l.endDate(), l.status().name(),
                    l.currentRent());
        }
        return exports.file("LEASES", table.build(), format, locale, "leases",
                "status=" + status + "; propertyId=" + propertyId + "; search=" + (query.q() != null));
    }
}
