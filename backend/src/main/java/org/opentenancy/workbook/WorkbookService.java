package org.opentenancy.workbook;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

import org.opentenancy.accounting.BankAccountWorkbook;
import org.opentenancy.contacts.ContactWorkbook;
import org.opentenancy.contacts.ContactWorkbook.Found;
import org.opentenancy.contacts.ContactWorkbook.Person;
import org.opentenancy.property.PropertyWorkbook;
import org.opentenancy.property.PropertyWorkbook.Units;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.importing.ImportTable;
import org.opentenancy.shared.text.Decimals;
import org.opentenancy.tenancy.LeaseWorkbook;
import org.opentenancy.tenancy.LeaseWorkbook.LeaseRow;
import org.opentenancy.workbook.WorkbookSheet.Column;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.ErrorResponseException;

/**
 * Imports the property workbook (requirement 156, decision 410): first the units through the property import, then
 * owners, tenants, leases, meters and bank accounts, each row through the service and the validation of its form. The
 * check runs the same import and rolls it back, so it shows exactly what the import will do; the import commits only
 * the rows without problems (each row in a savepoint). Nothing of the file is stored or logged.
 */
@Service
class WorkbookService {

    private static final List<DateTimeFormatter> DATES = List.of(DateTimeFormatter.ISO_LOCAL_DATE,
            DateTimeFormatter.ofPattern("d.M.uuuu"), DateTimeFormatter.ofPattern("d/M/uuuu"));
    private static final LocalDate EXCEL_EPOCH = LocalDate.of(1899, 12, 30);

    /**
     * What the workbook created per sheet, the rows that could not be imported, and the rows that use an existing
     * contact (requirement 222, L50).
     */
    record Outcome(int properties, int buildings, int units, Map<String, Integer> created, List<Problem> problems,
            List<Reuse> reused) {
    }

    /** A row that uses a contact which existed before the workbook: sheet, row as in Excel, contact and its name. */
    record Reuse(String sheet, int row, long contactId, String displayName) {

        @Override
        public String toString() {
            return "Reuse[sheet=" + sheet + ", row=" + row + ", contactId=" + contactId + "]";
        }
    }

    /** A row with a problem: the sheet, the row number as in Excel (header = 1), the column and the code. */
    record Problem(String sheet, int row, String column, String code) {
    }

    private final PropertyWorkbook properties;
    private final ContactWorkbook contacts;
    private final LeaseWorkbook leases;
    private final BankAccountWorkbook accounts;
    private final TransactionTemplate transaction;
    private final TransactionTemplate savepoint;

    WorkbookService(PropertyWorkbook properties, ContactWorkbook contacts, LeaseWorkbook leases,
            BankAccountWorkbook accounts, PlatformTransactionManager transactions) {
        this.properties = properties;
        this.contacts = contacts;
        this.leases = leases;
        this.accounts = accounts;
        this.transaction = new TransactionTemplate(transactions);
        this.savepoint = new TransactionTemplate(transactions);
        this.savepoint.setPropagationBehavior(TransactionDefinition.PROPAGATION_NESTED);
    }

    /** Runs the import and rolls it back: what the import would create and which rows have problems. */
    Outcome check(byte[] file, boolean mayManageAccounts) {
        return transaction.execute(status -> {
            Outcome outcome = run(file, mayManageAccounts);
            status.setRollbackOnly();
            return outcome;
        });
    }

    /** Bank accounts are created and assigned only by users who manage them ({@code mayManageAccounts}). */
    Outcome importWorkbook(byte[] file, boolean mayManageAccounts) {
        return transaction.execute(_ -> run(file, mayManageAccounts));
    }

