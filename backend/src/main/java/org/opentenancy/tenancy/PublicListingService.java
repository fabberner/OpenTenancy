package org.opentenancy.tenancy;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

import org.opentenancy.documents.DocumentArchive;
import org.opentenancy.documents.DocumentFiles;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.ProblemCodes;
import org.opentenancy.shared.language.DocumentLanguage;
import org.opentenancy.shared.security.RequestLimiter;
import org.opentenancy.shared.tenant.TenantContext;
import org.opentenancy.templates.EmailTemplates.ApplicantEmail;
import org.opentenancy.tenancy.ListingRepository.Applicant;
import org.opentenancy.tenancy.ListingRepository.ApplicantDocument;
import org.opentenancy.tenancy.ListingRepository.ApplicantStatus;
import org.opentenancy.tenancy.ListingRepository.Disclosure;
import org.opentenancy.tenancy.ListingRepository.DocumentKind;
import org.opentenancy.tenancy.ListingRepository.Enquiry;
import org.opentenancy.tenancy.ListingRepository.Listing;
import org.opentenancy.tenancy.ListingRepository.PictureFile;
import org.opentenancy.tenancy.ListingRepository.Status;
import org.opentenancy.tenancy.ListingRepository.TokenOwner;
import org.opentenancy.tenancy.ListingRepository.Viewing;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.server.ResponseStatusException;

/**
 * The public listing page and the applicant's personal page (requirement 180, ADR-054): a token reaches only its
 * listing or its own application; the request then runs inside the organization of the token. Applications are
 * limited per address and per listing; a filled honeypot field is ignored silently.
 */
@Service
class PublicListingService {

    /** Enquiries per address and hour, per listing and day (requirement 180). */
    static final int PER_ADDRESS = 5;
    static final int PER_LISTING = 200;
    /** Uploads: at most 10 files of 10 MB (requirement 180). */
    static final int MAX_FILES = 10;
    static final long MAX_FILE_BYTES = 10L * 1024 * 1024;
    private static final List<String> FILE_TYPES = List.of("application/pdf", "image/jpeg", "image/png");

    private final ListingRepository listings;
    private final ListingService service;
    private final DocumentFiles files;
    private final DocumentArchive archive;
    private final Clock clock;
    private final TransactionTemplate transactions;
    private final RequestLimiter perAddress;
    private final RequestLimiter perListing;
    private final RequestLimiter reads;

    PublicListingService(ListingRepository listings, ListingService service, DocumentFiles files,
            DocumentArchive archive, Clock clock, PlatformTransactionManager transactionManager) {
        this.listings = listings;
        this.service = service;
        this.files = files;
        this.archive = archive;
        this.clock = clock;
        this.transactions = new TransactionTemplate(transactionManager);
        this.perAddress = new RequestLimiter(PER_ADDRESS, Duration.ofHours(1), clock);
        this.perListing = new RequestLimiter(PER_LISTING, Duration.ofDays(1), clock);
        this.reads = new RequestLimiter(600, Duration.ofMinutes(10), clock);
    }

    /** What the public page shows: the listing, its key data and energy details, the organization. */
    record PublicListing(Listing listing, List<Map<String, String>> facts, List<Map<String, String>> energy,
            String energyWarning, String organization, String email) {
    }

    /** The listing of a link; empty when the link is unknown or the listing no longer published. */
    Optional<PublicListing> listing(String token, String address) {
        limitReads(address);
        return inListing(token, listing -> DocumentLanguage.call(DocumentLanguage.current(), () -> {
            Locale locale = DocumentLanguage.locale();
            List<String> missing = ListingService.missingEnergy(listing.data().energy());
            var org = listings.organization();
            return new PublicListing(listing, service.facts(listing, locale),
                    service.energyRows(listing.data().energy(), locale),
                    missing.isEmpty() ? null : service.energyWarning(missing, locale), org.name(), org.email());
        }));
    }

    record PublicFile(String fileName, String mimeType, byte[] content) {

        /** Name, type and size, not the content. */
        @Override
        public String toString() {
            return "PublicFile[fileName=" + fileName + ", mimeType=" + mimeType + ", bytes="
                    + (content == null ? 0 : content.length) + "]";
        }
    }

    Optional<PublicFile> picture(String token, long documentId, String address) {
        limitReads(address);
        return inListing(token, listing -> listings.picture(listing.id(), documentId).flatMap(this::read))
                .flatMap(Function.identity());
    }

