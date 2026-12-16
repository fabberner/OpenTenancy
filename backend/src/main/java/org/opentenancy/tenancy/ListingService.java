package org.opentenancy.tenancy;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import org.opentenancy.appointments.ViewingAppointments;
import org.opentenancy.communication.CorrespondenceLanguages;
import org.opentenancy.communication.EmailDispatch;
import org.opentenancy.communication.EmailSource;
import org.opentenancy.contacts.ApplicantContacts;
import org.opentenancy.documents.DocumentArchive;
import org.opentenancy.documents.DocumentCategory;
import org.opentenancy.documents.DocumentFiles;
import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.api.ProblemCodes;
import org.opentenancy.shared.language.DocumentLanguage;
import org.opentenancy.shared.language.LetterFormat;
import org.opentenancy.shared.pdf.Thumbnails;
import org.opentenancy.templates.DocumentTemplates;
import org.opentenancy.templates.DocumentType;
import org.opentenancy.templates.EmailTemplates;
import org.opentenancy.templates.EmailTemplates.ApplicantEmail;
import org.opentenancy.templates.LetterFrames;
import org.opentenancy.tenancy.LeaseApi.DepositRequest;
import org.opentenancy.tenancy.LeaseApi.LeaseCreateRequest;
import org.opentenancy.tenancy.LeaseApi.PartyRequest;
import org.opentenancy.tenancy.LeaseApi.RentComponentRequest;
import org.opentenancy.tenancy.ListingRepository.Applicant;
import org.opentenancy.tenancy.ListingRepository.ApplicantDocument;
import org.opentenancy.tenancy.ListingRepository.ApplicantStatus;
import org.opentenancy.tenancy.ListingRepository.Energy;
import org.opentenancy.tenancy.ListingRepository.Enquiry;
import org.opentenancy.tenancy.ListingRepository.Filter;
import org.opentenancy.tenancy.ListingRepository.Listing;
import org.opentenancy.tenancy.ListingRepository.ListingData;
import org.opentenancy.tenancy.ListingRepository.Occupancy;
import org.opentenancy.tenancy.ListingRepository.Status;
import org.opentenancy.tenancy.ListingRepository.UnitFacts;
import org.opentenancy.tenancy.ListingRepository.Viewing;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.MessageSource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Re-letting for staff (requirement 180, decisions 500–506): listings with exposé, ad text and public page, viewing
 * slots, applicants in stages, the selection as draft lease and the rejections.
 */
@Service
@Transactional
class ListingService {

    static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");
    /** Applicant data is deleted this long after the letting or withdrawal (decision 505). */
    static final int RETENTION_MONTHS = 6;
    /** An applicant who withdraws is deleted after this many days (requirement 180). */
    static final int WITHDRAWN_DAYS = 30;
    private static final int PICTURE_WIDTH = 800;
    private static final int AD_TEXT_LIMIT = 4000;

    private final ListingRepository listings;
    private final ListingTokens tokens;
    private final LeaseService leases;
    private final ApplicantContacts contacts;
    private final ViewingAppointments viewings;
    private final DocumentArchive archive;
    private final DocumentFiles files;
    private final DocumentTemplates templates;
    private final LetterFrames frames;
    private final EmailTemplates emailTemplates;
    private final EmailDispatch emails;
    private final CorrespondenceLanguages languages;
    private final MessageSource messages;
    private final Clock clock;
    private final String publicUrl;

    @SuppressWarnings("java:S107") // Re-letting touches leases, contacts, calendar, documents and emails.
    ListingService(ListingRepository listings, ListingTokens tokens, LeaseService leases, ApplicantContacts contacts,
            ViewingAppointments viewings, DocumentArchive archive, DocumentFiles files, DocumentTemplates templates,
            LetterFrames frames, EmailTemplates emailTemplates, EmailDispatch emails,
            CorrespondenceLanguages languages, MessageSource messages, Clock clock,
            @Value("${app.public-url}") String publicUrl) {
        this.listings = listings;
        this.tokens = tokens;
        this.leases = leases;
        this.contacts = contacts;
        this.viewings = viewings;
        this.archive = archive;
        this.files = files;
        this.templates = templates;
        this.frames = frames;
        this.emailTemplates = emailTemplates;
        this.emails = emails;
        this.languages = languages;
        this.messages = messages;
        this.clock = clock;
        this.publicUrl = publicUrl.endsWith("/") ? publicUrl.substring(0, publicUrl.length() - 1) : publicUrl;
    }

