package org.opentenancy.appointments;

import static org.opentenancy.jooq.Tables.APPOINTMENT_OFFER;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import org.opentenancy.appointments.AppointmentRepository.Appointment;
import org.opentenancy.appointments.AppointmentRepository.AppointmentData;
import org.opentenancy.appointments.AppointmentRepository.DayEntry;
import org.opentenancy.appointments.AppointmentRepository.FeedOwner;
import org.opentenancy.appointments.AppointmentRepository.Links;
import org.opentenancy.appointments.AppointmentRepository.MeetingEntry;
import org.opentenancy.appointments.AppointmentRepository.OfferStatus;
import org.opentenancy.appointments.AppointmentRepository.Participant;
import org.opentenancy.appointments.AppointmentRepository.Status;
import org.opentenancy.appointments.IcsWriter.Event;
import org.opentenancy.appointments.IcsWriter.Method;
import org.opentenancy.communication.CorrespondenceLanguages;
import org.opentenancy.communication.EmailDispatch;
import org.opentenancy.communication.EmailSource;
import org.opentenancy.notifications.NotificationKind;
import org.opentenancy.notifications.NotificationService;
import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.ProblemCodes;
import org.opentenancy.shared.appointment.ObjectDeleting;
import org.opentenancy.shared.language.DocumentLanguage;
import org.opentenancy.shared.tenant.TenantContext;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.MessageSource;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/** Appointments with invitations, the calendar and the personal feed (requirement 177, decisions 482–487). */
@Service
@Transactional
class AppointmentService {

    /** The feed covers three months back and twelve ahead (requirement 177). */
    static final int FEED_MONTHS_BACK = 3;
    static final int FEED_MONTHS_AHEAD = 12;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final AppointmentRepository appointments;
    private final NotificationService notifications;
    private final EmailDispatch emails;
    private final CorrespondenceLanguages languages;
    private final MessageSource messages;
    private final Clock clock;
    private final String publicUrl;
    private final TransactionTemplate transactions;

    @SuppressWarnings("java:S107") // Appointments notify staff, email contacts and write calendar files.
    AppointmentService(AppointmentRepository appointments, NotificationService notifications, EmailDispatch emails,
            CorrespondenceLanguages languages, MessageSource messages, Clock clock,
            @Value("${app.public-url}") String publicUrl, PlatformTransactionManager transactionManager) {
        this.transactions = new TransactionTemplate(transactionManager);
        this.appointments = appointments;
        this.notifications = notifications;
        this.emails = emails;
        this.languages = languages;
        this.messages = messages;
        this.clock = clock;
        this.publicUrl = publicUrl.endsWith("/") ? publicUrl.substring(0, publicUrl.length() - 1) : publicUrl;
    }

    @Transactional(readOnly = true)
    List<Appointment> between(Instant from, Instant to, Long userId, Long propertyId) {
        return appointments.between(from, to, userId, propertyId);
    }

    /** The planned appointments of an object from now on, named before the object is deleted (requirement 216). */
    @Transactional(readOnly = true)
    List<Appointment> upcoming(Links links) {
        return appointments.upcoming(links, clock.instant());
    }

    @Transactional(readOnly = true)
    Appointment get(long id) {
        return appointments.find(id).orElseThrow(AppointmentService::notFound);
    }

    /** Who takes part and whether contacts are invited by email (decision 483). */
    record Participants(List<Long> userIds, List<Long> contactIds, boolean invite) {
    }

    /** What was sent: contacts without email are named so the user can call them. */
    record Saved(Appointment appointment, List<String> notInvited) {
    }

    Saved create(AppointmentData data, Participants participants) {
        AppointmentData valid = validated(data);
        validate(participants);
        long id = appointments.insert(valid);
        appointments.replaceParticipants(id, participants.userIds(), participants.contactIds());
        Appointment appointment = get(id);
        notifyStaff(appointment, participants.userIds());
        List<String> notInvited = participants.invite() ? invite(appointment, false) : List.of();
        return new Saved(get(id), notInvited);
    }