    /**
     * Stage 1 (decision 502): the enquiry. The answer is the same for every link, a filled honeypot or a repeated
     * email, so nobody learns which links or addresses exist. A repeated email updates the application and sends the
     * link again.
     */
    void apply(String token, Enquiry enquiry, boolean consent, String honeypot, String address) {
        if (!perAddress.allow("apply:" + RequestLimiter.network(address))) {
            throw tooMany();
        }
        if (honeypot != null && !honeypot.isBlank()) {
            return;
        }
        if (!consent) {
            throw new FieldValidationException("consent", "AssertTrue");
        }
        if (!ListingTokens.wellFormed(token)) {
            return;
        }
        Optional<TokenOwner> owner = listings.listingByToken(ListingTokens.hash(token));
        if (owner.isEmpty()) {
            return;
        }
        if (!perListing.allow("listing:" + owner.get().id())) {
            throw tooMany();
        }
        TenantContext.callWithTenant(owner.get().tenantId(), () -> transactions.execute(status -> {
            Listing listing = listings.find(owner.get().id()).orElse(null);
            if (listing == null || listing.status() != Status.PUBLISHED) {
                return null;
            }
            ListingTokens.Token fresh = service.tokens().create();
            Optional<Long> existing = listings.applicantByEmail(listing.id(), enquiry.email());
            long id;
            if (existing.isPresent()) {
                Applicant a = listings.applicant(existing.get()).orElseThrow();
                if (!a.status().open()) {
                    return null;
                }
                id = a.id();
                listings.updateEnquiry(id, fresh.hash(), fresh.encrypted(), enquiry);
            } else {
                id = listings.insertApplicant(listing.id(), fresh.hash(), fresh.encrypted(), enquiry, false);
            }
            service.sendApplicantEmail(id, enquiry.email(), listing, ApplicantEmail.CONFIRMATION, fresh.value());
            return null;
        }));
    }

    /** The applicant's page: the listing, the status, the viewing slots and what is asked at this stage. */
    record PublicApplication(Applicant applicant, PublicListing listing, List<Viewing> viewings,
            List<ApplicantDocument> documents, boolean disclosureOpen, boolean documentsOpen) {
    }

    Optional<PublicApplication> application(String token, String address) {
        limitReads(address);
        return inApplication(token, a -> {
            Listing listing = listings.find(a.listingId()).orElseThrow();
            Locale locale = DocumentLanguage.locale();
            List<String> missing = ListingService.missingEnergy(listing.data().energy());
            var org = listings.organization();
            PublicListing shown = new PublicListing(listing, service.facts(listing, locale),
                    service.energyRows(listing.data().energy(), locale),
                    missing.isEmpty() ? null : service.energyWarning(missing, locale), org.name(), org.email());
            List<Viewing> viewings = a.status() == ApplicantStatus.INVITED || a.viewingId() != null
                    ? listings.viewings(listing.id()).stream().filter(v -> !v.cancelled()).toList() : List.of();
            return new PublicApplication(a, shown, viewings, listings.documents(a.id()), disclosureOpen(a),
                    documentsOpen(a));
        });
    }

    /** Stage 2 (decision 502): only after the management asked for it. */
    void disclose(String token, Disclosure disclosure, String address) {
        limitReads(address);
        requireApplication(inApplication(token, a -> {
            if (!disclosureOpen(a)) {
                throw new ConflictException(ProblemCodes.APPLICANT_STAGE, "The self-disclosure is not requested.");
            }
            Listing listing = listings.find(a.listingId()).orElseThrow();
            Disclosure valid = disclosure;
            if (!listing.unit().subsidized()) {
                valid = new Disclosure(disclosure.adults(), disclosure.children(), disclosure.netIncome(),
                        disclosure.employment(), disclosure.pets(), null, null);
            }
            listings.saveDisclosure(a.id(), valid);
            return true;
        }));
    }

    /** Stage 3 (decision 502): proofs, only from the shortlisted applicant asked for them. */
    long upload(String token, DocumentKind kind, String fileName, byte[] content, String address) {
        limitReads(address);
        return requireApplication(inApplication(token, a -> {
            if (!documentsOpen(a)) {
                throw new ConflictException(ProblemCodes.APPLICANT_STAGE, "No documents are requested.");
            }
            if (listings.documents(a.id()).size() >= MAX_FILES) {
                throw new FieldValidationException("file", "MaxFiles");
            }
            String mimeType = mimeType(fileName, content);
            if (content.length == 0 || content.length > MAX_FILE_BYTES || mimeType == null) {
                throw new FieldValidationException("file", "FileType");
            }
            String key = files.store(new ByteArrayInputStream(content), content.length, mimeType);
            String name = fileName == null || fileName.isBlank() ? "upload" : fileName.strip();
            return listings.insertDocument(a.id(), kind, name.length() > 255 ? name.substring(0, 255) : name,
                    mimeType, content.length, key);
        }));
    }