    LocalDate today() {
        return LocalDate.now(clock.withZone(BERLIN));
    }

    ListingTokens tokens() {
        return tokens;
    }

    org.opentenancy.shared.language.Language organizationLanguage() {
        return languages.organization();
    }

    // Listings

    /**
     * The proposal for a new listing (decision 500): available the day after the lease end, amounts of the last
     * lease, the energy details of the newest listing in the building. A unit with a lease without end is refused.
     */
    @Transactional(readOnly = true)
    ListingData defaults(long unitId) {
        UnitFacts unit = requireAvailable(unitId);
        LocalDate availableFrom = availableFrom(unitId);
        BigDecimal baseRent = BigDecimal.ZERO;
        BigDecimal utility = null;
        BigDecimal heating = null;
        BigDecimal deposit = null;
        Optional<Long> last = listings.lastLease(unitId);
        if (last.isPresent()) {
            LeaseDetails lease = leases.get(last.get());
            List<RentComponent> components = lease.rentTerms().isEmpty() ? List.of()
                    : lease.rentTerms().getLast().components();
            baseRent = sum(components, RentComponentType.BASE_RENT);
            utility = nullIfZero(sum(components, RentComponentType.UTILITY_PREPAYMENT));
            heating = nullIfZero(sum(components, RentComponentType.HEATING_PREPAYMENT));
            deposit = lease.deposit() == null ? null : lease.deposit().deposit().amount();
        }
        String title = unit.rooms() == null ? unit.unitName()
                : unit.unitName() + " – " + unit.rooms().stripTrailingZeros().toPlainString();
        return new ListingData(title, availableFrom, baseRent, utility, heating, deposit, null, List.of(), List.of(),
                null, listings.lastEnergy(unitId).orElse(Energy.NONE));
    }

    @Transactional(readOnly = true)
    Listing get(long id) {
        return listings.find(id).orElseThrow(ListingService::notFound);
    }

    @Transactional(readOnly = true)
    PageResponse<Listing> list(Filter filter, PageQuery query) {
        return listings.list(filter, query);
    }

    long create(long unitId, ListingData data) {
        UnitFacts unit = requireAvailable(unitId);
        return listings.insert(unitId, valid(unit, data));
    }

    void update(long id, int version, ListingData data) {
        Listing listing = requireOpen(id);
        if (!listings.update(id, version, valid(listing.unit(), data))) {
            throw new ConcurrentModificationException();
        }
    }

    /** "Publish online" (decision 501): a new secret link; the listing page shows the listing without login. */
    String publish(long id) {
        requireOpen(id);
        ListingTokens.Token token = tokens.create();
        listings.setToken(id, token.hash(), token.encrypted());
        listings.setStatus(id, Status.PUBLISHED);
        return listingLink(token.value());
    }

    /** "Stop": the link answers "This flat is no longer available". */
    void stop(long id) {
        requireOpen(id);
        listings.setToken(id, null, null);
        listings.setStatus(id, Status.DRAFT);
    }

    /** The link of a published listing, if the installation can still decrypt it. */
    @Transactional(readOnly = true)
    Optional<String> link(long id) {
        get(id);
        return listings.tokenSecret(id).flatMap(tokens::decrypt).map(this::listingLink);
    }

    /** Withdraws the listing without letting; its applicant data is deleted six months later (decision 505). */
    void withdraw(long id) {
        Listing listing = requireOpen(id);
        listings.setToken(id, null, null);
        listings.setStatus(id, Status.WITHDRAWN);
        listings.viewings(id).forEach(v -> viewings.cancel(v.appointmentId()));
        listings.scheduleDeletion(listing.id(), today().plusMonths(RETENTION_MONTHS));
    }

    /** The missing energy details an ad must contain (§ 87 GEG); empty when complete. */
    static List<String> missingEnergy(Energy energy) {
        List<String> missing = new ArrayList<>();
        if (energy.kind() == null) {
            missing.add("kind");
        }
        if (energy.value() == null) {
            missing.add("value");
        }
        if (energy.source() == null || energy.source().isBlank()) {
            missing.add("source");
        }
        if (energy.year() == null) {
            missing.add("year");
        }
        if (energy.efficiencyClass() == null) {
            missing.add("class");
        }
        return missing;
    }

