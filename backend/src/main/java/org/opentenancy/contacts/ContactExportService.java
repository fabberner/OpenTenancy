package org.opentenancy.contacts;

import org.opentenancy.shared.importing.ImportTable;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import org.opentenancy.contacts.ContactRepository.ExportRow;
import org.opentenancy.shared.address.Address;
import org.opentenancy.shared.api.PageQuery;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Export of the filtered contact list as CSV or Excel (requirement 045, decision 135). The columns are those of the
 * import, so that an export can be imported elsewhere; sensitive fields only on request; no bank accounts. Every
 * export is recorded for the audit log.
 */
@Service
@Transactional
class ContactExportService {

    /** At most this many contacts per export. */
    static final int MAX_CONTACTS = 10_000;

    enum Format {
        CSV("text/csv", "csv"),
        XLSX("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "xlsx");

        final String mediaType;
        final String extension;

        Format(String mediaType, String extension) {
            this.mediaType = mediaType;
            this.extension = extension;
        }
    }

    /** The file of an export. */
    record ExportFile(String fileName, String mediaType, byte[] content) {
    }

    private final ContactRepository contacts;
    private final Clock clock;

    ContactExportService(ContactRepository contacts, Clock clock) {
        this.contacts = contacts;
        this.clock = clock;
    }

    ExportFile export(ContactKind kind, List<ContactType> types, String trade, PageQuery query, Format format,
            boolean sensitive, Locale language) {
        LocalDate today = LocalDate.now(clock);
        List<ExportRow> rows = contacts.export(new ContactRepository.Filter(kind, types, trade, today), query,
                MAX_CONTACTS);
        List<ImportField> fields = Arrays.stream(ImportField.values())
                .filter(field -> sensitive || !ImportField.SENSITIVE.contains(field)).toList();
        List<String> headers = fields.stream().map(field -> field.header(language)).toList();
        List<List<String>> values = rows.stream().map(row -> fields.stream().map(field -> value(row, field, language))
                .toList()).toList();
        ImportTable table = new ImportTable(headers, values);
        byte[] content = format == Format.CSV ? table.toCsv()
                : table.toExcel(Locale.GERMAN.equals(language) ? "Kontakte" : "Contacts");
        contacts.recordExport(format.name(), rows.size(), sensitive);
        return new ExportFile("contacts-" + today + "." + format.extension, format.mediaType, content);
    }

    private static String value(ExportRow row, ImportField field, Locale language) {
        ContactData d = row.contact().data();
        Address a = row.currentAddress();
        boolean german = Locale.GERMAN.equals(language);
        String result = switch (field) {
            case KIND -> d.kind() == ContactKind.COMPANY ? (german ? "Firma" : "Company") : "Person";
            case SALUTATION -> salutation(d.salutation(), german);
            case ACADEMIC_TITLE -> d.academicTitle();
            case FIRST_NAME -> d.firstName();
            case LAST_NAME -> d.lastName();
            case COMPANY_NAME -> d.companyName();
            case EMAIL -> d.email();
            case PHONE_LANDLINE -> d.phoneLandline();
            case PHONE_MOBILE -> d.phoneMobile();
            case STREET -> a == null ? null : a.street();
            case HOUSE_NUMBER -> a == null ? null : a.houseNumber();
            case ZIP_CODE -> a == null ? null : a.zipCode();
            case CITY -> a == null ? null : a.city();
            case COUNTRY -> a == null ? null : a.countryCode();
            case DATE_OF_BIRTH -> d.personalDetails().dateOfBirth() == null ? null
                    : d.personalDetails().dateOfBirth().toString();
            case NATIONALITY -> d.personalDetails().nationality();
            case DESCRIPTION -> d.description();
            case SERVICE_PROVIDER -> d.serviceProvider() ? (german ? "ja" : "yes") : (german ? "nein" : "no");
            case TRADE -> String.join(", ", d.trades());
            case CORRESPONDENCE_LANGUAGE -> d.correspondenceLanguage();
        };
        return result == null ? "" : result;
    }

    private static String salutation(Salutation salutation, boolean german) {
        if (salutation == null || salutation == Salutation.NONE) {
            return null;
        }
        List<String> names = new ArrayList<>(german ? List.of("Herr", "Frau", "Divers") : List.of("Mr", "Ms", "Mx"));
        return switch (salutation) {
            case MR -> names.get(0);
            case MS -> names.get(1);
            case DIVERSE -> names.get(2);
            case NONE -> null;
        };
    }
}
