package org.opentenancy.shared;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.jooq.DSLContext;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Writes the database diagrams of the developer documentation (requirement 078, decision 247) to
 * {@code docs/developer/database/}: one Markdown file per module with a Mermaid {@code erDiagram} of its tables, read
 * from the catalog of the migrated database. CI fails if the checked-in files differ (like {@code openapi.yaml}).
 * Every table must be mapped to a module here; an unmapped table fails with its name.
 */
@IntegrationTest
class DatabaseDiagramTest {

    private static final Path FOLDER = Path.of("../docs/developer/database");
    private static final Path CHANGELOG = Path.of("src/main/resources/db/changelog");

    /** Columns every tenant table has (ADR-002, ADR-013); left out of the diagrams. */
    private static final Set<String> COMMON_COLUMNS = Set.of("tenant_id", "created_at", "created_by", "updated_at",
            "updated_by", "version");

    /** Liquibase bookkeeping, not part of the application's model. */
    private static final Set<String> IGNORED = Set.of("databasechangelog", "databasechangeloglock");

    /** The diagrams: file name, title, description and tables, in the order of the index. */
    private record Diagram(String file, String title, String description, List<String> tables) {
    }

    private static final List<Diagram> DIAGRAMS = List.of(
            new Diagram("organization", "Organization and users",
                    "The tenant (organization), staff users with roles, invitations, selection lists, the local "
                            + "logins of the desktop app and the state of the setup assistant.",
                    List.of("organization", "app_user", "user_picture", "user_role", "invitation", "selection_list",
                            "local_user_credential", "organization_setup")),
            new Diagram("property", "Properties, units and meters",
                    "Properties with buildings and units, ownerships, components, meters and readings, heating, "
                            + "service contracts, the key register.",
                    List.of("property", "building", "unit", "ownership", "component", "meter", "meter_reading",
                            "reading_request", "heating_setup", "fuel_stock", "house_rules", "service_contract",
                            "service_contract_scope", "service_contract_amount", "locking_system", "key_type", "key_lock",
                            "key_item", "key_event", "key_handover")),
            new Diagram("contacts", "Contacts",
                    "Persons and companies with addresses and bank accounts.",
                    List.of("contact", "contact_address", "bank_account", "contact_export")),
            new Diagram("tenancy", "Leases",
                    "Leases with units, parties and occupants, rent terms and increases, contracts, subsidies, "
                            + "handover protocols and re-letting.",
                    List.of("lease", "lease_unit", "lease_party", "lease_occupant", "lease_permission",
                            "lease_subsidy_exemption", "lease_contract", "rent_term", "rent_component",
                            "rent_increase", "occupancy_period", "price_index_value", "housing_entitlement",
                            "handover_protocol", "handover_room", "handover_item", "handover_key",
                            "handover_meter_reading", "handover_participant", "listing", "listing_viewing",
                            "applicant", "applicant_document")),
            new Diagram("accounting-payments", "Accounting: charges, payments, bills",
                    "Charges and payments with their allocation, managed bank accounts and imports, bills, "
                            + "dunning, deposits and the DATEV export.",
                    List.of("charge", "payment", "payment_allocation", "sepa_mandate", "direct_debit_run",
                            "direct_debit_line", "managed_bank_account",
                            "managed_bank_account_property", "bank_statement_import", "bill", "dunning_policy",
                            "dunning_level", "dunning_notice", "dunning_notice_item", "deposit", "deposit_interest",
                            "deposit_settlement", "deposit_deduction", "datev_client", "datev_client_property",
                            "datev_account_mapping", "datev_personal_account", "datev_export")),
            new Diagram("accounting-statements", "Accounting: statements",
                    "Cost types and allocation rules, statement positions, utility statement runs with their checks, "
                            + "owner statements, management fees and the monthly owner reports.",
                    List.of("cost_type", "cost_allocation_rule", "cost_allocation_rule_unit",
                            "cost_allocation_rule_part", "unit_allocation_value", "statement_position",
                            "statement_position_cost_type", "utility_statement_run", "utility_statement",
                            "utility_statement_line", "utility_statement_external_total", "external_cost_share",
                            "utility_statement_check_ack", "statement_check_settings", "management_fee",
                            "owner_statement", "owner_statement_share", "owner_statement_line",
                            "owner_statement_item", "owner_payout", "owner_report")),
            new Diagram("finance", "Landlord finances",
                    "Loans with their properties, events and payments; building depreciation.",
                    List.of("loan", "loan_property", "loan_event", "loan_payment", "building_depreciation")),
            new Diagram("condominium", "Condominium (WEG)",
                    "Communities, budgets, reserves, statements, unit accounts, meetings, resolutions and the "
                            + "advisory board.",
                    List.of("community", "community_bank_account", "budget", "budget_line", "budget_unit_amount",
                            "reserve", "special_levy", "community_statement", "unit_statement", "unit_account",
                            "meeting", "agenda_item", "attendance", "vote", "resolution", "resolution_annotation",
                            "written_resolution", "written_consent", "advisory_board_member")),
            new Diagram("documents", "Documents",
                    "Stored documents of all modules (S3, ADR-004), the picture groups of properties and units, and the "
                            + "optional Paperless-ngx connection with the document inbox (ADR-050).",
                    List.of("document", "document_text", "picture_group", "picture_group_bill",
                            "paperless_connection", "paperless_filing", "paperless_assignment",
                            "paperless_inbox_state", "paperless_export", "paperless_export_item")),
            new Diagram("communication", "Templates and communication",
                    "Document templates, the letter layout and its images, letter templates, letters, the "
                            + "email outbox, the notes of calls, emails and conversations, the notifications of "
                            + "staff, the connected mailboxes, the circulars to the tenants of a property and the "
                            + "documents sent for confirmation by link.",
                    List.of("document_template", "template_image", "letter_layout", "letter_template", "letter",
                            "outgoing_email", "contact_note", "contact_note_link", "notification",
                            "notification_preference", "mailbox", "circular", "circular_recipient",
                            "confirmation_request", "confirmation_recipient")),
            new Diagram("tickets", "Tickets and tasks",
                    "Damage reports and requests with events; tasks; the inspection plan and site inspections.",
                    List.of("ticket", "ticket_event", "contractor_order", "contractor_slot", "ticket_document", "task", "inspection", "inspection_event",
                            "checklist_template", "site_inspection", "site_inspection_item",
                            "site_inspection_photo")),
            new Diagram("metering", "Consumption information",
                    "Accesses to metering companies (bved web service or files), their billing and residential units "
                            + "mapped to properties and units, the monthly consumption and the information sent.",
                    List.of("metering_service", "metering_billing_unit", "metering_residential_unit",
                            "monthly_consumption", "consumption_information")),
            new Diagram("processes", "Processes", "Process templates, running processes, steps and schedules.",
                    List.of("process_template", "process", "process_step", "process_schedule")),
            new Diagram("appointments", "Appointments",
                    "Appointments with participants, offered time slots and the personal calendar feeds.",
                    List.of("appointment", "appointment_participant", "appointment_offer", "appointment_slot",
                            "calendar_feed")),
            new Diagram("sales", "Sales", "Sales of units with buyers and items.",
                    List.of("sale", "sale_buyer", "sale_item")),
            new Diagram("portal", "Portal",
                    "Portal accounts of tenants and owners, access codes, requests and documents sent to the portals.",
                    List.of("portal_account", "portal_picture", "portal_access", "portal_request", "portal_request_message",
                            "document_dispatch", "document_dispatch_document", "document_dispatch_recipient")),
            new Diagram("infrastructure", "Shared infrastructure",
                    "Job locks, the audit log, bulk runs, report exports, full exports and imports, and the backup "
                            + "problems of the installation; no domain logic.",
                    List.of("shedlock", "audit_entry", "audit_column_rule", "audit_parent", "bulk_run",
                            "bulk_run_item", "report_export", "installation_alert", "data_transfer",
                            "export_schedule", "job_state", "operating_problem")));