    /** The ad text to copy (decision 501): plain text with the mandatory energy details, at most 4000 characters. */
    @Transactional(readOnly = true)
    String adText(long id) {
        Listing listing = get(id);
        return DocumentLanguage.call(languages.organization(), () -> {
            Locale locale = DocumentLanguage.locale();
            LetterFormat format = DocumentLanguage.format();
            ListingData d = listing.data();
            UnitFacts u = listing.unit();
            List<String> lines = new ArrayList<>();
            lines.add(d.title());
            lines.add(u.address());
            lines.add("");
            if (u.areaSqm() != null) {
                lines.add(text(locale, "ad.size", u.areaSqm().stripTrailingZeros().toPlainString(),
                        u.rooms() == null ? "–" : u.rooms().stripTrailingZeros().toPlainString()));
            }
            BigDecimal prepayments = zero(d.utilityPrepayment()).add(zero(d.heatingPrepayment()));
            lines.add(text(locale, "ad.rent", format.money(d.baseRent()), format.money(prepayments),
                    format.money(d.baseRent().add(prepayments))));
            if (d.deposit() != null) {
                lines.add(text(locale, "ad.deposit", format.money(d.deposit())));
            }
            lines.add(text(locale, "ad.available", format.date(d.availableFrom())));
            if (d.description() != null) {
                lines.add("");
                lines.add(d.description());
            }
            if (!d.features().isEmpty()) {
                lines.add("");
                d.features().forEach(f -> lines.add("• " + f));
            }
            lines.add("");
            lines.add(text(locale, "text.energy"));
            energyRows(d.energy(), locale).forEach(r -> lines.add(r.get("label") + ": " + r.get("value")));
            List<String> missing = missingEnergy(d.energy());
            if (!missing.isEmpty()) {
                lines.add(energyWarning(missing, locale));
            }
            link(id).ifPresent(l -> {
                lines.add("");
                lines.add(l);
            });
            ListingRepository.Organization org = listings.organization();
            lines.add("");
            lines.add(text(locale, "ad.contact", org.email() == null ? org.name() : org.name() + ", " + org.email()));
            String text = String.join("\n", lines);
            return text.length() > AD_TEXT_LIMIT ? text.substring(0, AD_TEXT_LIMIT) : text;
        });
    }

    /** The exposé (decision 501): pictures, key data, description, features, energy details and contact. */
    @Transactional(readOnly = true)
    byte[] expose(long id) {
        Listing listing = get(id);
        return DocumentLanguage.call(languages.organization(), () -> {
            Locale locale = DocumentLanguage.locale();
            ListingData d = listing.data();
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("title", d.title());
            data.put("address", listing.unit().address());
            List<String> pictures = d.pictureIds().stream().map(pictureId -> {
                var file = archive.attachment(pictureId);
                return Thumbnails.dataUri(file.content(), file.mimeType(), PICTURE_WIDTH);
            }).filter(java.util.Objects::nonNull).toList();
            // Empty lists stay away: templates test a value, not its size (ADR-027).
            data.put("pictures", pictures.isEmpty() ? null : pictures);
            data.put("facts", facts(listing, locale));
            data.put("description", d.description());
            data.put("features", d.features().isEmpty() ? null : d.features());
            data.put("energy", energyRows(d.energy(), locale));
            List<String> missing = missingEnergy(d.energy());
            data.put("energyMissing", missing.isEmpty() ? null : energyWarning(missing, locale));
            data.put("viewingNote", d.viewingNote());
            ListingRepository.Organization org = listings.organization();
            data.put("organization", org.name());
            data.put("contact", org.email() == null ? "" : org.email());
            Map<String, String> text = new HashMap<>();
            for (String key : List.of("facts", "description", "features", "energy", "viewing", "contact")) {
                text.put(key, text(locale, "text." + key));
            }
            data.put("text", text);
            return templates.render(DocumentType.EXPOSE, data, locale, frames.document(List.of(), locale));
        });
    }

    String exposeFileName(long id) {
        return DocumentLanguage.call(languages.organization(),
                () -> text(DocumentLanguage.locale(), "exposeFile", get(id).data().title()));
    }