    /** Books a viewing slot (decision 503): group slots until full; booking again moves the booking. */
    void book(String token, Long viewingId, String address) {
        limitReads(address);
        requireApplication(inApplication(token, a -> {
            if (!a.status().open() || (a.status() != ApplicantStatus.INVITED && a.viewingId() == null)) {
                throw new ConflictException(ProblemCodes.APPLICANT_STAGE, "No viewing is offered to the applicant.");
            }
            if (viewingId == null) {
                listings.book(a.id(), null);
                return true;
            }
            listings.lockViewing(viewingId);
            Viewing viewing = listings.viewings(a.listingId()).stream().filter(v -> v.id() == viewingId)
                    .findFirst().orElseThrow(() -> new ConflictException(ProblemCodes.VIEWING_FULL,
                            "The viewing is not offered."));
            if (viewing.cancelled() || viewing.startsAt().isBefore(clock.instant())
                    || (viewing.full() && !viewingId.equals(a.viewingId()))) {
                throw new ConflictException(ProblemCodes.VIEWING_FULL, "The viewing is full or over.");
            }
            listings.book(a.id(), viewingId);
            return true;
        }));
    }

    /** The applicant withdraws; the data is deleted after 30 days (requirement 180). */
    void withdraw(String token, String address) {
        limitReads(address);
        requireApplication(inApplication(token, a -> {
            if (a.status().open()) {
                listings.withdraw(a.id(), service.today().plusDays(ListingService.WITHDRAWN_DAYS));
            }
            return true;
        }));
    }

    static boolean disclosureOpen(Applicant a) {
        return a.disclosureRequestedAt() != null && a.status().open();
    }

    static boolean documentsOpen(Applicant a) {
        return a.documentsRequestedAt() != null && a.status() == ApplicantStatus.SHORTLISTED;
    }

    private <T> Optional<T> inListing(String token, Function<Listing, T> action) {
        if (!ListingTokens.wellFormed(token)) {
            return Optional.empty();
        }
        Optional<TokenOwner> owner = listings.listingByToken(ListingTokens.hash(token));
        if (owner.isEmpty()) {
            return Optional.empty();
        }
        return TenantContext.callWithTenant(owner.get().tenantId(), () -> transactions.execute(status -> {
            Optional<Listing> listing = listings.find(owner.get().id())
                    .filter(l -> l.status() == Status.PUBLISHED);
            return listing.map(l -> DocumentLanguage.call(service.organizationLanguage(), () -> action.apply(l)));
        }));
    }

    private <T> Optional<T> inApplication(String token, Function<Applicant, T> action) {
        if (!ListingTokens.wellFormed(token)) {
            return Optional.empty();
        }
        Optional<TokenOwner> owner = listings.applicantByToken(ListingTokens.hash(token));
        if (owner.isEmpty()) {
            return Optional.empty();
        }
        return TenantContext.callWithTenant(owner.get().tenantId(), () -> transactions.execute(status ->
                listings.applicant(owner.get().id())
                        .map(a -> DocumentLanguage.call(service.organizationLanguage(), () -> action.apply(a)))));
    }

    private static <T> T requireApplication(Optional<T> result) {
        return result.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private void limitReads(String address) {
        if (!reads.allow("read:" + RequestLimiter.network(address))) {
            throw tooMany();
        }
    }

    private Optional<PublicFile> read(PictureFile picture) {
        String key = picture.storageKey();
        Optional<InputStream> thumb = files.open(key + DocumentFiles.THUMBNAIL_SUFFIX);
        Optional<InputStream> stream = thumb.isPresent() ? thumb : files.open(key);
        boolean isThumb = thumb.isPresent();
        return stream.map(in -> {
            try (in) {
                return new PublicFile(picture.fileName(), isThumb ? "image/jpeg" : picture.mimeType(),
                        in.readAllBytes());
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
    }

    private String mimeType(String fileName, byte[] content) {
        if (!archive.accepts(fileName, content)) {
            return null;
        }
        String name = fileName == null ? "" : fileName.toLowerCase(Locale.ROOT);
        String type = name.endsWith(".pdf") ? "application/pdf"
                : name.endsWith(".png") ? "image/png"
                        : name.endsWith(".jpg") || name.endsWith(".jpeg") ? "image/jpeg" : null;
        return FILE_TYPES.contains(type) ? type : null;
    }

    private static ErrorResponseException tooMany() {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.TOO_MANY_REQUESTS,
                "Too many requests; please try again later.");
        problem.setProperty("code", ProblemCodes.TOO_MANY_REQUESTS);
        return new ErrorResponseException(HttpStatus.TOO_MANY_REQUESTS, problem, null);
    }

    Instant now() {
        return clock.instant();
    }
}
