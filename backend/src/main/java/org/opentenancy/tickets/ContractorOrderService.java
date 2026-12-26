package org.opentenancy.tickets;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

import org.opentenancy.appointments.TicketAppointments;
import org.opentenancy.communication.CorrespondenceLanguages;
import org.opentenancy.communication.EmailDispatch;
import org.opentenancy.communication.EmailSource;
import org.opentenancy.documents.DocumentArchive;
import org.opentenancy.documents.DocumentCategory;
import org.opentenancy.notifications.NotificationKind;
import org.opentenancy.notifications.NotificationService;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.ProblemCodes;
import org.opentenancy.shared.crypto.LinkTokens;
import org.opentenancy.shared.language.DocumentLanguage;
import org.opentenancy.shared.security.Permission;
import org.opentenancy.shared.security.RequestLimiter;
import org.opentenancy.shared.tenant.TenantContext;
import org.opentenancy.tickets.ContractorOrderRepository.Management;
import org.opentenancy.tickets.ContractorOrderRepository.Message;
import org.opentenancy.tickets.ContractorOrderRepository.Order;
import org.opentenancy.tickets.ContractorOrderRepository.Release;
import org.opentenancy.tickets.ContractorOrderRepository.Slot;
import org.opentenancy.tickets.ContractorOrderRepository.Status;
import org.opentenancy.tickets.ContractorOrderRepository.TenantContact;
import org.opentenancy.tickets.TaskRepository.TaskData;
import org.opentenancy.tickets.TicketRepository.TicketView;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.MessageSource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * The contractor link of a ticket order (requirement 184, decisions 527–530, ADR-058): staff send or renew it and
 * confirm a proposed date; the contractor accepts or declines, proposes dates, writes, reports done with photos and
 * uploads the invoice – without account. A link reaches only its order; it stops when the ticket is cancelled and
 * ends 30 days after the ticket is done.
 */
@Service
class ContractorOrderService {

    /** Validity after the ticket is done (decision 527). */
    static final Duration VALID_AFTER_DONE = Duration.ofDays(30);
    static final int MAX_PHOTOS = 10;
    static final long MAX_PHOTO_BYTES = 10L * 1024 * 1024;
    static final long MAX_INVOICE_BYTES = 20L * 1024 * 1024;
    static final int MAX_SLOTS = 3;
    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");

    /** What staff see of the order. */
    record StaffOrder(Order order, String link, List<Slot> slots, List<Message> messages, Release release,
            boolean emailSent) {
    }

    /** What the contractor sees. Tenant contact only with consent or release (decision 529). */
    record PublicOrder(Order order, TicketView ticket, String address, String note, List<Long> photos,
            Management management, TenantContact tenant, List<Slot> slots, List<Message> messages, boolean active,
            boolean actionsAllowed) {
    }

    record PhotoUpload(String fileName, byte[] content) {

        @Override
        public String toString() {
            return "PhotoUpload[" + content.length + " bytes]";
        }
    }

    record SlotProposal(Instant startsAt, Instant endsAt) {
    }

    private final ContractorOrderRepository orders;
    private final TicketRepository tickets;
    private final TaskRepository tasks;
    private final NotificationService notifications;
    private final LinkTokens tokens;
    private final EmailDispatch emails;
    private final CorrespondenceLanguages languages;
    private final MessageSource messages;
    private final DocumentArchive documents;
    private final TicketAppointments appointments;
    private final ApplicationEventPublisher events;
    private final Clock clock;
    private final String publicUrl;
    private final TransactionTemplate transactions;
    private final RequestLimiter reads;
    private final RequestLimiter writes;

    @SuppressWarnings("java:S107") // The order touches ticket, tasks, documents, appointments, emails, notifications.
    ContractorOrderService(ContractorOrderRepository orders, TicketRepository tickets, TaskRepository tasks,
            NotificationService notifications, LinkTokens tokens,
            EmailDispatch emails, CorrespondenceLanguages languages, MessageSource messages, DocumentArchive documents,
            TicketAppointments appointments, ApplicationEventPublisher events, Clock clock,
            @Value("${app.public-url}") String publicUrl, PlatformTransactionManager transactionManager) {
        this.orders = orders;
        this.tickets = tickets;
        this.tasks = tasks;
        this.notifications = notifications;
        this.tokens = tokens;
        this.emails = emails;
        this.languages = languages;
        this.messages = messages;
        this.documents = documents;
        this.appointments = appointments;
        this.events = events;
        this.clock = clock;
        this.publicUrl = publicUrl.endsWith("/") ? publicUrl.substring(0, publicUrl.length() - 1) : publicUrl;
        this.transactions = new TransactionTemplate(transactionManager);
        this.reads = new RequestLimiter(600, Duration.ofMinutes(10), clock);
        this.writes = new RequestLimiter(60, Duration.ofHours(1), clock);
    }

