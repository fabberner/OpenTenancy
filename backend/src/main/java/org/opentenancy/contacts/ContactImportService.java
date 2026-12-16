package org.opentenancy.contacts;

import org.opentenancy.shared.importing.ImportTable;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

import org.opentenancy.contacts.ContactApi.ContactRequest;
import org.opentenancy.contacts.ContactRepository.DuplicateKey;
import org.opentenancy.shared.address.Address;
import org.opentenancy.shared.api.FieldValidationException;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Import of contacts from CSV or Excel (requirement 045, decision 134): the columns of the file are mapped to
 * {@link ImportField}s, every row is checked with the rules of the contact form and against duplicates, and the
 * valid rows (plus the duplicates the user chose) are created in one transaction. The file is not stored, and no
 * value of it is logged.
 */
@Service
@Transactional
class ContactImportService {

    /** Excel stores dates as days since 30 December 1899. */
    private static final LocalDate EXCEL_EPOCH = LocalDate.of(1899, 12, 30);
    private static final List<DateTimeFormatter> DATE_FORMATS = List.of(DateTimeFormatter.ISO_LOCAL_DATE,
            DateTimeFormatter.ofPattern("d.M.uuuu"), DateTimeFormatter.ofPattern("d/M/uuuu"));
    private static final Set<String> YES = Set.of("yes", "ja", "x", "1", "true", "wahr", "y", "j");
    private static final Set<String> NO = Set.of("no", "nein", "0", "false", "falsch", "n");

    private final ContactRepository contacts;
    private final ContactAddressRepository addresses;
    private final Validator validator;

    ContactImportService(ContactRepository contacts, ContactAddressRepository addresses, Validator validator) {
        this.contacts = contacts;
        this.addresses = addresses;
        this.validator = validator;
    }

    /** The columns of a file and the proposed mapping by their titles (English or German). */
    @Schema(name = "ContactImportColumns")
    record Columns(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<String> headers, @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Map<ImportField, Integer> proposal,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int rowCount) {
    }

    @Schema(name = "ContactImportRowStatus")
    enum RowStatus {
        VALID,
        INVALID,
        DUPLICATE
    }

    /** A problem of a row: the field (as in the contact form) and the code of the rule. */
    @Schema(name = "ContactImportRowError")
    record RowError(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String field, @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String code) {
    }

