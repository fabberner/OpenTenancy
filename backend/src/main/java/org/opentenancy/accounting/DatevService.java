package org.opentenancy.accounting;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.opentenancy.accounting.DatevPostings.Account;
import org.opentenancy.accounting.DatevPostings.Creditor;
import org.opentenancy.accounting.DatevPostings.Debtor;
import org.opentenancy.accounting.DatevPostings.EventKind;
import org.opentenancy.accounting.DatevPostings.Mapped;
import org.opentenancy.accounting.DatevPostings.MappingKind;
import org.opentenancy.accounting.DatevPostings.Posting;
import org.opentenancy.accounting.DatevRepository.ClientData;
import org.opentenancy.accounting.DatevRepository.DatevClient;
import org.opentenancy.accounting.DatevRepository.Export;
import org.opentenancy.accounting.DatevWriter.Booking;
import org.opentenancy.accounting.DatevWriter.Contact;
import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.ProblemCodes;
import org.opentenancy.tenancy.RentComponentType;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * DATEV export (requirement 024, decisions 80-83): clients with properties and account mapping, the preview of a
 * period with warnings and the export as ZIP with the posting batch and the debtor/creditor master data.
 */
@Service
@Transactional
class DatevService {

    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MM/yyyy");
    private static final List<String> CHARGE_TYPES = List.of("STATEMENT_BALANCE", "DUNNING_FEE", "OTHER");

    private final DatevRepository datev;
    private final Clock clock;

    DatevService(DatevRepository datev, Clock clock) {
        this.datev = datev;
        this.clock = clock;
    }

    // Clients

    @Transactional(readOnly = true)
    List<DatevClient> clients() {
        return datev.clients();
    }

    DatevClient create(ClientData data, Collection<Long> propertyIds) {
        validate(data);
        long id = datev.insert(data);
        setProperties(id, propertyIds);
        return client(id);
    }

    DatevClient update(long id, int version, ClientData data, Collection<Long> propertyIds) {
        client(id);
        validate(data);
        if (!datev.update(id, version, data)) {
            throw new ConcurrentModificationException();
        }
        setProperties(id, propertyIds);
        return client(id);
    }

    void delete(long id, int version) {
        client(id);
        if (!datev.delete(id, version)) {
            throw new ConcurrentModificationException();
        }
    }