    // Staff

    /** Sends the link of the order to the contractor of the ticket; a second call renews it (decision 527). */
    StaffOrder sendLink(long ticketId) {
        return transactions.execute(status -> {
            TicketView ticket = openTicket(ticketId);
            if (ticket.vendorContactId() == null) {
                throw new ConflictException(ProblemCodes.CONTRACTOR_MISSING, "Order a contractor first.");
            }
            LinkTokens.Token token = tokens.create();
            orders.save(ticketId, ticket.vendorContactId(), token.hash(), token.encrypted(), clock.instant());
            tickets.addEvent(ticketId, TicketEventType.CONTRACTOR_LINK, null, null, ticket.vendorName(), null);
            boolean sent = emails.reachable(ticket.vendorContactId(), true);
            if (sent) {
                email(ticket, ticket.vendorContactId(), "order", link(token.value()));
            }
            Order order = orders.ofTicket(ticketId).orElseThrow();
            return new StaffOrder(order, link(token.value()), orders.slots(order.id()),
                    orders.messages(ticketId), orders.release(ticketId), sent);
        });
    }

    Optional<StaffOrder> ofTicket(long ticketId) {
        return transactions.execute(status -> {
            tickets.find(ticketId).orElseThrow(ContractorOrderService::notFound);
            return orders.ofTicket(ticketId).map(order -> new StaffOrder(order,
                    tokens.decrypt(order.tokenSecret()).map(this::link).orElse(null), orders.slots(order.id()),
                    orders.messages(ticketId), orders.release(ticketId), false));
        });
    }

    /** Confirms a proposed date: it becomes an appointment of the ticket; contractor and reporter are invited. */
    StaffOrder confirm(long orderId, long slotId) {
        long ticketId = transactions.execute(status -> {
            Order order = orders.find(orderId).orElseThrow(ContractorOrderService::notFound);
            TicketView ticket = openTicket(order.ticketId());
            Slot slot = orders.slots(orderId).stream().filter(s -> s.id() == slotId).findFirst()
                    .orElseThrow(ContractorOrderService::notFound);
            if (slot.confirmed()) {
                return ticket.id();
            }
            List<Long> contacts = new ArrayList<>(List.of(order.contactId()));
            if (ticket.reportedByContactId() != null) {
                contacts.add(ticket.reportedByContactId());
            }
            String place = orders.address(ticket.propertyId()) + (ticket.unitName() == null ? ""
                    : " – " + ticket.unitName());
            long appointment = appointments.create(ticket.reference() + " " + ticket.title(), slot.startsAt(),
                    slot.endsAt(), place, ticket.propertyId(), ticket.unitId(), ticket.id(), contacts);
            orders.confirm(slotId, appointment);
            tickets.addEvent(ticket.id(), TicketEventType.CONTRACTOR_DATE, null, null,
                    when(slot.startsAt(), slot.endsAt()), null, true, null);
            return ticket.id();
        });
        return ofTicket(ticketId).orElseThrow();
    }

    /** A message of the management to the contractor, sent by email with the link. */
    StaffOrder message(long ticketId, String text) {
        transactions.executeWithoutResult(status -> {
            TicketView ticket = openTicket(ticketId);
            Order order = orders.ofTicket(ticketId).orElseThrow(() -> new ConflictException(
                    ProblemCodes.CONTRACTOR_MISSING, "Send the contractor link first."));
            tickets.addEvent(ticketId, TicketEventType.MESSAGE_TO_CONTRACTOR, text, null, null, null);
            if (emails.reachable(order.contactId(), true)) {
                tokens.decrypt(order.tokenSecret()).ifPresent(value ->
                        email(ticket, order.contactId(), "message", link(value)));
            }
        });
        return ofTicket(ticketId).orElseThrow();
    }

    /** Staff release (or withdraw) the reporter's name and phone for the contractor (decision 529). */
    void release(long ticketId, boolean release) {
        transactions.executeWithoutResult(status -> {
            tickets.find(ticketId).orElseThrow(ContractorOrderService::notFound);
            orders.setRelease(ticketId, release);
        });
    }

    // Contractor

    /** The order of a link; empty when the link is unknown or expired. */
    Optional<PublicOrder> view(String token, String address) {
        return inOrder(token, address, false, this::publicOrder);
    }

    void accept(String token, String address) {
        act(token, address, (order, ticket) -> {
            if (order.status() == Status.SENT) {
                orders.setStatus(order.id(), Status.ACCEPTED, null);
                tickets.addEvent(ticket.id(), TicketEventType.CONTRACTOR_ACCEPTED, null, null, null, null);
                notifyStaff(ticket);
            }
        });
    }