    private record Column(String name, String type, boolean nullable) {
    }

    private record ForeignKey(String table, String referenced, List<String> columns) {
    }

    @Autowired
    private TestDatabase database;

    @Test
    void writesTheDatabaseDiagrams() throws IOException {
        DSLContext owner = database.asOwner();
        Set<String> tables = new TreeSet<>(owner.fetch("""
                SELECT c.relname FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace
                WHERE n.nspname = 'public' AND c.relkind IN ('r', 'p') AND NOT c.relispartition
                """).getValues(0, String.class));
        tables.removeAll(IGNORED);
        Map<String, String> moduleOf = new LinkedHashMap<>();
        DIAGRAMS.forEach(d -> d.tables().forEach(t -> moduleOf.put(t, d.file())));
        Set<String> unmapped = new TreeSet<>(tables);
        unmapped.removeAll(moduleOf.keySet());
        assertThat(unmapped).as("Tables without a module in DatabaseDiagramTest.DIAGRAMS").isEmpty();
        Set<String> gone = new TreeSet<>(moduleOf.keySet());
        gone.removeAll(tables);
        assertThat(gone).as("Mapped tables that do not exist").isEmpty();

        Map<String, List<Column>> columns = new LinkedHashMap<>();
        owner.fetch("""
                SELECT table_name, column_name, udt_name, is_nullable FROM information_schema.columns
                WHERE table_schema = 'public' ORDER BY table_name, ordinal_position
                """).forEach(r -> columns.computeIfAbsent(r.get(0, String.class), k -> new ArrayList<>())
                .add(new Column(r.get(1, String.class), type(r.get(2, String.class)),
                        "YES".equals(r.get(3, String.class)))));
        Map<String, Set<String>> primaryKeys = new LinkedHashMap<>();
        owner.fetch("""
                SELECT c.conrelid::regclass::text, a.attname FROM pg_constraint c
                JOIN pg_attribute a ON a.attrelid = c.conrelid AND a.attnum = ANY (c.conkey)
                WHERE c.contype = 'p' AND c.connamespace = 'public'::regnamespace
                """).forEach(r -> primaryKeys.computeIfAbsent(r.get(0, String.class), k -> new LinkedHashSet<>())
                .add(r.get(1, String.class)));
        List<ForeignKey> foreignKeys = new ArrayList<>();
        owner.fetch("""
                SELECT c.conrelid::regclass::text, c.confrelid::regclass::text,
                       (SELECT string_agg(a.attname, ',' ORDER BY k.ord) FROM unnest(c.conkey) WITH ORDINALITY
                            AS k (attnum, ord)
                        JOIN pg_attribute a ON a.attrelid = c.conrelid AND a.attnum = k.attnum)
                FROM pg_constraint c
                WHERE c.contype = 'f' AND c.connamespace = 'public'::regnamespace AND NOT EXISTS (
                    SELECT 1 FROM pg_inherits i WHERE i.inhrelid = c.conrelid)
                ORDER BY 1, 3
                """).forEach(r -> {
                    List<String> own = new ArrayList<>(List.of(r.get(2, String.class).split(",")));
                    own.removeIf(c -> c.equals("tenant_id") && own.size() > 1);
                    if (!own.isEmpty() && !(own.equals(List.of("tenant_id"))
                            && "organization".equals(r.get(1, String.class)))
                            && !own.equals(List.of("created_by")) && !own.equals(List.of("updated_by"))) {
                        foreignKeys.add(new ForeignKey(r.get(0, String.class), r.get(1, String.class), own));
                    }
                });
        Map<String, String> changesets = changesets();

        Files.createDirectories(FOLDER);
        StringBuilder index = new StringBuilder("""
                # Database diagrams

                Generated by `DatabaseDiagramTest` from the migrated schema (requirement 078); do not edit by hand. \
                Run `./gradlew integrationTest --tests '*DatabaseDiagramTest'` in `backend/` after a changeset and \
                commit the result.

                Every tenant table also has `tenant_id` (row-level security, ADR-002) and the audit fields \
                `created_at`, `created_by`, `updated_at`, `updated_by`, `version` (ADR-013); they are left out of the \
                diagrams, as are the references to `organization` and `app_user` through them.

                | Module | Tables |
                | --- | --- |
                """);
        for (Diagram d : DIAGRAMS) {
            index.append("| [").append(d.title()).append("](").append(d.file()).append(".md) | ")
                    .append(d.tables().size()).append(" |\n");
            Files.writeString(FOLDER.resolve(d.file() + ".md"), diagram(d, columns, primaryKeys, foreignKeys,
                    moduleOf, changesets), StandardCharsets.UTF_8);
        }
        Files.writeString(FOLDER.resolve("README.md"), index.toString(), StandardCharsets.UTF_8);
    }