    Saved update(long id, int version, AppointmentData data, Participants participants) {
        Appointment before = get(id);
        if (before.status() == Status.CANCELLED) {
            throw new ConflictException(ProblemCodes.APPOINTMENT_CANCELLED, "The appointment is cancelled.");
        }
        AppointmentData valid = validated(data);
        validate(participants);
        if (!appointments.update(id, version, valid)) {
            throw new ConcurrentModificationException();
        }
        appointments.replaceParticipants(id, participants.userIds(), participants.contactIds());
        Appointment after = get(id);
        Set<Long> newUsers = new LinkedHashSet<>(participants.userIds());
        before.participants().forEach(p -> newUsers.remove(p.userId()));
        notifyStaff(after, new ArrayList<>(newUsers));
        // Decision 483: a changed time or place sends an update to everyone invited.
        boolean changed = !before.data().startsAt().equals(valid.startsAt())
                || !before.data().endsAt().equals(valid.endsAt())
                || !Objects.equals(before.data().place(), valid.place());
        List<String> notInvited = participants.invite() || changed ? invite(after, !participants.invite())
                : List.of();
        return new Saved(get(id), notInvited);
    }

    Appointment cancel(long id, int version) {
        Appointment before = get(id);
        if (!appointments.cancel(id, version)) {
            throw new ConcurrentModificationException();
        }
        Appointment cancelled = get(id);
        if (before.status() == Status.PLANNED) {
            invite(cancelled, true);
        }
        return cancelled;
    }

    /**
     * An object is about to be deleted (requirement 216, decision 614): its upcoming planned appointments are cancelled
     * as by {@link #cancel}, the invited contacts get the cancellation and the staff taking part a notification; open
     * offers of a handover protocol are withdrawn. Past appointments stay (their link is emptied by the database).
     */
    @EventListener
    void onObjectDeleting(ObjectDeleting event) {
        Links links = links(event);
        for (Appointment appointment : appointments.upcoming(links, clock.instant())) {
            if (!appointments.cancel(appointment.id(), appointment.version())) {
                throw new ConcurrentModificationException();
            }
            Appointment cancelled = get(appointment.id());
            invite(cancelled, true);
            notifyStaff(cancelled, cancelled.participants().stream().map(Participant::userId)
                    .filter(Objects::nonNull).toList());
        }
        if (links.handoverProtocolId() != null) {
            appointments.offers(APPOINTMENT_OFFER.HANDOVER_PROTOCOL_ID.eq(links.handoverProtocolId())
                            .and(APPOINTMENT_OFFER.STATUS.eq(OfferStatus.OPEN.name())))
                    .forEach(o -> appointments.setOfferStatus(o.id(), OfferStatus.WITHDRAWN));
        }
    }

    private static Links links(ObjectDeleting event) {
        long id = event.objectId();
        return switch (event.objectType()) {
            case ObjectDeleting.PROPERTY -> new Links(id, null, null, null, null, null, null);
            case ObjectDeleting.UNIT -> new Links(null, id, null, null, null, null, null);
            case ObjectDeleting.LEASE -> new Links(null, null, id, null, null, null, null);
            case ObjectDeleting.INSPECTION -> new Links(null, null, null, null, id, null, null);
            case ObjectDeleting.HANDOVER_PROTOCOL -> new Links(null, null, null, null, null, id, null);
            default -> throw new IllegalArgumentException("Unknown object type " + event.objectType());
        };
    }

    private void notifyStaff(Appointment appointment, List<Long> userIds) {
        if (!userIds.isEmpty()) {
            notifications.notify(NotificationKind.APPOINTMENT, appointment.id(),
                    Map.of("title", appointment.data().title()), userIds);
        }
    }