    @Transactional(readOnly = true)
    DatevClient client(long id) {
        return datev.client(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private void validate(ClientData data) {
        if (data.creditorRangeStart() <= data.debtorRangeStart()) {
            throw new FieldValidationException("creditorRangeStart", "AfterDebtorRange");
        }
    }

    private void setProperties(long clientId, Collection<Long> propertyIds) {
        Set<Long> ids = new LinkedHashSet<>(propertyIds);
        if (!datev.propertiesExist(ids)) {
            throw new FieldValidationException("propertyIds", "PropertyExists");
        }
        Set<Long> taken = datev.propertiesOfOtherClients(clientId);
        if (ids.stream().anyMatch(taken::contains)) {
            throw new ConflictException(ProblemCodes.DATEV_PROPERTY_TAKEN,
                    "A property belongs to another DATEV client already.");
        }
        datev.replaceProperties(clientId, ids);
    }

    // Account mapping

    /** A slot of the account mapping; {@code label} names cost types and bank accounts. */
    record Slot(MappingKind kind, String key, String label, Long accountNumber) {
    }

    /** All slots the export can need, with the mapped account numbers. */
    @Transactional(readOnly = true)
    List<Slot> slots(long clientId) {
        client(clientId);
        Map<Mapped, Long> mapping = datev.mappings(clientId);
        List<Slot> slots = new ArrayList<>();
        for (RentComponentType type : RentComponentType.values()) {
            slots.add(slot(mapping, new Mapped(MappingKind.RENT_COMPONENT, type.name()), null));
        }
        CHARGE_TYPES.forEach(type -> slots.add(slot(mapping, new Mapped(MappingKind.CHARGE_TYPE, type), null)));
        slots.add(slot(mapping, Mapped.of(MappingKind.DEPOSIT_LIABILITY), null));
        datev.costTypes().forEach((id, name) -> slots.add(slot(mapping,
                new Mapped(MappingKind.COST_TYPE, id.toString()), name)));
        datev.bankAccounts().forEach((id, name) -> slots.add(slot(mapping,
                new Mapped(MappingKind.BANK_ACCOUNT, id.toString()), name)));
        for (MappingKind kind : List.of(MappingKind.CASH, MappingKind.CLEARING_UNASSIGNED,
                MappingKind.CLEARING_OWNER_PAYOUT, MappingKind.CLEARING_OTHER)) {
            slots.add(slot(mapping, Mapped.of(kind), null));
        }
        return slots;
    }

    private static Slot slot(Map<Mapped, Long> mapping, Mapped key, String label) {
        return new Slot(key.kind(), key.key(), label, mapping.get(key));
    }

    /** Replaces the mapping; slots without account number are removed. */
    List<Slot> saveMappings(long clientId, List<Slot> slots) {
        client(clientId);
        Map<Mapped, Long> mapping = new LinkedHashMap<>();
        for (Slot slot : slots) {
            if (slot.accountNumber() != null) {
                mapping.put(new Mapped(slot.kind(), slot.key() == null ? "" : slot.key()), slot.accountNumber());
            }
        }
        datev.replaceMappings(clientId, mapping);
        return slots(clientId);
    }

    // Preview and export

    record Warning(String code, Map<String, String> params) {
    }

    record Preview(Map<EventKind, Integer> counts, int postingCount, BigDecimal totalAmount, List<Slot> missing,
            List<Warning> warnings, int newDebtors, int newCreditors) {
    }

    record ExportFile(String fileName, byte[] content) {
    }

    @Transactional(readOnly = true)
    Preview preview(long clientId, LocalDate from, LocalDate to) {
        return collect(client(clientId), from, to).preview();
    }

    /** Writes the ZIP; blocked while mappings are missing. Assigns personal accounts and logs the export. */
    ExportFile export(long clientId, LocalDate from, LocalDate to) {
        DatevClient client = client(clientId);
        Collected collected = collect(client, from, to);
        if (!collected.missing.isEmpty()) {
            throw new ConflictException(ProblemCodes.DATEV_MAPPING_MISSING,
                    "Accounts are missing in the mapping; see the preview.");
        }
        collected.newDebtors.forEach((lease, number) -> datev.insertPersonalAccount(clientId, lease, null, number));
        collected.newCreditors.forEach((vendor, number) -> datev.insertPersonalAccount(clientId, null, vendor,
                number));
        DatevWriter.Client header = new DatevWriter.Client(client.consultantNumber(), client.clientNumber(),
                client.chartOfAccounts(), client.accountLength(), fiscalYearStart(client, from));
        LocalDateTime now = LocalDateTime.now(clock);
        List<Booking> bookings = collected.postings.stream().map(collected::booking).toList();
        byte[] postings = DatevWriter.bookings(header, from, to, description(from, to), now, bookings);
        List<Contact> contacts = new ArrayList<>(datev.debtorContacts(collected.usedDebtors()));
        contacts.addAll(datev.creditorContacts(collected.usedCreditors()));
        byte[] masterData = DatevWriter.contacts(header, now, contacts);
        byte[] zip = zip(Map.of("EXTF_Buchungsstapel.csv", postings, "EXTF_Debitoren_Kreditoren.csv", masterData));
        Preview preview = collected.preview();
        datev.insertExport(clientId, from, to, preview.postingCount(), preview.totalAmount(), sha256(zip));
        return new ExportFile("DATEV_" + client.consultantNumber() + "_" + client.clientNumber() + "_" + from + "_"
                + to + ".zip", zip);
    }

    @Transactional(readOnly = true)
    List<Export> exports(long clientId) {
        client(clientId);
        return datev.exports(clientId);
    }

    /** The postings of a period with resolved accounts, the missing mappings and the new personal accounts. */
    private final class Collected {

        private final List<Posting> postings = new ArrayList<>();
        private final Map<Mapped, Long> mapping;
        private final Map<Long, Long> debtors;
        private final Map<Long, Long> creditors;
        private final Map<Long, Long> newDebtors = new LinkedHashMap<>();
        private final Map<Long, Long> newCreditors = new LinkedHashMap<>();
        private final Set<Mapped> missing = new LinkedHashSet<>();
        private final List<Warning> warnings = new ArrayList<>();
        private long nextDebtor;
        private long nextCreditor;

        Collected(DatevClient client, Map<Mapped, Long> mapping, Map<Long, Long> debtors, Map<Long, Long> creditors) {
            this.mapping = mapping;
            this.debtors = debtors;
            this.creditors = creditors;
            this.nextDebtor = next(debtors.values(), client.debtorRangeStart());
            this.nextCreditor = next(creditors.values(), client.creditorRangeStart());
        }

        private static long next(Collection<Long> used, long start) {
            return used.stream().mapToLong(Long::longValue).filter(n -> n >= start).max().orElse(start - 1) + 1;
        }

        void add(Posting posting) {
            postings.add(posting);
            resolve(posting.debit());
            resolve(posting.credit());
        }

        private long resolve(Account account) {
            return switch (account) {
                case Mapped m -> {
                    Long number = mapping.get(m);
                    if (number == null) {
                        missing.add(m);
                        yield 0;
                    }
                    yield number;
                }
                case Debtor d -> debtors.containsKey(d.leaseId()) ? debtors.get(d.leaseId())
                        : newDebtors.computeIfAbsent(d.leaseId(), k -> nextDebtor++);
                case Creditor c -> creditors.containsKey(c.vendorContactId()) ? creditors.get(c.vendorContactId())
                        : newCreditors.computeIfAbsent(c.vendorContactId(), k -> nextCreditor++);
            };
        }

        Booking booking(Posting p) {
            return new Booking(p.amount(), resolve(p.debit()), resolve(p.credit()), p.date(), p.document(),
                    p.text());
        }

        Map<Long, Long> usedDebtors() {
            Map<Long, Long> used = new HashMap<>();
            for (Posting p : postings) {
                for (Account a : List.of(p.debit(), p.credit())) {
                    if (a instanceof Debtor d) {
                        used.put(d.leaseId(), resolve(d));
                    }
                }
            }
            return used;
        }

        Map<Long, Long> usedCreditors() {
            Map<Long, Long> used = new HashMap<>();
            for (Posting p : postings) {
                for (Account a : List.of(p.debit(), p.credit())) {
                    if (a instanceof Creditor c) {
                        used.put(c.vendorContactId(), resolve(c));
                    }
                }
            }
            return used;
        }

        Preview preview() {
            Map<EventKind, Integer> counts = new EnumMap<>(EventKind.class);
            BigDecimal total = BigDecimal.ZERO;
            for (Posting p : postings) {
                counts.merge(p.kind(), 1, Integer::sum);
                total = total.add(p.amount());
            }
            Map<String, String> labels = new HashMap<>();
            datev.costTypes().forEach((id, name) -> labels.put(MappingKind.COST_TYPE + ":" + id, name));
            datev.bankAccounts().forEach((id, name) -> labels.put(MappingKind.BANK_ACCOUNT + ":" + id, name));
            List<Slot> missingSlots = missing.stream().map(m -> new Slot(m.kind(), m.key(),
                    labels.get(m.kind() + ":" + m.key()), null)).toList();
            return new Preview(counts, postings.size(), total, missingSlots, warnings, newDebtors.size(),
                    newCreditors.size());
        }
    }

    private Collected collect(DatevClient client, LocalDate from, LocalDate to) {
        validatePeriod(client, from, to);
        List<Long> scope = datev.scope(client);
        Map<Mapped, Long> mapping = datev.mappings(client.id());
        Collected c = new Collected(client, mapping, datev.debtors(client.id()), datev.creditors(client.id()));
        Set<Long> banks = new LinkedHashSet<>();
        mapping.keySet().stream().filter(m -> m.kind() == MappingKind.BANK_ACCOUNT)
                .forEach(m -> banks.add(Long.valueOf(m.key())));
        boolean cash = mapping.containsKey(Mapped.of(MappingKind.CASH));
        datev.charges(scope, from, to).forEach(f -> c.add(DatevPostings.charge(f)));
        datev.leasePayments(scope, from, to).forEach(f -> c.add(DatevPostings.leasePayment(f)));
        datev.unassignedPayments(banks, cash, from, to).forEach(f -> c.add(DatevPostings.unassignedPayment(f)));
        datev.bills(scope, from, to).forEach(f -> c.add(DatevPostings.bill(f)));
        datev.billPayments(scope, from, to).forEach(f -> c.add(DatevPostings.billPayment(f)));
        datev.ownerPayouts(scope, from, to).forEach(f -> c.add(DatevPostings.ownerPayout(f)));
        datev.otherOutgoingPayments(banks, cash, from, to).forEach(f -> c.add(DatevPostings.otherPayment(f)));

        List<Export> earlier = datev.overlapping(client.id(), from, to);
        if (!earlier.isEmpty()) {
            Export last = earlier.get(0);
            c.warnings.add(new Warning("ALREADY_EXPORTED", Map.of("date", last.exportedAt().toString())));
            int late = datev.createdAfter(scope, from, to, last.exportedAt());
            if (late > 0) {
                c.warnings.add(new Warning("LATE_POSTINGS", Map.of("count", Integer.toString(late))));
            }
        }
        int commercial = datev.commercialLeases(scope, from, to);
        if (commercial > 0) {
            c.warnings.add(new Warning("COMMERCIAL_LEASES", Map.of("count", Integer.toString(commercial))));
        }
        return c;
    }

    /** Whole months within one fiscal year of the client (a DATEV batch belongs to one fiscal year). */
    private static void validatePeriod(DatevClient client, LocalDate from, LocalDate to) {
        if (from.getDayOfMonth() != 1 || !to.equals(YearMonth.from(to).atEndOfMonth()) || from.isAfter(to)) {
            throw new FieldValidationException("to", "WholeMonths");
        }
        if (!fiscalYearStart(client, from).equals(fiscalYearStart(client, to))) {
            throw new FieldValidationException("to", "OneFiscalYear");
        }
    }

    static LocalDate fiscalYearStart(DatevClient client, LocalDate date) {
        LocalDate start = LocalDate.of(date.getYear(), client.fiscalYearStartMonth(), 1);
        return start.isAfter(date) ? start.minusYears(1) : start;
    }

    private static String description(LocalDate from, LocalDate to) {
        String period = YearMonth.from(from).equals(YearMonth.from(to)) ? MONTH.format(from)
                : MONTH.format(from) + "-" + MONTH.format(to);
        return "Hausverwaltung " + period;
    }

    private static byte[] zip(Map<String, byte[]> files) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            for (String name : List.of("EXTF_Buchungsstapel.csv", "EXTF_Debitoren_Kreditoren.csv")) {
                zip.putNextEntry(new ZipEntry(name));
                zip.write(files.get(name));
                zip.closeEntry();
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out.toByteArray();
    }

    private static String sha256(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
