package org.opentenancy.metering;

import java.math.BigDecimal;
import java.net.URI;
import java.net.URISyntaxException;
import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import org.opentenancy.metering.BvedClient.Access;
import org.opentenancy.metering.BvedClient.BillingUnit;
import org.opentenancy.metering.BvedClient.Period;
import org.opentenancy.metering.BvedClient.PeriodData;
import org.opentenancy.metering.MeteringRepository.BillingUnitRow;
import org.opentenancy.metering.MeteringRepository.ConsumptionValue;
import org.opentenancy.metering.MeteringRepository.FileProfile;
import org.opentenancy.metering.MeteringRepository.ResidentialUnitRow;
import org.opentenancy.metering.MeteringRepository.ServiceData;
import org.opentenancy.metering.MeteringRepository.ServiceRow;
import org.opentenancy.notifications.NotificationKind;
import org.opentenancy.notifications.NotificationService;
import org.opentenancy.organization.StaffDirectory;
import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.ProblemCodes;
import org.opentenancy.shared.crypto.SecretBox;
import org.opentenancy.shared.crypto.SecretUnreadableException;
import org.opentenancy.shared.importing.ImportTable;
import org.opentenancy.shared.security.OutboundAddresses;
import org.opentenancy.shared.security.Permission;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * Accesses to metering companies (requirement 183, decisions 522–523): maintained by administrators, secrets
 * encrypted; billing units and the consumption are fetched from the bved web service or imported from files and
 * mapped to properties and units. Network calls run outside of database transactions.
 */
@Service
class MeteringAccessService {

    private static final Logger LOG = LoggerFactory.getLogger(MeteringAccessService.class);
    /** Months fetched back from today: the previous year's month must be there for the comparison. */
    static final int MONTHS_BACK = 25;
    /** Failures in a row after which the administrators are notified. */
    static final int FAILURES_BEFORE_NOTICE = 3;
    /** Problems besides those of the web service: the stored password (requirement 211) and errors of our own. */
    private static final String SECRET_UNREADABLE = "SECRET_UNREADABLE";
    private static final String UNEXPECTED = "UNEXPECTED";

    /** The result of a fetch or import. */
    record Result(int billingUnits, int residentialUnits, int values, int unmapped,
            List<ConsumptionFile.Problem> problems) {
    }

    /** What "Test connection" found. */
    record TestResult(int billingUnits) {
    }

    /** The first rows of a file, to name the columns. */
    record Preview(List<String> headers, List<List<String>> rows, FileProfile profile) {
    }

    private final MeteringRepository repository;
    private final BvedClient client;
    private final SecretBox secrets;
    private final TransactionTemplate transactions;
    private final NotificationService notifications;
    private final StaffDirectory staff;
    private final Clock clock;
    private final boolean allowHttp;
    private final OutboundAddresses outbound;

    MeteringAccessService(MeteringRepository repository, BvedClient client, SecretBox secrets,
            TransactionTemplate transactions, NotificationService notifications, StaffDirectory staff, Clock clock,
            @Value("${app.metering.allow-http:false}") boolean allowHttp, OutboundAddresses outbound) {
        this.repository = repository;
        this.client = client;
        this.secrets = secrets;
        this.transactions = transactions;
        this.notifications = notifications;
        this.staff = staff;
        this.clock = clock;
        this.allowHttp = allowHttp;
        this.outbound = outbound;
    }

    List<ServiceRow> list() {
        return read(repository::services);
    }

    ServiceRow get(long id) {
        return read(() -> repository.service(id)).orElseThrow(MeteringAccessService::notFound);
    }

    /** Creates an access; a web service needs its secret (password or client secret). */
    ServiceRow create(ServiceData data, String secret) {
        ServiceData checked = check(data, null);
        String stored = checked.authType() == AuthType.FILE ? null : encrypt(required(secret));
        long id = write(() -> repository.insertService(checked, stored));
        return get(id);
    }

    /**
     * Changes an access; an empty secret keeps the stored one, but only while the addresses it is sent to stay the
     * same: a changed web service or token address needs the secret again, so a stored secret never goes to a server
     * it was not entered for (as for mailboxes, finding 5.4 of the open-source audit).
     */
    ServiceRow update(long id, int version, ServiceData data, String secret) {
        ServiceRow existing = get(id);
        ServiceData checked = check(data, id);
        String stored = null;
        if (checked.authType() != AuthType.FILE) {
            if (secret != null && !secret.isBlank()) {
                stored = encrypt(secret.strip());
            } else if (existing.secret() == null || addressesChanged(existing, checked)) {
                throw new FieldValidationException("secret", "NotBlank");
            }
        }
        String newSecret = stored;
        if (!write(() -> repository.updateService(id, version, checked, newSecret))) {
            throw new ConcurrentModificationException();
        }
        client.forget(id);
        return get(id);
    }

