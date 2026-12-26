package org.opentenancy.documents;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import org.opentenancy.documents.DocumentTextRepository.Pending;
import org.opentenancy.documents.DocumentTextRepository.Progress;
import org.opentenancy.documents.DocumentTextRepository.Source;
import org.opentenancy.documents.DocumentTextRepository.Text;
import org.opentenancy.shared.jobs.OperatingProblem;
import org.opentenancy.shared.jobs.OperatingProblems;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * The text of the documents (requirement 167, ADR-051): reads the text layer of PDFs and hands scans and images to
 * text recognition (requirement 168) when this installation has it. Runs in the background; nothing here is logged
 * but document IDs and problem codes.
 */
@Service
public class DocumentTextService {

    /** Documents read per organization and run of the job; text layers are fast. */
    static final int BATCH = 25;
    /** Attempts before a document is FAILED (requirement 167). */
    static final int MAX_ATTEMPTS = 3;

    private static final Logger LOG = LoggerFactory.getLogger(DocumentTextService.class);

    /** A recognition still running after this time was interrupted (requirement 168). */
    static final Duration STALE = Duration.ofMinutes(15);

    /** How long the text recognition may be away before administrators are told (decision 597). */
    private static final Duration TOLERATED = Duration.ofHours(1);

    private final DocumentTextRepository texts;
    private final DocumentRepository documents;
    private final DocumentStorage storage;
    private final Clock clock;
    private final OcrClient ocr;
    private final OperatingProblems problems;
    private final boolean ocrAvailable;
    /** Since when the text recognition container does not answer; null while it does (requirement 168). */
    private final AtomicReference<Instant> ocrUnreachableSince = new AtomicReference<>();

    DocumentTextService(DocumentTextRepository texts, DocumentRepository documents, DocumentStorage storage,
            Clock clock, OcrClient ocr, OperatingProblems problems) {
        this.texts = texts;
        this.documents = documents;
        this.storage = storage;
        this.clock = clock;
        this.ocr = ocr;
        this.problems = problems;
        this.ocrAvailable = ocr.available();
    }

    /** Whether this installation recognizes text in scans and images (requirement 168, decision 446). */
    public boolean ocrAvailable() {
        return ocrAvailable;
    }

    /** Since when the text recognition does not answer, if it does not. */
    Optional<Instant> ocrUnreachableSince() {
        return Optional.ofNullable(ocrUnreachableSince.get());
    }

    /**
     * Recognizes the waiting scans of the bound organization one after another until {@code until} (requirement 168,
     * decision 447). Stops when the container does not answer; the document waits again without counting an attempt.
     * Returns the number of documents recognized.
     */
    int recognizePending(Instant until) {
        if (!ocrAvailable) {
            texts.finishWithoutOcr(clock.instant());
            problems.solve(OperatingProblem.TEXT_RECOGNITION);
            return 0;
        }
        texts.releaseStale(clock.instant().minus(STALE));
        int recognized = 0;
        boolean unreachable = false;
        // A document that failed waits for the next run instead of using up its attempts at once.
        Set<Long> tried = new HashSet<>();
        while (clock.instant().isBefore(until)) {
            List<Pending> next = texts.next(DocumentTextStatus.OCR_PENDING, tried.size() + 1).stream()
                    .filter(d -> !tried.contains(d.documentId())).toList();
            if (next.isEmpty()) {
                break;
            }
            Pending document = next.getFirst();
            tried.add(document.documentId());
            if (!texts.move(document.documentId(), DocumentTextStatus.OCR_PENDING, DocumentTextStatus.OCR_RUNNING)) {
                continue;
            }
            try {
                OcrClient.Result result = ocr.recognize(read(document.storageKey()), document.mimeType(),
                        TextLayerReader.MAX_PAGES);
                int pages = document.pages() == null ? result.pages() : Math.max(document.pages(), result.pages());
                texts.done(document.documentId(), Source.OCR, result.text(), pages, clock.instant());
                ocrUnreachableSince.set(null);
                recognized++;
            } catch (OcrClient.Unavailable _) {
                texts.move(document.documentId(), DocumentTextStatus.OCR_RUNNING, DocumentTextStatus.OCR_PENDING);
                ocrUnreachableSince.compareAndSet(null, clock.instant());
                unreachable = true;
                LOG.warn("Text recognition not reachable; document {} waits", document.documentId());
                break;
            } catch (OcrClient.Failed e) {
                LOG.warn("Text of document {} not recognized: {}", document.documentId(), e.code());
                texts.failed(document.documentId(), DocumentTextStatus.OCR_PENDING, "OCR_" + e.code(),
                        MAX_ATTEMPTS, clock.instant());
            } catch (RuntimeException e) {
                LOG.warn("Text of document {} not recognized", document.documentId(), e);
                texts.failed(document.documentId(), DocumentTextStatus.OCR_PENDING, "ERROR", MAX_ATTEMPTS,
                        clock.instant());
            }
        }
        tellAboutOcr(unreachable);
        return recognized;
    }

