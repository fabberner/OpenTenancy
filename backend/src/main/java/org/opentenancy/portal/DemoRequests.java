package org.opentenancy.portal;

import static org.opentenancy.jooq.Tables.APP_USER;
import static org.opentenancy.jooq.Tables.CONTACT;
import static org.opentenancy.jooq.Tables.LEASE;
import static org.opentenancy.jooq.Tables.ORGANIZATION;
import static org.opentenancy.jooq.Tables.PORTAL_ACCOUNT;
import static org.opentenancy.jooq.Tables.PORTAL_REQUEST;
import static org.opentenancy.jooq.Tables.USER_ROLE;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import org.jooq.DSLContext;
import org.jooq.JSONB;
import org.jooq.Record1;
import org.jooq.impl.DSL;
import org.opentenancy.documents.RequestAttachments;
import org.opentenancy.property.TenantMeters;
import org.opentenancy.property.TenantMeters.TenantMeter;
import org.opentenancy.shared.request.Approval;
import org.opentenancy.shared.request.RequestObject;
import org.opentenancy.shared.request.RequestResult;
import org.opentenancy.shared.request.RequestType;
import org.opentenancy.shared.request.RequestTypeHandler;
import org.opentenancy.shared.request.Requester;
import org.opentenancy.shared.tenant.TenantContext;
import org.opentenancy.tickets.RequestTasks;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/**
 * Portal requests of the demo data (requirement 225, gap L84; from the plan of phase 10), only with the demo data of
 * profile "dev": Jonas Schulz (portal login tenant.a) has one open request of every type besides "other" – a new bank
 * account, a co-resident, a sublease, a landlord confirmation and a meter reading with a photo whose consumption is
 * implausibly high – and Lena Neumann has an approved, plausible meter reading with a photo. They are made at start-up
 * instead of by a changeset, because the handlers compute the stored data (plausibility, last reading) and the photos
 * live in the document storage. Each request is added once: a lease with a request of the type is left as it is.
 * All persons are fictitious; nothing personal is logged.
 */
@Component
@Profile("dev")
class DemoRequests {

    private static final Logger LOG = LoggerFactory.getLogger(DemoRequests.class);
    static final String ORGANIZATION_NAME = "Demo Property Management A";
    static final String METER_PHOTO = "demo/pictures/meter.jpg";
    /** Consumption per day compared with the period before: above 2.0 is unusual (ReadingPlausibility). */
    static final BigDecimal IMPLAUSIBLE_FACTOR = new BigDecimal("2.6");
    static final BigDecimal PLAUSIBLE_FACTOR = new BigDecimal("1.1");

    private final DSLContext dsl;
    private final PortalRequestRepository requests;
    private final Map<RequestType, RequestTypeHandler> handlers = new EnumMap<>(RequestType.class);
    private final RequestTasks tasks;
    private final RequestAttachments attachments;
    private final TenantMeters tenantMeters;
    private final TransactionTemplate transaction;
    private final Clock clock;

    DemoRequests(DSLContext dsl, PortalRequestRepository requests, List<RequestTypeHandler> handlers,
            RequestTasks tasks, RequestAttachments attachments, TenantMeters tenantMeters,
            PlatformTransactionManager transactions, Clock clock) {
        this.dsl = dsl;
        this.requests = requests;
        handlers.forEach(h -> this.handlers.put(h.type(), h));
        this.tasks = tasks;
        this.attachments = attachments;
        this.tenantMeters = tenantMeters;
        this.transaction = new TransactionTemplate(transactions);
        this.clock = clock;
    }

    /** The tenant who asks, the lease and its property. */
    private record Asker(long contactId, Long portalAccountId, String displayName, long leaseId, long propertyId,
            LocalDate moveIn) {
    }

    @EventListener(ApplicationReadyEvent.class)
    void addRequests() {
        // Without a tenant the organizations are hidden (row-level security); organization_ids() lists them all.
        List<Long> organizations = dsl.select(DSL.field("organization_ids", Long.class))
                .from(DSL.table("organization_ids()")).fetch(Record1::value1);
        int added = 0;
        for (long organization : organizations) {
            added += TenantContext.callWithTenant(organization, () -> isDemo() ? addToDemo() : 0);
        }
        if (added > 0) {
            LOG.info("Added {} demo portal requests.", added);
        }
    }

    private boolean isDemo() {
        return dsl.fetchExists(ORGANIZATION, ORGANIZATION.NAME.eq(ORGANIZATION_NAME));
    }