    /**
     * Emails the contacts with an .ics (decision 483); {@code onlyInvited} sends only to those invited before (an
     * update or cancellation). Returns the names of contacts without email address.
     */
    private List<String> invite(Appointment appointment, boolean onlyInvited) {
        List<String> notInvited = new ArrayList<>();
        Instant now = clock.instant();
        for (Participant p : appointment.participants()) {
            if (p.contactId() == null || onlyInvited && p.invitedAt() == null) {
                continue;
            }
            if (p.email() == null || p.email().isBlank()) {
                notInvited.add(p.name());
                continue;
            }
            Locale locale = DocumentLanguage.call(languages.forContact(p.contactId()), DocumentLanguage::locale);
            String ics = IcsWriter.write(Method.PUBLISH, null, List.of(event(appointment, null)), now);
            String kind = appointment.status() == Status.CANCELLED ? "cancelled"
                    : p.invitedAt() == null ? "invitation" : "update";
            String subject = text(locale, "appointments.email." + kind + ".subject", appointment.data().title());
            String message = text(locale, "appointments.email." + kind + ".message", appointment.data().title(),
                    when(appointment.data(), locale), appointment.data().place() == null ? "–"
                            : appointment.data().place());
            DocumentLanguage.run(languages.forContact(p.contactId()), () -> emails.toContactWithCalendar(
                    EmailSource.APPOINTMENT, appointment.id(), p.contactId(), subject, message, ics));
            appointments.markInvited(appointment.id(), p.contactId(), now);
        }
        return notInvited;
    }

    /** "Monday, 15 July 2026, 10:00 – 11:00" in the language of the recipient. */
    static String when(AppointmentData data, Locale locale) {
        ZonedDateTime start = data.startsAt().atZone(IcsWriter.BERLIN);
        ZonedDateTime end = data.endsAt().atZone(IcsWriter.BERLIN);
        boolean german = Locale.GERMAN.getLanguage().equals(locale.getLanguage());
        DateTimeFormatter day = DateTimeFormatter.ofPattern(german ? "EEEE, d. MMMM yyyy" : "EEEE, d MMMM yyyy",
                locale);
        if (data.allDay()) {
            return start.format(day);
        }
        DateTimeFormatter time = DateTimeFormatter.ofPattern("HH:mm", locale);
        return start.format(day) + ", " + start.format(time) + " – " + end.format(time);
    }

    private Event event(Appointment a, String url) {
        AppointmentData d = a.data();
        Event event = d.allDay()
                ? new Event(a.uid().toString(), a.sequence(), null, null, d.startsAt().atZone(IcsWriter.BERLIN)
                        .toLocalDate(), d.endsAt().atZone(IcsWriter.BERLIN).toLocalDate().plusDays(1), d.title(),
                        d.place(), null, url, false, null, null, List.of())
                : Event.timed(a.uid().toString(), a.sequence(), d.startsAt(), d.endsAt(), d.title(), d.place(), null,
                        url);
        return a.status() == Status.CANCELLED ? event.withOrganizer(null, null, List.of(), true) : event;
    }

    /** An entry of the calendar page besides appointments: a task or an inspection on its day. */
    record DayItem(String kind, LocalDate day, String subject, String propertyName, String key) {
    }

    /** My open tasks and the inspections due in the range (all, or of a property), for the calendar page. */
    @Transactional(readOnly = true)
    List<DayItem> dayItems(long userId, LocalDate from, LocalDate to, Long propertyId) {
        List<DayItem> items = new ArrayList<>();
        appointments.tasks(userId, from, to).forEach(t -> items.add(new DayItem("TASK", t.day(), t.subject(),
                t.propertyName(), t.key())));
        appointments.inspections(null, propertyId, from, to).forEach(i -> items.add(new DayItem("INSPECTION",
                i.day(), i.subject(), i.propertyName(), i.key())));
        return items;
    }

    // Calendar feed (decisions 484, 485; ADR-052)

    /** Creates or renews the feed of the user; returns the address with the token (shown once). */
    String renewFeed(long userId) {
        byte[] token = new byte[32];
        RANDOM.nextBytes(token);
        String value = Base64.getUrlEncoder().withoutPadding().encodeToString(token);
        appointments.saveFeed(userId, hash(value));
        return publicUrl + "/api/v1/calendar/feed/" + value + ".ics";
    }

    void deleteFeed(long userId) {
        appointments.deleteFeed(userId);
    }

    @Transactional(readOnly = true)
    Optional<Instant> feedCreated(long userId) {
        return appointments.feedCreated(userId);
    }

    static boolean isFeedToken(String token) {
        return token != null && token.matches("[A-Za-z0-9_-]{20,100}");
    }