    /** Key data of the listing for the exposé and the public page. */
    List<Map<String, String>> facts(Listing listing, Locale locale) {
        LetterFormat format = LetterFormat.of(DocumentLanguage.current());
        ListingData d = listing.data();
        UnitFacts u = listing.unit();
        List<Map<String, String>> rows = new ArrayList<>();
        row(rows, text(locale, "facts.baseRent"), format.money(d.baseRent()));
        if (d.utilityPrepayment() != null) {
            row(rows, text(locale, "facts.utilityPrepayment"), format.money(d.utilityPrepayment()));
        }
        if (d.heatingPrepayment() != null) {
            row(rows, text(locale, "facts.heatingPrepayment"), format.money(d.heatingPrepayment()));
        }
        row(rows, text(locale, "facts.totalRent"), format.money(d.baseRent().add(zero(d.utilityPrepayment()))
                .add(zero(d.heatingPrepayment()))));
        if (d.deposit() != null) {
            row(rows, text(locale, "facts.deposit"), format.money(d.deposit()));
        }
        if (u.areaSqm() != null) {
            row(rows, text(locale, "facts.area"), u.areaSqm().stripTrailingZeros().toPlainString() + " m²");
        }
        if (u.rooms() != null) {
            row(rows, text(locale, "facts.rooms"), u.rooms().stripTrailingZeros().toPlainString());
        }
        if (u.floor() != null) {
            row(rows, text(locale, "facts.floor"), u.floor());
        }
        row(rows, text(locale, "facts.availableFrom"), format.date(d.availableFrom()));
        return rows;
    }

    List<Map<String, String>> energyRows(Energy e, Locale locale) {
        List<Map<String, String>> rows = new ArrayList<>();
        if (e.kind() != null) {
            row(rows, text(locale, "energy.kind"), text(locale, "energy.kind." + e.kind().name()));
        }
        if (e.value() != null) {
            java.text.NumberFormat number = java.text.NumberFormat.getNumberInstance(locale);
            number.setMaximumFractionDigits(1);
            row(rows, text(locale, "energy.value"), number.format(e.value()) + " kWh/(m²·a)");
        }
        if (e.source() != null) {
            row(rows, text(locale, "energy.source"), e.source());
        }
        if (e.year() != null) {
            row(rows, text(locale, "energy.year"), String.valueOf(e.year()));
        }
        if (e.efficiencyClass() != null) {
            row(rows, text(locale, "energy.class"), e.efficiencyClass());
        }
        return rows;
    }

    String energyWarning(List<String> missing, Locale locale) {
        List<String> labels = missing.stream().map(m -> text(locale, "energy." + m)).toList();
        return text(locale, "energy.missing", String.join(", ", labels));
    }

    // Viewings (decision 503)

    @Transactional(readOnly = true)
    List<Viewing> viewings(long listingId) {
        get(listingId);
        return listings.viewings(listingId);
    }

    /** A viewing slot – single or group viewing with capacity – as appointment of the unit in the calendar. */
    long offerViewing(long listingId, Instant startsAt, Instant endsAt, int capacity, String place) {
        Listing listing = requireOpen(listingId);
        if (!endsAt.isAfter(startsAt)) {
            throw new FieldValidationException("endsAt", "AfterStart");
        }
        if (startsAt.isBefore(clock.instant())) {
            throw new FieldValidationException("startsAt", "InFuture");
        }
        String title = DocumentLanguage.call(languages.organization(),
                () -> text(DocumentLanguage.locale(), "viewingTitle", listing.unit().unitName()));
        long appointmentId = viewings.create(title, startsAt, endsAt,
                place == null || place.isBlank() ? listing.unit().address() : place.strip(), null,
                listing.unit().propertyId(), listing.unit().unitId());
        return listings.insertViewing(listingId, appointmentId, capacity);
    }

    /** Withdraws a viewing slot; its bookings are released. */
    void cancelViewing(long listingId, long viewingId) {
        Viewing viewing = listings.viewings(listingId).stream().filter(v -> v.id() == viewingId).findFirst()
                .orElseThrow(ListingService::notFound);
        viewings.cancel(viewing.appointmentId());
        listings.applicants(listingId).stream().filter(a -> Long.valueOf(viewingId).equals(a.viewingId()))
                .forEach(a -> listings.book(a.id(), null));
    }

    // Applicants

    @Transactional(readOnly = true)
    List<Applicant> applicants(long listingId) {
        get(listingId);
        return listings.applicants(listingId);
    }