    private static String diagram(Diagram d, Map<String, List<Column>> columns, Map<String, Set<String>> primaryKeys,
            List<ForeignKey> foreignKeys, Map<String, String> moduleOf, Map<String, String> changesets) {
        Set<String> own = new LinkedHashSet<>(d.tables());
        StringBuilder md = new StringBuilder("# ").append(d.title()).append("\n\n").append(d.description())
                .append(" Generated by `DatabaseDiagramTest`; see the [index](README.md).\n\n```mermaid\nerDiagram\n");
        for (String table : d.tables()) {
            md.append("    ").append(table).append(" {\n");
            Set<String> keys = primaryKeys.getOrDefault(table, Set.of());
            Set<String> fkColumns = new LinkedHashSet<>();
            foreignKeys.stream().filter(f -> f.table().equals(table)).forEach(f -> fkColumns.addAll(f.columns()));
            for (Column c : columns.getOrDefault(table, List.of())) {
                if (COMMON_COLUMNS.contains(c.name()) && !keys.contains(c.name())) {
                    continue;
                }
                List<String> marks = new ArrayList<>();
                if (keys.contains(c.name())) {
                    marks.add("PK");
                }
                if (fkColumns.contains(c.name())) {
                    marks.add("FK");
                }
                md.append("        ").append(c.type()).append(' ').append(c.name())
                        .append(marks.isEmpty() ? "" : " " + String.join(",", marks))
                        .append(c.nullable() ? "" : " \"not null\"").append('\n');
            }
            md.append("    }\n");
        }
        Set<String> external = new TreeSet<>();
        for (ForeignKey f : foreignKeys) {
            if (!own.contains(f.table())) {
                continue;
            }
            if (own.contains(f.referenced())) {
                md.append("    ").append(f.referenced()).append(" ||--o{ ").append(f.table()).append(" : \"")
                        .append(String.join(", ", f.columns())).append("\"\n");
            } else {
                external.add("`" + f.table() + "." + String.join(", ", f.columns()) + "` → ["
                        + f.referenced() + "](" + moduleOf.getOrDefault(f.referenced(), "infrastructure") + ".md)");
            }
        }
        md.append("```\n");
        if (!external.isEmpty()) {
            md.append("\n## References to other modules\n\n");
            external.forEach(e -> md.append("- ").append(e).append('\n'));
        }
        md.append("\n## Tables\n\n| Table | Created by changeset |\n| --- | --- |\n");
        for (String table : d.tables()) {
            md.append("| `").append(table).append("` | ").append(changesets.getOrDefault(table, "–")).append(" |\n");
        }
        return md.toString();
    }