    void decline(String token, String reason, String address) {
        String text = required(reason, "reason", 1000);
        act(token, address, (order, ticket) -> {
            orders.setStatus(order.id(), Status.DECLINED, text);
            tickets.addEvent(ticket.id(), TicketEventType.CONTRACTOR_DECLINED, text, null, null, null);
            orders.removeVendor(ticket.id());
            tickets.addEvent(ticket.id(), TicketEventType.VENDOR, null, ticket.vendorName(), null, null);
            notifyStaff(ticket);
        });
    }

    void propose(String token, List<SlotProposal> slots, String address) {
        Instant now = clock.instant();
        if (slots == null || slots.isEmpty() || slots.size() > MAX_SLOTS) {
            throw new FieldValidationException("slots", "Size");
        }
        for (SlotProposal slot : slots) {
            if (slot.startsAt() == null || slot.endsAt() == null || !slot.endsAt().isAfter(slot.startsAt())
                    || slot.startsAt().isBefore(now) || Duration.between(slot.startsAt(), slot.endsAt())
                            .compareTo(Duration.ofHours(12)) > 0) {
                throw new FieldValidationException("slots", "ValidPeriod");
            }
        }
        act(token, address, (order, ticket) -> {
            orders.removeOpenSlots(order.id());
            slots.forEach(s -> orders.addSlot(order.id(), s.startsAt(), s.endsAt()));
            if (order.status() == Status.SENT) {
                orders.setStatus(order.id(), Status.ACCEPTED, null);
            }
            tickets.addEvent(ticket.id(), TicketEventType.CONTRACTOR_SLOTS, String.join("; ",
                    slots.stream().map(s -> when(s.startsAt(), s.endsAt())).toList()), null, null, null);
            notifyStaff(ticket);
        });
    }

    void write(String token, String text, String address) {
        String message = required(text, "text", 2000);
        act(token, address, (order, ticket) -> {
            tickets.addEvent(ticket.id(), TicketEventType.CONTRACTOR_MESSAGE, message, null, null, null);
            notifyStaff(ticket);
        });
    }

    /** Done with note and photos: the ticket waits for staff to close it, the reporter is told (decision 530). */
    void done(String token, String note, List<PhotoUpload> photos, String address) {
        String text = note == null || note.isBlank() ? null : required(note, "note", 2000);
        if (photos.size() > MAX_PHOTOS) {
            throw new FieldValidationException("photos", "Size");
        }
        for (PhotoUpload photo : photos) {
            if (photo.content().length == 0 || photo.content().length > MAX_PHOTO_BYTES) {
                throw new FieldValidationException("photos", "FileSize");
            }
        }
        act(token, address, (order, ticket) -> {
            for (PhotoUpload photo : photos) {
                documents.storeForTicket(ticket.id(), photo.fileName(), photo.content(), DocumentCategory.PICTURE,
                        null);
            }
            orders.setStatus(order.id(), Status.DONE, null);
            tickets.addEvent(ticket.id(), TicketEventType.CONTRACTOR_DONE, text, null, null, null, true, null);
            if (ticket.status() != TicketStatus.WAITING) {
                tickets.setStatus(ticket.id(), ticket.version(), TicketStatus.WAITING, null);
                tickets.addEvent(ticket.id(), TicketEventType.STATUS, null, ticket.status().name(),
                        TicketStatus.WAITING.name(), null);
                events.publishEvent(new TicketStatusChanged(ticket.id(), ticket.reportedByContactId(),
                        TicketStatus.WAITING));
            }
            notifyStaff(ticket);
        });
    }

    /** The invoice as document of the ticket and a task to record it; an e-invoice is read when recorded. */
    void invoice(String token, String fileName, byte[] content, String address) {
        if (content.length == 0 || content.length > MAX_INVOICE_BYTES) {
            throw new FieldValidationException("file", "FileSize");
        }
        act(token, address, (order, ticket) -> {
            long document = documents.storeForTicket(ticket.id(), fileName, content, DocumentCategory.BILL, null);
            tickets.addEvent(ticket.id(), TicketEventType.CONTRACTOR_INVOICE, null, null, fileName, document);
            String title = DocumentLanguage.call(languages.organization(), () ->
                    text(DocumentLanguage.locale(), "contractor.task.bill", ticket.reference()));
            tasks.insert(new TaskData(TaskType.REMINDER, title, null, LocalDate.now(clock), ticket.assigneeId(),
                    ticket.propertyId(), ticket.unitId(), null, null, ticket.id()));
            notifyStaff(ticket);
        });
    }

    // Internals