    private static boolean addressesChanged(ServiceRow existing, ServiceData changed) {
        return existing.authType() != changed.authType() || !Objects.equals(existing.baseUrl(), changed.baseUrl())
                || !Objects.equals(existing.tokenUrl(), changed.tokenUrl());
    }

    void delete(long id, int version) {
        get(id);
        if (!write(() -> repository.deleteService(id, version))) {
            throw new ConcurrentModificationException();
        }
        client.forget(id);
    }

    /** Signs in and counts the billing units ({@code GET /eedbillingunits/count}). */
    TestResult test(long id) {
        Access access = access(get(id));
        return new TestResult(call(() -> client.count(access)));
    }

    /** Billing units with their residential units. */
    List<BillingUnitRow> billingUnits(long id) {
        get(id);
        return read(() -> repository.billingUnits(id));
    }

    List<ResidentialUnitRow> residentialUnits(List<Long> billingUnitIds) {
        return billingUnitIds.isEmpty() ? List.of() : read(() -> repository.residentialUnits(billingUnitIds));
    }

    /** Assigns a billing unit to a property (or removes it) and proposes the units of its residential units. */
    BillingUnitRow mapBillingUnit(long id, int version, Long propertyId) {
        BillingUnitRow unit = read(() -> repository.billingUnit(id)).orElseThrow(MeteringAccessService::notFound);
        if (propertyId != null && !read(() -> repository.propertyExists(propertyId))) {
            throw new FieldValidationException("propertyId", "PropertyExists");
        }
        write(() -> {
            if (!repository.mapBillingUnit(id, version, propertyId)) {
                throw new ConcurrentModificationException();
            }
            return repository.proposeUnits(unit.serviceId());
        });
        return read(() -> repository.billingUnit(id)).orElseThrow();
    }

    /** Assigns a residential unit to a unit of the billing unit's property (or removes it). */
    ResidentialUnitRow mapResidentialUnit(long id, int version, Long unitId) {
        ResidentialUnitRow residential = read(() -> repository.residentialUnit(id))
                .orElseThrow(MeteringAccessService::notFound);
        BillingUnitRow billing = read(() -> repository.billingUnit(residential.billingUnitId())).orElseThrow();
        if (unitId != null) {
            if (billing.propertyId() == null) {
                throw new ConflictException(ProblemCodes.METERING_NOT_MAPPED,
                        "The billing unit is not assigned to a property.");
            }
            if (!read(() -> repository.unitOfProperty(unitId, billing.propertyId()))) {
                throw new FieldValidationException("unitId", "UnitOfProperty");
            }
        }
        if (!write(() -> repository.mapResidentialUnit(id, version, unitId))) {
            throw new ConcurrentModificationException();
        }
        return read(() -> repository.residentialUnit(id)).orElseThrow();
    }

    /**
     * Fetches billing units and the consumption of new or updated periods from the web service (decision 522);
     * a failure is counted, the third in a row notifies the administrators.
     */
    Result fetch(long id) {
        ServiceRow service = get(id);
        if (service.authType() == AuthType.FILE) {
            throw new ConflictException(ProblemCodes.METERING_FILE_ONLY, "The access has no web service.");
        }
        try {
            Result result = fetch(service);
            write(() -> {
                repository.fetched(id, clock.instant());
                return null;
            });
            return result;
        } catch (MeteringProblem e) {
            failed(service, e.kind().name());
            throw problem(e);
        } catch (SecretUnreadableException e) {
            failed(service, SECRET_UNREADABLE);
            throw e;
        } catch (RuntimeException e) {
            LOG.error("Consumption fetch failed for metering service {}", id, e);
            failed(service, UNEXPECTED);
            throw e;
        }
    }

    private void failed(ServiceRow service, String problem) {
        int failures = write(() -> repository.failed(service.id(), problem));
        if (failures == FAILURES_BEFORE_NOTICE) {
            write(() -> notifications.notify(NotificationKind.METERING_FAILED, service.id(),
                    Map.of("number", service.name()), staff.activeWith(Permission.ORGANIZATION_ADMIN)));
        }
    }