    /** The changeset file that creates each table, in the order of the master changelog. */
    private static Map<String, String> changesets() throws IOException {
        String master = Files.readString(CHANGELOG.resolve("db.changelog-master.xml"));
        Matcher include = Pattern.compile("file=\"(changes/[^\"]+)\"").matcher(master);
        Pattern sql = Pattern.compile("CREATE TABLE\\s+(?:IF NOT EXISTS\\s+)?([a-z_0-9]+)", Pattern.CASE_INSENSITIVE);
        Pattern xml = Pattern.compile("<createTable[^>]*tableName=\"([a-z_0-9]+)\"");
        Map<String, String> created = new LinkedHashMap<>();
        while (include.find()) {
            Path file = CHANGELOG.resolve(include.group(1));
            String content = Files.readString(file);
            String name = file.getFileName().toString().replace(".xml", "");
            for (Pattern p : List.of(sql, xml)) {
                Matcher m = p.matcher(content);
                while (m.find()) {
                    created.putIfAbsent(m.group(1).toLowerCase(Locale.ROOT), "`" + name + "`");
                }
            }
        }
        return created;
    }

    /** A short type name for Mermaid (one word). */
    private static String type(String udt) {
        return switch (udt) {
            case "int8" -> "bigint";
            case "int4" -> "integer";
            case "int2" -> "smallint";
            case "bool" -> "boolean";
            case "timestamptz" -> "timestamptz";
            case "_int8" -> "bigint_array";
            case "_text", "_varchar" -> "text_array";
            default -> udt.replaceAll("[^a-z0-9_]", "");
        };
    }
}