    private Outcome run(byte[] file, boolean mayManageAccounts) {
        Map<String, ImportTable> sheets = ImportTable.readSheets(file);
        List<Problem> problems = new ArrayList<>();
        Units units = properties.importUnits(file);
        units.problems().forEach(p -> problems.add(new Problem("UNITS", p.row() + 1, p.field(), p.code())));
        Map<String, Integer> created = new LinkedHashMap<>();
        List<Reuse> reused = new ArrayList<>();
        Set<Long> createdContacts = new HashSet<>();
        for (WorkbookSheet sheet : WorkbookSheet.values()) {
            ImportTable table = find(sheets, sheet);
            if (table == null || table.rows().isEmpty()) {
                continue;
            }
            Map<String, Integer> columns = columns(sheet, table);
            for (int i = 0; i < table.rows().size(); i++) {
                Row row = new Row(sheet, i + 2, table.rows().get(i), columns);
                if (row.empty()) {
                    continue;
                }
                if (sheet == WorkbookSheet.ACCOUNTS && !mayManageAccounts) {
                    problems.add(new Problem(sheet.name(), row.number(), null, "Forbidden"));
                    continue;
                }
                List<Found> found = new ArrayList<>();
                try {
                    savepoint.executeWithoutResult(_ -> importRow(row, found));
                    created.merge(sheet.name(), 1, Integer::sum);
                    for (Found contact : found) {
                        if (contact.created()) {
                            createdContacts.add(contact.id());
                        } else if (!createdContacts.contains(contact.id())) {
                            reused.add(new Reuse(sheet.name(), row.number(), contact.id(), contact.displayName()));
                        }
                    }
                } catch (FieldValidationException e) {
                    problems.add(new Problem(sheet.name(), row.number(), row.column(e.field()), e.code()));
                } catch (ErrorResponseException e) {
                    Object code = e.getBody().getProperties() == null ? null
                            : e.getBody().getProperties().get("code");
                    problems.add(new Problem(sheet.name(), row.number(), null,
                            code != null ? code.toString() : String.valueOf(e.getStatusCode().value())));
                }
            }
        }
        return new Outcome(units.properties(), units.buildings(), units.units(), created, problems, reused);
    }

    /** Imports one row; the contacts it found or created are added to {@code found}. */
    private void importRow(Row row, List<Found> found) {
        switch (row.sheet()) {
            case OWNERS -> {
                long property = property(row);
                Long unit = row.blank("UNIT") ? null : unit(row, property, row.text("UNIT"));
                Found ownerContact = contacts.findOrCreate(person(row));
                found.add(ownerContact);
                long owner = ownerContact.id();
                properties.ownership(property, unit, owner, row.text("SHARE"), row.date("FROM"));
            }
            case TENANTS -> found.add(contacts.findOrCreate(person(row)));
            case LEASES -> {
                long property = property(row);
                List<Long> units = new ArrayList<>();
                for (String name : row.text("UNITS").split("[,;]")) {
                    if (!name.isBlank()) {
                        units.add(unit(row, property, name));
                    }
                }
                List<Long> tenants = new ArrayList<>();
                for (String name : row.text("TENANTS").split(";")) {
                    if (!name.isBlank()) {
                        Found tenant = contacts.find(name).orElseThrow(() -> new FieldValidationException(
                                "TENANTS", "ContactExists"));
                        found.add(tenant);
                        tenants.add(tenant.id());
                    }
                }
                leases.create(new LeaseRow(property, units, tenants, row.required("START", () -> row.date("START")),
                        row.date("END"), row.required("BASE_RENT", () -> row.amount("BASE_RENT")),
                        row.amount("UTILITIES"), row.amount("HEATING"), row.amount("DEPOSIT"),
                        row.integer("NOTICE"), row.integer("PERSONS")));
            }
            case METERS -> {
                long property = property(row);
                Long unit = row.blank("UNIT") ? null : unit(row, property, row.text("UNIT"));
                properties.meter(property, unit, row.text("NUMBER"), row.text("TYPE"), row.amount("READING"),
                        row.date("READING_DATE"));
            }
            case ACCOUNTS -> accounts.serve(property(row), row.text("NAME"), row.text("IBAN"), row.text("BIC"));
        }
    }

    private long property(Row row) {
        return properties.propertyId(row.text("PROPERTY"))
                .orElseThrow(() -> new FieldValidationException("PROPERTY", "PropertyExists"));
    }

    private long unit(Row row, long property, String name) {
        return properties.unitId(property, name.strip())
                .orElseThrow(() -> new FieldValidationException(row.sheet() == WorkbookSheet.LEASES ? "UNITS"
                        : "UNIT", "UnitExists"));
    }

    private static Person person(Row row) {
        if (row.blank("LAST_NAME") && row.blank("COMPANY")) {
            throw new FieldValidationException("LAST_NAME", "NotBlank");
        }
        return new Person(row.text("SALUTATION"), row.text("FIRST_NAME"), row.text("LAST_NAME"), row.text("COMPANY"),
                row.text("EMAIL"), row.text("PHONE"), row.text("STREET"), row.text("HOUSE_NUMBER"),
                row.text("ZIP_CODE"), row.text("CITY"));
    }