    private PublicOrder publicOrder(Order order) {
        TicketView ticket = tickets.find(order.ticketId()).orElseThrow();
        boolean active = ticket.status() != TicketStatus.CANCELLED;
        if (!active) {
            return new PublicOrder(order, ticket, null, null, List.of(), orders.management(), null, List.of(),
                    List.of(), false, false);
        }
        boolean actions = !ticket.status().isClosed() && order.status() != Status.DECLINED
                && !ticket.propertyArchived();
        return new PublicOrder(order, ticket, orders.address(ticket.propertyId()),
                orders.orderNote(ticket.id()).orElse(null), orders.photos(ticket.id()), orders.management(),
                orders.tenantContact(ticket.id()).orElse(null), orders.slots(order.id()),
                orders.messages(ticket.id()), true, actions);
    }

    /** A photo of the ticket for the public page. */
    Optional<DocumentArchive.Attachment> photo(String token, long documentId, String address) {
        return inOrder(token, address, false, order -> orders.photos(order.ticketId()).contains(documentId)
                ? Optional.of(documents.attachment(documentId)) : Optional.<DocumentArchive.Attachment>empty())
                .flatMap(Function.identity());
    }

    private interface Action {
        void run(Order order, TicketView ticket);
    }

    private void act(String token, String address, Action action) {
        Optional<Boolean> done = inOrder(token, address, true, order -> {
            TicketView ticket = tickets.find(order.ticketId()).orElseThrow();
            if (ticket.status().isClosed() || ticket.propertyArchived() || order.status() == Status.DECLINED) {
                throw new ConflictException(ProblemCodes.CONTRACTOR_ORDER_CLOSED, "The order is no longer active.");
            }
            action.run(order, ticket);
            return true;
        });
        if (done.isEmpty()) {
            throw notFound();
        }
    }

    /** Resolves the link and runs the work inside its organization; empty for unknown or expired links. */
    private <T> Optional<T> inOrder(String token, String address, boolean write, Function<Order, T> work) {
        if (!(write ? writes : reads).allow((write ? "order-write:" : "order:") + RequestLimiter.network(address))) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS);
        }
        if (!LinkTokens.wellFormed(token)) {
            return Optional.empty();
        }
        return orders.byToken(LinkTokens.hash(token)).flatMap(owner ->
                TenantContext.callWithTenant(owner.tenantId(), () -> transactions.execute(status -> {
                    Order order = orders.find(owner.orderId()).orElse(null);
                    if (order == null) {
                        return Optional.<T>empty();
                    }
                    TicketView ticket = tickets.find(order.ticketId()).orElseThrow();
                    if (ticket.status() == TicketStatus.DONE && ticket.doneAt() != null
                            && ticket.doneAt().plus(VALID_AFTER_DONE).isBefore(clock.instant())) {
                        return Optional.<T>empty();
                    }
                    if (ticket.vendorContactId() != null && !ticket.vendorContactId().equals(order.contactId())) {
                        // Another contractor has the ticket now.
                        return Optional.<T>empty();
                    }
                    return Optional.ofNullable(work.apply(order));
                })));
    }

    private TicketView openTicket(long ticketId) {
        TicketView ticket = tickets.find(ticketId).orElseThrow(ContractorOrderService::notFound);
        if (ticket.status().isClosed() || ticket.propertyArchived()) {
            throw new ConflictException(ProblemCodes.TICKET_CLOSED, "The ticket is closed.");
        }
        return ticket;
    }

    private void notifyStaff(TicketView ticket) {
        List<Long> recipients = ticket.assigneeId() != null ? List.of(ticket.assigneeId())
                : notifications.responsibleOr(ticket.propertyId(), Permission.TASK_WRITE);
        notifications.notify(NotificationKind.CONTRACTOR_UPDATE, ticket.id(),
                Map.of("number", ticket.reference()), recipients);
    }

    private void email(TicketView ticket, long contactId, String kind, String link) {
        DocumentLanguage.run(languages.forContact(contactId), () -> {
            Locale locale = DocumentLanguage.locale();
            emails.toContact(EmailSource.CONTRACTOR, ticket.id(), contactId,
                    text(locale, "contractor.email." + kind + ".subject", ticket.reference(), ticket.title()),
                    text(locale, "contractor.email." + kind + ".message", ticket.reference(), ticket.title(), link),
                    List.of());
        });
    }

    private String link(String token) {
        return publicUrl + "/order/" + token;
    }

    private static String when(Instant start, Instant end) {
        DateTimeFormatter day = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm");
        DateTimeFormatter time = DateTimeFormatter.ofPattern("HH:mm");
        return start.atZone(BERLIN).format(day) + "–" + end.atZone(BERLIN).format(time);
    }

    private static String required(String value, String field, int max) {
        if (value == null || value.isBlank()) {
            throw new FieldValidationException(field, "NotBlank");
        }
        String text = value.strip();
        if (text.length() > max) {
            throw new FieldValidationException(field, "Size");
        }
        return text;
    }

    private String text(Locale locale, String key, Object... args) {
        return messages.getMessage(key, args, locale);
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