    /** Administrators learn about a text recognition that has not answered for an hour (decision 597). */
    private void tellAboutOcr(boolean unreachable) {
        Instant since = ocrUnreachableSince.get();
        if (!unreachable) {
            problems.solve(OperatingProblem.TEXT_RECOGNITION);
        } else if (since != null && since.isBefore(clock.instant().minus(TOLERATED))) {
            problems.report(OperatingProblem.TEXT_RECOGNITION, 0, null);
        }
    }

    /**
     * Reads the text layers of the waiting documents of the bound organization (at most {@link #BATCH}); creates the
     * rows missing first. Returns the number of documents processed.
     */
    int processPending() {
        texts.createMissing();
        List<Pending> pending = texts.next(DocumentTextStatus.PENDING, BATCH);
        for (Pending document : pending) {
            process(document);
        }
        return pending.size();
    }

    private void process(Pending document) {
        try {
            byte[] content = read(document.storageKey());
            if ("application/pdf".equals(document.mimeType())) {
                TextLayerReader.Result result = TextLayerReader.read(content);
                if (result.enough() || !ocrAvailable) {
                    texts.done(document.documentId(), result.text().isBlank() ? null : Source.TEXT_LAYER,
                            result.text(), result.pages(), clock.instant());
                } else {
                    texts.awaitOcr(document.documentId(), result.text(), result.pages());
                }
            } else if (ocrAvailable) {
                texts.awaitOcr(document.documentId(), null, 1);
            } else {
                // An image without text recognition: nothing to read (decision 448, desktop app).
                texts.done(document.documentId(), null, null, 1, clock.instant());
            }
        } catch (TextLayerReader.Unreadable e) {
            LOG.warn("Text of document {} not readable: {}", document.documentId(), e.code());
            texts.failed(document.documentId(), DocumentTextStatus.PENDING, e.code(), 1, clock.instant());
        } catch (OutOfMemoryError _) {
            // Never tried again: it would stop the texts of all other documents each time.
            LOG.error("Text of document {} needs too much memory", document.documentId());
            texts.failed(document.documentId(), DocumentTextStatus.PENDING, "ERROR", MAX_ATTEMPTS, clock.instant());
        } catch (RuntimeException e) {
            LOG.warn("Text of document {} not read", document.documentId(), e);
            texts.failed(document.documentId(), DocumentTextStatus.PENDING, "ERROR", MAX_ATTEMPTS, clock.instant());
        }
    }

    private byte[] read(String storageKey) {
        try (InputStream in = storage.get(storageKey)) {
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The text of a document the user may see (same rule as the document itself). */
    Text text(long documentId, boolean maySeeContactDocuments) {
        Document document = documents.find(documentId).orElseThrow(DocumentTextService::notFound);
        if (document.target().isContact() && !maySeeContactDocuments) {
            throw notFound();
        }
        return texts.find(documentId).orElse(new Text(DocumentTextStatus.PENDING, null, null, null, null, null));
    }

    /** "Try again" for a document whose text could not be read. */
    void retry(long documentId, boolean maySeeContactDocuments) {
        text(documentId, maySeeContactDocuments);
        if (!texts.retry(documentId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
    }

    Progress progress() {
        return texts.progress();
    }

    /** The row of a new document (called when it is stored). */
    void created(long documentId, DocumentCategory category, FileType type) {
        texts.create(documentId, DocumentTextStatus.initial(category, type));
    }

    Optional<Text> find(long documentId) {
        return texts.find(documentId);
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