    @Transactional(readOnly = true)
    Applicant applicant(long id) {
        return listings.applicant(id).orElseThrow(ListingService::notFound);
    }

    /** An applicant entered by staff (from a call or email); gets the link if an email address is known. */
    long addApplicant(long listingId, Enquiry enquiry) {
        Listing listing = requireOpen(listingId);
        if (listings.applicantByEmail(listingId, enquiry.email()).isPresent()) {
            throw new FieldValidationException("email", "Unique");
        }
        ListingTokens.Token token = tokens.create();
        long id = listings.insertApplicant(listingId, token.hash(), token.encrypted(), enquiry, true);
        sendApplicantEmail(id, enquiry.email(), listing, ApplicantEmail.CONFIRMATION, token.value());
        return id;
    }

    /** Invites applicants to book a viewing (status INVITED, email with the link). */
    int invite(long listingId, List<Long> applicantIds) {
        Listing listing = requireOpen(listingId);
        int invited = 0;
        for (long applicantId : applicantIds) {
            Applicant a = applicant(applicantId);
            if (a.listingId() != listingId || !a.status().open()) {
                continue;
            }
            if (a.status() == ApplicantStatus.NEW) {
                listings.setApplicantStatus(applicantId, ApplicantStatus.INVITED);
            }
            sendApplicantEmail(a, listing, ApplicantEmail.VIEWINGS);
            invited++;
        }
        return invited;
    }

    /** Status changes staff make by hand: viewed, shortlisted, rejected (without email) or back to new. */
    void setStatus(long id, int version, ApplicantStatus status) {
        Applicant a = applicant(id);
        requireOpen(a.listingId());
        if (!a.status().open() || status == ApplicantStatus.SELECTED || status == ApplicantStatus.WITHDRAWN
                || status == ApplicantStatus.DISCLOSED) {
            throw new FieldValidationException("status", "Transition");
        }
        if (!listings.setApplicantStatus(id, version, status)) {
            throw new ConcurrentModificationException();
        }
    }

    void setNotes(long id, int version, String notes) {
        applicant(id);
        if (!listings.setNotes(id, version, notes)) {
            throw new ConcurrentModificationException();
        }
    }

    /** Stage 2 (decision 502): only after the viewing. */
    void requestDisclosure(long id) {
        Applicant a = applicant(id);
        Listing listing = requireOpen(a.listingId());
        if (a.status() != ApplicantStatus.VIEWED) {
            throw new ConflictException(ProblemCodes.APPLICANT_STAGE, "The applicant has not viewed the flat yet.");
        }
        listings.requestDisclosure(id);
        sendApplicantEmail(a, listing, ApplicantEmail.DISCLOSURE);
    }

    /** Stage 3 (decision 502): proofs only from the shortlisted applicant. */
    void requestDocuments(long id) {
        Applicant a = applicant(id);
        Listing listing = requireOpen(a.listingId());
        if (a.status() != ApplicantStatus.SHORTLISTED) {
            throw new ConflictException(ProblemCodes.APPLICANT_STAGE, "Only a shortlisted applicant gives proofs.");
        }
        listings.requestDocuments(id);
        sendApplicantEmail(a, listing, ApplicantEmail.DOCUMENTS);
    }

    /** The personal link of an applicant, e.g. to pass on by phone; empty if it cannot be restored. */
    @Transactional(readOnly = true)
    Optional<String> applicantLink(long applicantId) {
        applicant(applicantId);
        return listings.applicantTokenSecret(applicantId).flatMap(tokens::decrypt).map(this::applicationLink);
    }

    @Transactional(readOnly = true)
    List<ApplicantDocument> documents(long applicantId) {
        applicant(applicantId);
        return listings.documents(applicantId);
    }