    private static ImportTable find(Map<String, ImportTable> sheets, WorkbookSheet sheet) {
        return sheets.entrySet().stream().filter(e -> sheet.matches(e.getKey())).map(Map.Entry::getValue)
                .findFirst().orElse(null);
    }

    /** The position of each column of the sheet in the table, by its title. */
    private static Map<String, Integer> columns(WorkbookSheet sheet, ImportTable table) {
        Map<String, Integer> positions = new HashMap<>();
        for (Column column : sheet.columns()) {
            for (int i = 0; i < table.headers().size(); i++) {
                if (column.matches(table.headers().get(i))) {
                    positions.put(column.key(), i);
                    break;
                }
            }
        }
        return positions;
    }

    /** One row of a sheet with typed access to its columns; errors name the column. */
    private record Row(WorkbookSheet sheet, int number, List<String> values, Map<String, Integer> columns) {

        boolean empty() {
            return values.stream().allMatch(String::isBlank);
        }

        String text(String column) {
            Integer index = columns.get(column);
            return index == null || index >= values.size() ? "" : values.get(index).strip();
        }

        boolean blank(String column) {
            return text(column).isEmpty();
        }

        <T> T required(String column, Supplier<T> value) {
            T result = value.get();
            if (result == null) {
                throw new FieldValidationException(column, "NotNull");
            }
            return result;
        }

        LocalDate date(String column) {
            String value = text(column);
            if (value.isEmpty()) {
                return null;
            }
            if (value.matches("\\d{4,5}")) {
                return EXCEL_EPOCH.plusDays(Long.parseLong(value));
            }
            for (DateTimeFormatter format : DATES) {
                try {
                    return LocalDate.parse(value, format);
                } catch (DateTimeParseException _) {
                    // next format
                }
            }
            throw new FieldValidationException(column, "Date");
        }

        BigDecimal amount(String column) {
            String value = text(column).replace("€", "").replace(" ", "");
            if (value.isEmpty()) {
                return null;
            }
            // German "1.234,56" and English "1,234.56" or plain "1234.56".
            String normalized = value.contains(",") && value.lastIndexOf(',') > value.lastIndexOf('.')
                    ? value.replace(".", "").replace(',', '.') : value.replace(",", "");
            try {
                return Decimals.parse(normalized);
            } catch (NumberFormatException _) {
                throw new FieldValidationException(column, "Amount");
            }
        }

        Integer integer(String column) {
            String value = text(column);
            if (value.isEmpty()) {
                return null;
            }
            try {
                return Integer.valueOf(value);
            } catch (NumberFormatException _) {
                throw new FieldValidationException(column, "Number");
            }
        }

        /** The column of a validation error: our key, or the field of the form record mapped to a column. */
        String column(String field) {
            if (field == null) {
                return null;
            }
            if (columns.containsKey(field) || sheet.columns().stream().anyMatch(c -> c.key().equals(field))) {
                return field;
            }
            return FIELDS.getOrDefault(field.replaceAll("\\[\\d+]", "").replaceAll("\\..*", ""), field);
        }
    }

    /** Fields of the form records and the columns they come from. */
    private static final Map<String, String> FIELDS = Map.ofEntries(
            Map.entry("firstName", "FIRST_NAME"), Map.entry("lastName", "LAST_NAME"),
            Map.entry("companyName", "COMPANY"), Map.entry("email", "EMAIL"), Map.entry("phoneMobile", "PHONE"),
            Map.entry("address", "STREET"), Map.entry("shareNumerator", "SHARE"),
            Map.entry("shareDenominator", "SHARE"), Map.entry("share", "SHARE"), Map.entry("validFrom", "FROM"),
            Map.entry("startDate", "START"), Map.entry("endDate", "END"), Map.entry("rentComponents", "BASE_RENT"),
            Map.entry("deposit", "DEPOSIT"), Map.entry("noticePeriodMonths", "NOTICE"),
            Map.entry("numberOfPersons", "PERSONS"), Map.entry("parties", "TENANTS"), Map.entry("unitIds", "UNITS"),
            Map.entry("officialId", "NUMBER"), Map.entry("type", "TYPE"), Map.entry("iban", "IBAN"),
            Map.entry("bic", "BIC"), Map.entry("name", "NAME"));
}