    /** Adds the missing demo requests of the current organization; returns how many. */
    int addToDemo() {
        int added = 0;
        Asker jonas = asker("Schulz, Jonas", "M-000001");
        if (jonas != null) {
            LocalDate today = LocalDate.now(clock);
            LocalDate nextMonth = today.withDayOfMonth(1).plusMonths(1);
            added += submit(jonas, RequestType.CONTACT_CHANGE, 5, object(o -> {
                ObjectNode bank = o.putObject("bankAccount");
                bank.put("iban", "DE89370400440532013000");
                bank.put("bic", "COBADEFFXXX");
                bank.put("accountHolder", "Jonas Schulz");
            }));
            added += submit(jonas, RequestType.CO_RESIDENT, 4, object(o -> {
                o.put("event", "MOVE_IN");
                o.put("date", nextMonth.toString());
                o.put("firstName", "Hannah");
                o.put("lastName", "Vogel");
                o.put("relationship", "RELATIVE");
            }));
            added += submit(jonas, RequestType.SUBLEASE, 3, object(o -> {
                o.put("scope", "PART");
                o.put("persons", "Max Beispiel (Student)");
                o.put("from", nextMonth.plusMonths(1).toString());
                o.put("to", nextMonth.plusMonths(7).minusDays(1).toString());
                o.put("reason", "Mia arbeitet ein halbes Jahr in Hamburg; ihr Arbeitszimmer möchten wir in der Zeit "
                        + "möbliert untervermieten.");
                o.put("furnished", true);
                o.put("rent", "350,00 €");
            }));
            added += submit(jonas, RequestType.LANDLORD_CONFIRMATION, 2, object(o -> {
                o.put("event", "MOVE_IN");
                o.put("date", jonas.moveIn().toString());
                ArrayNode persons = o.putArray("persons");
                persons.add("Jonas Schulz");
                persons.add("Mia Schulz");
            }));
            added += meterReading(jonas, IMPLAUSIBLE_FACTOR, null);
        }
        Asker lena = asker("Neumann, Lena", "M-000002");
        Long manager = manager();
        if (lena != null && manager != null) {
            added += meterReading(lena, PLAUSIBLE_FACTOR, manager);
        }
        return added;
    }

    /** Validates the payload with the handler of the type, stores the request with its review task; 1 if added. */
    private int submit(Asker asker, RequestType type, int daysAgo, ObjectNode payload) {
        if (exists(asker, type)) {
            return 0;
        }
        try {
            return transaction.execute(_ -> {
                RequestObject object = new RequestObject(asker.propertyId(), null, asker.leaseId());
                JsonNode stored = handlers.get(type).validate(new Requester(asker.contactId(), true, false), object,
                        payload);
                long id = insert(asker, type, object, stored, daysAgo);
                tasks.open(id, asker.displayName(), asker.propertyId(), asker.leaseId(), asker.contactId());
                return 1;
            });
        } catch (RuntimeException e) {
            // Demo data must never stop the start; the type is named, the data is not.
            LOG.warn("Demo request of type {} not added: {}", type, e.getClass().getSimpleName());
            return 0;
        }
    }

    /**
     * A reading of the cold water meter of the lease yesterday whose consumption per day is {@code factor} times that
     * of the period before, with the demo meter photo; approved by {@code approver} if given, else open for review.
     */
    private int meterReading(Asker asker, BigDecimal factor, Long approver) {
        if (exists(asker, RequestType.METER_READING)) {
            return 0;
        }
        try {
            return transaction.execute(_ -> {
                TenantMeter meter = tenantMeters.ofLeases(List.of(asker.leaseId())).stream()
                        .filter(m -> "COLD_WATER".equals(m.type()) && m.lastReadingValue() != null).findFirst()
                        .orElse(null);
                if (meter == null) {
                    return 0;
                }
                LocalDate date = LocalDate.now(clock).minusDays(1);
                BigDecimal value = valueWithFactor(asker.leaseId(), meter, date, factor);
                ObjectNode payload = object(o -> {
                    ObjectNode reading = o.putArray("readings").addObject();
                    reading.put("meterId", meter.meterId());
                    reading.put("readingDate", date.toString());
                    reading.put("value", value.toPlainString());
                    reading.put("confirmed", true);
                });
                RequestObject object = new RequestObject(asker.propertyId(), null, asker.leaseId());
                ObjectNode stored = (ObjectNode) handlers.get(RequestType.METER_READING)
                        .validate(new Requester(asker.contactId(), true, false), object, payload).deepCopy();
                long id = insert(asker, RequestType.METER_READING, object, stored, 1);
                long photo = attachments.store(id, "zaehlerstand.jpg", meterPhoto()).id();
                ((ObjectNode) stored.get("readings").get(0)).put("photoDocumentId", photo);
                requests.updatePayload(id, stored);
                if (approver == null) {
                    tasks.open(id, asker.displayName(), asker.propertyId(), asker.leaseId(), asker.contactId());
                    return 1;
                }
                RequestResult result = TenantContext.callAsUser(TenantContext.currentTenant().orElseThrow(), approver,
                        () -> handlers.get(RequestType.METER_READING).approve(new Approval(id, asker.contactId(),
                                object, stored, null, approver)));
                int version = requests.find(id).orElseThrow().version();
                requests.decide(id, version, RequestStatus.APPROVED, approver, clock.instant(), null,
                        result == null ? null : result.type(), result == null ? null : result.id());
                return 1;
            });
        } catch (RuntimeException e) {
            LOG.warn("Demo meter reading request not added: {}", e.getClass().getSimpleName());
            return 0;
        }
    }