    @Transactional(readOnly = true)
    ApplicantFile document(long applicantId, long documentId) {
        ApplicantDocument document = documents(applicantId).stream().filter(d -> d.id() == documentId).findFirst()
                .orElseThrow(ListingService::notFound);
        InputStream in = files.open(document.storageKey()).orElseThrow(ListingService::notFound);
        try (in) {
            return new ApplicantFile(document.fileName(), document.mimeType(), in.readAllBytes());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    record ApplicantFile(String fileName, String mimeType, byte[] content) {

        @Override
        public String toString() {
            return "ApplicantFile[redacted]";
        }
    }

    /** A further tenant entered when selecting (decision 504). */
    record FurtherTenant(String firstName, String lastName, String email, String phone) {

        @Override
        public String toString() {
            return "FurtherTenant[redacted]";
        }
    }

    record Selection(long leaseId, List<Long> contactIds) {
    }

    /**
     * "Select" (decision 504): contacts for the applicant and further tenants, a draft lease with the listing's
     * amounts starting when the flat is available; the proofs move to the applicant's contact. The listing is let.
     */
    Selection select(long applicantId, List<FurtherTenant> further) {
        Applicant a = applicant(applicantId);
        Listing listing = requireOpen(a.listingId());
        if (!a.status().open()) {
            throw new FieldValidationException("status", "Transition");
        }
        Enquiry e = a.enquiry();
        long contactId = contacts.createPerson(e.firstName(), e.lastName(), e.email(), e.phone());
        List<Long> contactIds = new ArrayList<>(List.of(contactId));
        for (FurtherTenant t : further) {
            contactIds.add(contacts.createPerson(t.firstName(), t.lastName(), t.email(), t.phone()));
        }
        ListingData d = listing.data();
        List<RentComponentRequest> components = new ArrayList<>();
        components.add(new RentComponentRequest(RentComponentType.BASE_RENT, d.baseRent(), null));
        if (d.utilityPrepayment() != null && d.utilityPrepayment().signum() > 0) {
            components.add(new RentComponentRequest(RentComponentType.UTILITY_PREPAYMENT, d.utilityPrepayment(),
                    null));
        }
        if (d.heatingPrepayment() != null && d.heatingPrepayment().signum() > 0) {
            components.add(new RentComponentRequest(RentComponentType.HEATING_PREPAYMENT, d.heatingPrepayment(),
                    null));
        }
        DepositRequest deposit = d.deposit() == null || d.deposit().signum() == 0 ? null
                : new DepositRequest(DepositType.CASH, d.deposit(), null, null, null, null, null, 3, null);
        Integer persons = a.disclosure().adults() == null ? null
                : a.disclosure().adults() + (a.disclosure().children() == null ? 0 : a.disclosure().children());
        LeaseDetails lease = leases.create(new LeaseCreateRequest(listing.unit().propertyId(),
                List.of(listing.unit().unitId()), LeaseUsage.RESIDENTIAL, null, d.availableFrom(), null, null, null,
                null, null, null, RentType.STANDARD, null, null, null, null, null,
                contactIds.stream().map(id -> new PartyRequest(id, PartyRole.TENANT, null, null, null)).toList(),
                components, deposit, persons, null, false));
        for (ApplicantDocument document : listings.documents(applicantId)) {
            files.open(document.storageKey()).ifPresent(in -> {
                try (in) {
                    archive.storeForContact(contactId, document.fileName(), in.readAllBytes(),
                            document.kind() == ListingRepository.DocumentKind.CREDIT ? DocumentCategory.CERTIFICATE
                                    : DocumentCategory.PROOF, null);
                } catch (IOException ex) {
                    throw new UncheckedIOException(ex);
                }
            });
            files.delete(document.storageKey());
        }
        listings.deleteDocuments(applicantId);
        listings.selected(applicantId, contactId);
        listings.let(listing.id(), lease.lease().id());
        listings.viewings(listing.id()).stream().filter(v -> v.startsAt().isAfter(clock.instant()))
                .forEach(v -> viewings.cancel(v.appointmentId()));
        return new Selection(lease.lease().id(), contactIds);
    }

    /** "Send rejections": every open applicant gets the rejection template, without reasons (decision 504). */
    int sendRejections(long listingId) {
        Listing listing = get(listingId);
        int sent = 0;
        for (Applicant a : listings.applicants(listingId)) {
            if (!a.status().open()) {
                continue;
            }
            listings.setApplicantStatus(a.id(), ApplicantStatus.REJECTED);
            DocumentLanguage.run(languages.organization(), () -> {
                var email = emailTemplates.applicationRejected(listing.data().title(), listings.organization().name(),
                        DocumentLanguage.locale());
                emails.toAddress(EmailSource.APPLICATION, a.id(), a.enquiry().email(), email.subject(), email.text());
            });
            sent++;
        }
        return sent;
    }

    // Deletion (decision 505)

    /**
     * Deletes the applicant data that is due: six months after the draft lease of the listing was activated or the
     * listing withdrawn, 30 days after an applicant withdrew. Files are removed from the storage; the change history
     * keeps no personal data of applicants (changeset 0145). Returns the number of deleted applicants.
     */
    int deleteDueApplicants(LocalDate today) {
        List<Long> due = applicantsDueForDeletion(today);
        due.forEach(this::deleteDueApplicant);
        return due.size();
    }

    List<Long> applicantsDueForDeletion() {
        return applicantsDueForDeletion(today());
    }

    private List<Long> applicantsDueForDeletion(LocalDate today) {
        listings.activatedLettings().forEach(l -> listings.scheduleDeletion(l.listingId(),
                l.activatedOn().plusMonths(RETENTION_MONTHS)));
        listings.withdrawnListings().forEach(l -> listings.scheduleDeletion(l.listingId(),
                l.activatedOn().plusMonths(RETENTION_MONTHS)));
        return listings.dueForDeletion(today);
    }

    /** Deletes one applicant with the files; the nightly job does each by itself. */
    int deleteDueApplicant(long applicantId) {
        listings.documents(applicantId).forEach(d -> files.delete(d.storageKey()));
        listings.deleteApplicant(applicantId);
        return 1;
    }

    // Emails

    void sendApplicantEmail(Applicant a, Listing listing, ApplicantEmail kind) {
        String token = listings.applicantTokenSecret(a.id()).flatMap(tokens::decrypt).orElseGet(() -> {
            // Without the secret key the link cannot be restored: a new one replaces it.
            ListingTokens.Token fresh = tokens.create();
            listings.updateEnquiry(a.id(), fresh.hash(), fresh.encrypted(), a.enquiry());
            return fresh.value();
        });
        sendApplicantEmail(a.id(), a.enquiry().email(), listing, kind, token);
    }

    void sendApplicantEmail(long applicantId, String email, Listing listing, ApplicantEmail kind, String token) {
        DocumentLanguage.run(languages.organization(), () -> {
            var rendered = emailTemplates.applicant(kind, listing.data().title(), listings.organization().name(),
                    applicationLink(token), DocumentLanguage.locale());
            emails.toAddress(EmailSource.APPLICATION, applicantId, email, rendered.subject(), rendered.text());
        });
    }

    String listingLink(String token) {
        return publicUrl + "/listing/" + token;
    }

    String applicationLink(String token) {
        return publicUrl + "/application/" + token;
    }

    // Helpers

    private UnitFacts requireAvailable(long unitId) {
        UnitFacts unit = listings.unit(unitId).orElseThrow(() -> new FieldValidationException("unitId",
                "UnitExists"));
        if (listings.propertyArchived(unitId)) {
            throw new FieldValidationException("unitId", "Archived");
        }
        if (listings.occupancy(unitId, today()).stream().anyMatch(o -> o.end() == null)) {
            throw new ConflictException(ProblemCodes.UNIT_NOT_AVAILABLE,
                    "The unit has a running lease without end date.");
        }
        return unit;
    }

    private LocalDate availableFrom(long unitId) {
        return listings.occupancy(unitId, today()).stream().map(Occupancy::end).filter(java.util.Objects::nonNull)
                .max(LocalDate::compareTo).map(end -> end.plusDays(1)).orElse(today());
    }

    private Listing requireOpen(long id) {
        Listing listing = get(id);
        if (listing.status() == Status.LET || listing.status() == Status.WITHDRAWN) {
            throw new ConflictException(ProblemCodes.LISTING_CLOSED, "The listing is let or withdrawn.");
        }
        return listing;
    }

    private ListingData valid(UnitFacts unit, ListingData d) {
        if (!listings.picturesOfUnit(d.pictureIds(), unit.unitId(), unit.propertyId())) {
            throw new FieldValidationException("pictureIds", "PictureOfUnit");
        }
        return d;
    }

    private static BigDecimal sum(List<RentComponent> components, RentComponentType type) {
        return components.stream().filter(c -> c.type() == type).map(RentComponent::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static BigDecimal nullIfZero(BigDecimal value) {
        return value.signum() == 0 ? null : value;
    }

    private static BigDecimal zero(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private static void row(List<Map<String, String>> rows, String label, String value) {
        rows.add(Map.of("label", label, "value", value));
    }

    String text(Locale locale, String key, Object... args) {
        return messages.getMessage("listing." + key, args, locale);
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