    /**
     * The feed of a token (without login): the user's appointments, due tasks, the owners' meetings and the inspections
     * the user is responsible for; empty when the token is unknown or the user inactive.
     */
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    Optional<String> feed(String token) {
        if (!isFeedToken(token)) {
            return Optional.empty();
        }
        Optional<FeedOwner> owner = appointments.feedOwner(hash(token));
        if (owner.isEmpty()) {
            return Optional.empty();
        }
        long userId = owner.get().userId();
        // The tenant binds with the transaction, so the feed is read in a new one inside the tenant (ADR-052).
        return TenantContext.callAsUser(owner.get().tenantId(), userId, () -> transactions.execute(status -> {
            if (!appointments.userActive(userId)) {
                return Optional.<String>empty();
            }
            appointments.feedUsed(userId, clock.instant());
            return Optional.of(feedOf(userId));
        }));
    }

    private String feedOf(long userId) {
        Instant now = clock.instant();
        LocalDate today = now.atZone(IcsWriter.BERLIN).toLocalDate();
        LocalDate from = today.minusMonths(FEED_MONTHS_BACK);
        LocalDate to = today.plusMonths(FEED_MONTHS_AHEAD);
        Instant fromInstant = from.atStartOfDay(IcsWriter.BERLIN).toInstant();
        Instant toInstant = to.plusDays(1).atStartOfDay(IcsWriter.BERLIN).toInstant();
        Locale locale = DocumentLanguage.call(languages.organization(), DocumentLanguage::locale);
        List<Event> events = new ArrayList<>();
        for (Appointment a : appointments.between(fromInstant, toInstant, userId, null)) {
            events.add(event(a, publicUrl + "/calendar"));
        }
        for (DayEntry task : appointments.tasks(userId, from, to)) {
            events.add(Event.allDay(task.key() + "@opentenancy", task.day(), label(locale, "task", task),
                    null, publicUrl + "/tasks"));
        }
        for (DayEntry inspection : appointments.inspections(userId, null, from, to)) {
            events.add(Event.allDay(inspection.key() + "@opentenancy", inspection.day(),
                    label(locale, "inspection", inspection), null, publicUrl + "/inspections"));
        }
        for (MeetingEntry m : appointments.meetings(fromInstant, toInstant)) {
            Event meeting = Event.timed("meeting-" + m.id() + "@opentenancy", 0, m.startsAt(),
                    m.startsAt().plusSeconds(2 * 3600), text(locale, "appointments.feed.meeting", m.propertyName()),
                    m.place(), null, publicUrl + "/properties");
            events.add(m.cancelled() ? meeting.withOrganizer(null, null, List.of(), true) : meeting);
        }
        return IcsWriter.write(Method.NONE, "OpenTenancy – " + appointments.organizationName(), events, now);
    }

    /** "Task: Send utility statements (Lindenhof)": the occasion and the property, never names of people. */
    private String label(Locale locale, String kind, DayEntry entry) {
        String subject = entry.subject() == null ? "" : entry.subject();
        String property = entry.propertyName() == null ? "" : " (" + entry.propertyName() + ")";
        return text(locale, "appointments.feed." + kind, subject + property);
    }

    static String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    // Helpers

    private AppointmentData validated(AppointmentData d) {
        if (d.endsAt().isBefore(d.startsAt())) {
            throw new FieldValidationException("endsAt", "NotBeforeStart");
        }
        Links links = d.links();
        if (links.propertyId() == null && links.leaseId() != null) {
            Long property = appointments.propertyOfLease(links.leaseId()).orElse(null);
            links = new Links(property, links.unitId(), links.leaseId(), links.ticketId(), links.inspectionId(),
                    links.handoverProtocolId(), links.portalRequestId());
        }
        return new AppointmentData(d.title(), d.startsAt(), d.endsAt(), d.allDay(), d.place(), d.note(), links);
    }

    private void validate(Participants participants) {
        for (Long userId : participants.userIds()) {
            if (!appointments.userExists(userId)) {
                throw new FieldValidationException("userIds", "UserExists");
            }
        }
        for (Long contactId : participants.contactIds()) {
            if (!appointments.contactExists(contactId)) {
                throw new FieldValidationException("contactIds", "ContactExists");
            }
        }
    }

    private String text(Locale locale, String key, Object... args) {
        return messages.getMessage(key, args, locale);
    }

    static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