    /**
     * The value whose consumption per day is {@code factor} times the reference: the factor grows linearly with the
     * consumption, so one check with one more unit gives the consumption needed.
     */
    private BigDecimal valueWithFactor(long leaseId, TenantMeter meter, LocalDate date, BigDecimal factor) {
        BigDecimal last = meter.lastReadingValue();
        BigDecimal perUnit = tenantMeters.check(leaseId, meter.meterId(), date, last.add(BigDecimal.ONE)).factor();
        if (perUnit == null || perUnit.signum() <= 0) {
            // No history to compare with: a plain value above the last one.
            return last.add(factor.multiply(BigDecimal.TEN)).setScale(1, RoundingMode.HALF_UP);
        }
        return last.add(factor.divide(perUnit, 1, RoundingMode.HALF_UP));
    }

    /** Stores the request as submitted {@code daysAgo} days ago, so it does not count for today's portal limit. */
    private long insert(Asker asker, RequestType type, RequestObject object, JsonNode payload, int daysAgo) {
        Instant submitted = clock.instant().minus(Duration.ofDays(daysAgo));
        if (asker.portalAccountId() != null) {
            return requests.insert(type, asker.contactId(), asker.portalAccountId(), object, payload, submitted);
        }
        // A tenant without portal login, e.g. a reading passed on by phone and entered for the tenant.
        return dsl.insertInto(PORTAL_REQUEST)
                .set(PORTAL_REQUEST.TYPE, type.name())
                .set(PORTAL_REQUEST.STATUS, RequestStatus.SUBMITTED.name())
                .set(PORTAL_REQUEST.CONTACT_ID, asker.contactId())
                .set(PORTAL_REQUEST.PROPERTY_ID, object.propertyId())
                .set(PORTAL_REQUEST.LEASE_ID, object.leaseId())
                .set(PORTAL_REQUEST.PAYLOAD, JSONB.valueOf(payload.toString()))
                .set(PORTAL_REQUEST.SUBMITTED_AT, submitted.atOffset(ZoneOffset.UTC))
                .returning(PORTAL_REQUEST.ID).fetchSingle(PORTAL_REQUEST.ID);
    }

    private boolean exists(Asker asker, RequestType type) {
        return dsl.fetchExists(PORTAL_REQUEST, PORTAL_REQUEST.LEASE_ID.eq(asker.leaseId()),
                PORTAL_REQUEST.CONTACT_ID.eq(asker.contactId()), PORTAL_REQUEST.TYPE.eq(type.name()));
    }

    private Asker asker(String displayName, String leaseReference) {
        var contact = dsl.select(CONTACT.ID, PORTAL_ACCOUNT.ID).from(CONTACT)
                .leftJoin(PORTAL_ACCOUNT).on(PORTAL_ACCOUNT.CONTACT_ID.eq(CONTACT.ID))
                .where(CONTACT.DISPLAY_NAME.eq(displayName)).limit(1).fetchOne();
        var lease = dsl.select(LEASE.ID, LEASE.PROPERTY_ID, DSL.coalesce(LEASE.MOVE_IN_DATE, LEASE.START_DATE))
                .from(LEASE).where(LEASE.REFERENCE.eq(leaseReference)).fetchOne();
        if (contact == null || lease == null) {
            return null;
        }
        return new Asker(contact.value1(), contact.value2(), displayName, lease.value1(), lease.value2(),
                lease.value3());
    }

    /** A manager of the organization, who approves the demo reading. */
    private Long manager() {
        return dsl.select(APP_USER.ID).from(APP_USER).join(USER_ROLE).on(USER_ROLE.USER_ID.eq(APP_USER.ID))
                .where(USER_ROLE.ROLE.eq("MANAGER")).orderBy(APP_USER.ID).limit(1).fetchOne(APP_USER.ID);
    }

    private static byte[] meterPhoto() {
        try {
            return new ClassPathResource(METER_PHOTO).getContentAsByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static ObjectNode object(java.util.function.Consumer<ObjectNode> fill) {
        ObjectNode node = JsonNodeFactory.instance.objectNode();
        fill.accept(node);
        return node;
    }
}