    /** The nightly fetch of all accesses with a web service of the bound organization; returns the values stored. */
    int fetchAll() {
        int values = 0;
        for (ServiceRow service : read(repository::webServices)) {
            try {
                values += fetch(service.id()).values();
            } catch (RuntimeException _) {
                // Counted in fetch(); only the ID is logged.
                LOG.warn("Consumption fetch failed for metering service {}", service.id());
            }
        }
        return values;
    }

    private Result fetch(ServiceRow service) {
        Access access = access(service);
        YearMonth oldest = YearMonth.now(clock).minusMonths(MONTHS_BACK);
        int residential = 0;
        int values = 0;
        List<BillingUnit> units = client.billingUnits(access);
        for (BillingUnit unit : units) {
            long billingUnitId = write(() -> repository.upsertBillingUnit(service.id(), unit.mscNumber(),
                    unit.pmNumber(), unit.consumptionData(), unit.serviceStart(), unit.lastPeriod(),
                    unit.remarkCodes()));
            if (!unit.consumptionData()) {
                continue;
            }
            Map<String, Instant> stored = read(() -> repository.periodUpdates(billingUnitId));
            for (Period period : client.periods(access, unit.mscNumber())) {
                Instant known = stored.get(period.period().toString());
                if (period.period().isBefore(oldest) || (known != null && !period.update().isAfter(known))) {
                    continue;
                }
                PeriodData data = client.period(access, unit.mscNumber(), period.period());
                if (data == null) {
                    continue;
                }
                int[] counts = write(() -> store(billingUnitId, data));
                residential += counts[0];
                values += counts[1];
                write(() -> {
                    repository.periodUpdated(billingUnitId, period.period(), period.update());
                    return null;
                });
            }
        }
        int unmapped = write(() -> {
            repository.proposeProperties(service.id());
            repository.proposeUnits(service.id());
            return repository.service(service.id()).map(ServiceRow::unmapped).orElse(0);
        });
        return new Result(units.size(), residential, values, unmapped, List.of());
    }

    /** Stores one period of a billing unit; returns residential units and values. */
    private int[] store(long billingUnitId, PeriodData data) {
        int values = 0;
        for (BvedClient.ResidentialUnit unit : data.residentialUnits()) {
            List<String> codes = new ArrayList<>();
            unit.consumptions().forEach(c -> c.remarkCodes().stream().filter(code -> !codes.contains(code))
                    .forEach(codes::add));
            long residentialId = repository.upsertResidentialUnit(billingUnitId, unit.mscNumber(), unit.pmNumber(),
                    codes);
            for (BvedClient.Value value : unit.consumptions()) {
                BigDecimal benchmark = unit.benchmarks().stream()
                        .filter(b -> b.service() == value.service() && b.unitOfMeasure() == value.unitOfMeasure())
                        .map(BvedClient.Benchmark::amount).findFirst().orElse(null);
                repository.storeConsumption(residentialId, data.period(), new ConsumptionValue(value.service(),
                        value.unitOfMeasure(), value.amount(), value.converted(), value.estimated(), value.errors(),
                        value.remarkCodes(), benchmark), "API");
                values++;
            }
        }
        return new int[] {data.residentialUnits().size(), values};
    }

    /** The first rows of a file and the saved profile of the access. */
    Preview preview(long id, byte[] content) {
        ServiceRow service = get(id);
        ImportTable table = table(content);
        return new Preview(table.headers(), table.rows().stream().limit(5).toList(), service.fileProfile());
    }

    /** Imports a consumption file with the column profile, which is saved for the next file (decision 522). */
    Result importFile(long id, byte[] content, FileProfile profile) {
        get(id);
        ImportTable table = table(content);
        ConsumptionFile.Parsed parsed;
        try {
            parsed = ConsumptionFile.parse(table, profile);
        } catch (IllegalArgumentException _) {
            throw new FieldValidationException("profile", "Column");
        }
        return write(() -> {
            repository.saveProfile(id, profile);
            Map<String, Long> billingUnits = new HashMap<>();
            Map<String, Long> residentialUnits = new LinkedHashMap<>();
            for (ConsumptionFile.Row row : parsed.rows()) {
                long billingId = billingUnits.computeIfAbsent(row.billingUnit(), msc -> repository.upsertBillingUnit(
                        id, msc, null, true, null, null, List.of()));
                long residentialId = residentialUnits.computeIfAbsent(billingId + "/" + row.residentialUnit(),
                        _ -> repository.upsertResidentialUnit(billingId, row.residentialUnit(), null, List.of()));
                repository.storeConsumption(residentialId, row.period(), new ConsumptionValue(row.service(),
                        row.unitOfMeasure(), row.amount(), false, false, false, List.of(), row.benchmark()), "FILE");
            }
            repository.proposeProperties(id);
            repository.proposeUnits(id);
            int unmapped = repository.service(id).map(ServiceRow::unmapped).orElse(0);
            return new Result(billingUnits.size(), residentialUnits.size(), parsed.rows().size(), unmapped,
                    parsed.problems());
        });
    }