    /**
     * The check of one row: its number in the file (the header is row 1), a name for display, the status, the
     * errors, and for duplicates the existing contact or the earlier row of the file. The values are returned only
     * for invalid rows, so that the user can download and correct them.
     */
    @Schema(name = "ContactImportRow")
    record CheckedRow(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) int row, @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name, @Schema(requiredMode = Schema.RequiredMode.REQUIRED) RowStatus status,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<RowError> errors, Long duplicateContactId, String duplicateName, Integer duplicateRow,
            List<String> values) {

        @Override
        public String toString() {
            return "CheckedRow[row=" + row + ", " + status + ", redacted]";
        }
    }

    @Schema(name = "ContactImportCheck")
    record Check(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) int valid, @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int invalid, @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int duplicates,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<CheckedRow> rows) {
    }

    @Schema(name = "ContactImportResult")
    record Result(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) int created, @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int skipped, @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int invalid) {
    }

    @Transactional(readOnly = true)
    Columns columns(byte[] file) {
        ImportTable table = ImportTable.read(file);
        Map<ImportField, Integer> proposal = new EnumMap<>(ImportField.class);
        for (int i = 0; i < table.headers().size(); i++) {
            String header = table.headers().get(i);
            for (ImportField field : ImportField.values()) {
                if (!proposal.containsKey(field) && field.matches(header)) {
                    proposal.put(field, i);
                    break;
                }
            }
        }
        return new Columns(table.headers(), proposal, table.rows().size());
    }

    @Transactional(readOnly = true)
    Check check(byte[] file, Map<ImportField, Integer> mapping) {
        ImportTable table = ImportTable.read(file);
        requireValid(mapping, table);
        List<CheckedRow> rows = analyze(table, mapping).stream().map(Analyzed::checked).toList();
        return new Check(count(rows, RowStatus.VALID), count(rows, RowStatus.INVALID),
                count(rows, RowStatus.DUPLICATE), rows);
    }

    /** Creates the valid rows and the duplicates listed in {@code importDuplicates} (row numbers). */
    Result importContacts(byte[] file, Map<ImportField, Integer> mapping, Collection<Integer> importDuplicates) {
        ImportTable table = ImportTable.read(file);
        requireValid(mapping, table);
        int created = 0;
        int skipped = 0;
        int invalid = 0;
        for (Analyzed row : analyze(table, mapping)) {
            RowStatus status = row.checked().status();
            if (status == RowStatus.INVALID) {
                invalid++;
            } else if (status == RowStatus.DUPLICATE && !importDuplicates.contains(row.checked().row())) {
                skipped++;
            } else {
                long id = contacts.insert(row.request().toData());
                if (row.address() != null) {
                    addresses.insert(id, AddressType.CURRENT, row.address(), null, null);
                }
                created++;
            }
        }
        return new Result(created, skipped, invalid);
    }

    private static int count(List<CheckedRow> rows, RowStatus status) {
        return (int) rows.stream().filter(r -> r.status() == status).count();
    }

    /** A name column is needed; every column number must exist in the file. */
    private static void requireValid(Map<ImportField, Integer> mapping, ImportTable table) {
        if (!mapping.containsKey(ImportField.LAST_NAME) && !mapping.containsKey(ImportField.COMPANY_NAME)) {
            throw new FieldValidationException("mapping", "NameColumnRequired");
        }
        if (mapping.values().stream().anyMatch(i -> i == null || i < 0 || i >= table.headers().size())) {
            throw new FieldValidationException("mapping", "UnknownColumn");
        }
    }

    private record Analyzed(CheckedRow checked, ContactRequest request, Address address) {
    }

    private List<Analyzed> analyze(ImportTable table, Map<ImportField, Integer> mapping) {
        Duplicates duplicates = new Duplicates(contacts.duplicateKeys());
        List<Analyzed> result = new ArrayList<>();
        for (int i = 0; i < table.rows().size(); i++) {
            int rowNumber = i + 2;
            List<String> values = table.rows().get(i);
            Function<ImportField, String> value = field -> Optional.ofNullable(mapping.get(field))
                    .filter(column -> column < values.size()).map(values::get).map(ImportTable::value)
                    .orElse(null);
            List<RowError> errors = new ArrayList<>();
            ContactRequest request = request(value, errors);
            Address address = address(value, errors);
            String name = name(request);
            if (!errors.isEmpty()) {
                result.add(new Analyzed(new CheckedRow(rowNumber, name, RowStatus.INVALID, List.copyOf(errors), null,
                        null, null, values), request, address));
                continue;
            }
            Duplicates.Match match = duplicates.find(request, rowNumber);
            RowStatus status = match == null ? RowStatus.VALID : RowStatus.DUPLICATE;
            result.add(new Analyzed(new CheckedRow(rowNumber, name, status, List.of(),
                    match == null ? null : match.contactId(), match == null ? null : match.name(),
                    match == null ? null : match.row(), null), request, address));
        }
        return result;
    }

    private ContactRequest request(Function<ImportField, String> value, List<RowError> errors) {
        String company = value.apply(ImportField.COMPANY_NAME);
        String lastName = value.apply(ImportField.LAST_NAME);
        ContactKind kind = kind(value.apply(ImportField.KIND), company, lastName, errors);
        Salutation salutation = salutation(value.apply(ImportField.SALUTATION), errors);
        LocalDate dateOfBirth = date(value.apply(ImportField.DATE_OF_BIRTH), errors);
        String nationality = country(value.apply(ImportField.NATIONALITY), "nationality", errors);
        boolean serviceProvider = yesNo(value.apply(ImportField.SERVICE_PROVIDER), errors);
        String tradeText = value.apply(ImportField.TRADE);
        List<String> trades = tradeText == null ? List.of() : Arrays.stream(tradeText.split("[,;]"))
                .map(String::strip).filter(t -> !t.isEmpty()).toList();
        String language = language(value.apply(ImportField.CORRESPONDENCE_LANGUAGE), errors);
        PersonalDetails personal = dateOfBirth == null && nationality == null ? null
                : new PersonalDetails(dateOfBirth, null, nationality, null);
        ContactRequest request = new ContactRequest(kind, salutation, value.apply(ImportField.ACADEMIC_TITLE),
                value.apply(ImportField.FIRST_NAME), lastName, company, value.apply(ImportField.EMAIL),
                value.apply(ImportField.PHONE_LANDLINE), value.apply(ImportField.PHONE_MOBILE), personal,
                value.apply(ImportField.DESCRIPTION), serviceProvider || !trades.isEmpty(), trades, null, language, null,
                null);
        for (ConstraintViolation<ContactRequest> violation : validator.validate(request)) {
            errors.add(error(violation));
        }
        return request;
    }

    private Address address(Function<ImportField, String> value, List<RowError> errors) {
        String street = value.apply(ImportField.STREET);
        String houseNumber = value.apply(ImportField.HOUSE_NUMBER);
        String zipCode = value.apply(ImportField.ZIP_CODE);
        String city = value.apply(ImportField.CITY);
        if (street == null && houseNumber == null && zipCode == null && city == null) {
            return null;
        }
        String country = country(value.apply(ImportField.COUNTRY), "address.countryCode", errors);
        Address address = new Address(street, houseNumber, null, zipCode, city, country);
        for (ConstraintViolation<Address> violation : validator.validate(address)) {
            RowError error = error(violation);
            errors.add(new RowError("address." + (error.field().isEmpty() ? "zipCode" : error.field()),
                    error.code()));
        }
        return address;
    }

    private static RowError error(ConstraintViolation<?> violation) {
        String field = violation.getPropertyPath().toString();
        String code = violation.getConstraintDescriptor().getAnnotation().annotationType().getSimpleName();
        return new RowError(field.isEmpty() ? "name" : field, code);
    }

    private static String name(ContactRequest request) {
        if (request.kind() == ContactKind.COMPANY) {
            return request.companyName();
        }
        String last = request.lastName() == null ? "" : request.lastName();
        return request.firstName() == null ? last : last + ", " + request.firstName();
    }

    private static ContactKind kind(String value, String company, String lastName, List<RowError> errors) {
        if (value == null) {
            return company != null && lastName == null ? ContactKind.COMPANY : ContactKind.PERSON;
        }
        String v = plain(value);
        if (Set.of("person", "privatperson", "natural person").contains(v)) {
            return ContactKind.PERSON;
        }
        if (Set.of("company", "firma", "unternehmen", "organisation", "organization").contains(v)) {
            return ContactKind.COMPANY;
        }
        errors.add(new RowError("kind", "Unknown"));
        return ContactKind.PERSON;
    }

    private static Salutation salutation(String value, List<RowError> errors) {
        if (value == null) {
            return null;
        }
        String v = plain(value).replace(".", "");
        return switch (v) {
            case "mr", "herr", "herrn" -> Salutation.MR;
            case "ms", "mrs", "frau" -> Salutation.MS;
            case "diverse", "divers", "mx" -> Salutation.DIVERSE;
            case "none", "keine", "-" -> Salutation.NONE;
            default -> {
                errors.add(new RowError("salutation", "Unknown"));
                yield null;
            }
        };
    }

    /** ISO dates, German and British day-month-year, or an Excel serial number. */
    static LocalDate date(String value, List<RowError> errors) {
        if (value == null) {
            return null;
        }
        if (value.matches("\\d{4,5}")) {
            return EXCEL_EPOCH.plusDays(Long.parseLong(value));
        }
        for (DateTimeFormatter format : DATE_FORMATS) {
            try {
                return LocalDate.parse(value, format);
            } catch (DateTimeParseException _) {
                // try the next format
            }
        }
        errors.add(new RowError("personalDetails.dateOfBirth", "Date"));
        return null;
    }

    /** ISO code or the name of the country in English or German ("DE", "Deutschland", "Germany"). */
    static String country(String value, String field, List<RowError> errors) {
        if (value == null) {
            return null;
        }
        String upper = value.toUpperCase(Locale.ROOT);
        if (SelectionList.COUNTRY_CODES.contains(upper)) {
            return upper;
        }
        String v = plain(value);
        Optional<String> code = SelectionList.COUNTRY_CODES.stream()
                .filter(c -> Arrays.asList(Locale.ENGLISH, Locale.GERMAN).stream()
                        .anyMatch(language -> plain(Locale.of("", c).getDisplayCountry(language)).equals(v)))
                .findFirst();
        if (code.isEmpty()) {
            errors.add(new RowError(field, "Unknown"));
            return null;
        }
        return code.get();
    }

    /** "de", "en" or the language's name in German or English (requirement 057); empty: the organization's. */
    private static String language(String value, List<RowError> errors) {
        if (value == null) {
            return null;
        }
        String v = plain(value);
        if (List.of("de", "deutsch", "german").contains(v)) {
            return "de";
        }
        if (List.of("en", "englisch", "english").contains(v)) {
            return "en";
        }
        errors.add(new RowError("correspondenceLanguage", "Unknown"));
        return null;
    }

    private static boolean yesNo(String value, List<RowError> errors) {
        if (value == null) {
            return false;
        }
        String v = plain(value);
        if (YES.contains(v)) {
            return true;
        }
        if (!NO.contains(v)) {
            errors.add(new RowError("serviceProvider", "Unknown"));
        }
        return false;
    }

    /** Lower case without accents, for comparisons ("Österreich" = "osterreich"). */
    private static String plain(String value) {
        return Normalizer.normalize(value.strip().toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "");
    }

    /**
     * Duplicate rules (decision 134): same email (case-insensitive); or same first name, last name and date of
     * birth; or same company name – compared with the existing contacts and the earlier rows of the file.
     */
    private static final class Duplicates {

        record Match(Long contactId, String name, Integer row) {
        }

        private final Map<String, Match> byKey = new HashMap<>();

        Duplicates(List<DuplicateKey> existing) {
            for (DuplicateKey key : existing) {
                Match match = new Match(key.id(), key.displayName(), null);
                keys(key.email(), key.firstName(), key.lastName(), key.dateOfBirth(), key.companyName())
                        .forEach(k -> byKey.putIfAbsent(k, match));
            }
        }

        Match find(ContactRequest request, int row) {
            LocalDate dateOfBirth = request.personalDetails() == null ? null
                    : request.personalDetails().dateOfBirth();
            List<String> keys = keys(request.email(), request.firstName(), request.lastName(), dateOfBirth,
                    request.kind() == ContactKind.COMPANY ? request.companyName() : null);
            Match match = keys.stream().map(byKey::get).filter(m -> m != null).findFirst().orElse(null);
            Match own = new Match(null, name(request), row);
            keys.forEach(k -> byKey.putIfAbsent(k, own));
            return match;
        }

        private static List<String> keys(String email, String firstName, String lastName, LocalDate dateOfBirth,
                String companyName) {
            List<String> keys = new ArrayList<>();
            if (email != null) {
                keys.add("email:" + email.toLowerCase(Locale.ROOT));
            }
            if (lastName != null && dateOfBirth != null) {
                keys.add("person:" + plain(firstName == null ? "" : firstName) + "|" + plain(lastName) + "|"
                        + dateOfBirth);
            }
            if (companyName != null) {
                keys.add("company:" + plain(companyName));
            }
            return keys;
        }
    }
}