    private static ImportTable table(byte[] content) {
        try {
            return ImportTable.read(content);
        } catch (RuntimeException _) {
            throw new FieldValidationException("file", "FileType");
        }
    }

    private Access access(ServiceRow service) {
        if (service.authType() == AuthType.FILE) {
            throw new ConflictException(ProblemCodes.METERING_FILE_ONLY, "The access has no web service.");
        }
        return new Access(service.id(), service.baseUrl(), service.authType(), service.username(),
                service.secret() == null ? null : secrets.decrypt(service.secret()), service.tokenUrl(),
                service.clientId());
    }

    private ServiceData check(ServiceData data, Long id) {
        String name = data.name() == null ? "" : data.name().strip();
        if (name.isEmpty()) {
            throw new FieldValidationException("name", "NotBlank");
        }
        if (read(() -> repository.nameTaken(name, id))) {
            throw new FieldValidationException("name", "Unique");
        }
        if (data.authType() == AuthType.FILE) {
            return new ServiceData(name, null, AuthType.FILE, null, null, null);
        }
        String baseUrl = url(data.baseUrl(), "baseUrl");
        if (data.authType() == AuthType.BASIC) {
            return new ServiceData(name, baseUrl, AuthType.BASIC, requiredField(data.username(), "username"), null,
                    null);
        }
        return new ServiceData(name, baseUrl, AuthType.OAUTH2, null, url(data.tokenUrl(), "tokenUrl"),
                requiredField(data.clientId(), "clientId"));
    }

    /** An absolute HTTPS address without query, fragment and user (HTTP only where the installation allows it). */
    private String url(String value, String field) {
        String url = value == null ? "" : value.strip();
        while (url.endsWith("/")) {
            url = url.substring(0, url.length() - 1);
        }
        try {
            URI uri = new URI(url);
            String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
            boolean secure = scheme.equals("https") || (allowHttp && scheme.equals("http"));
            if (!secure || uri.getHost() == null || uri.getQuery() != null || uri.getFragment() != null
                    || uri.getUserInfo() != null) {
                throw new FieldValidationException(field, "Url");
            }
            // Requirement 188 (decision 548): not into the installation's own network.
            outbound.requireAllowed(uri.getHost());
        } catch (URISyntaxException _) {
            throw new FieldValidationException(field, "Url");
        }
        return url;
    }

    private static String requiredField(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new FieldValidationException(field, "NotBlank");
        }
        return value.strip();
    }

    private static String required(String secret) {
        return requiredField(secret, "secret");
    }

    private String encrypt(String secret) {
        if (!secrets.available()) {
            throw new ConflictException(ProblemCodes.METERING_NO_SECRET_KEY,
                    "The installation has no secret key for passwords.");
        }
        return secrets.encrypt(secret);
    }

    private <T> T call(java.util.function.Supplier<T> work) {
        try {
            return work.get();
        } catch (MeteringProblem e) {
            throw problem(e);
        }
    }

    private static ConflictException problem(MeteringProblem e) {
        return e.kind() == MeteringProblem.Kind.UNAUTHORIZED || e.kind() == MeteringProblem.Kind.FORBIDDEN
                ? new ConflictException(ProblemCodes.METERING_AUTHENTICATION,
                        "The metering company refused the credentials.")
                : new ConflictException(ProblemCodes.METERING_CONNECTION,
                        "The metering company could not be reached: " + e.kind());
    }

    private <T> T read(java.util.function.Supplier<T> work) {
        return transactions.execute(_ -> work.get());
    }

    private <T> T write(java.util.function.Supplier<T> work) {
        return transactions.execute(_ -> work.get());
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
