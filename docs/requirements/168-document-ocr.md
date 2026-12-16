# Feature: Text recognition (OCR) for scans and photos

- **Phase:** 30 – Document full text, text recognition and export to Paperless-ngx, item 3
- **Status:** Done (2026-12-05, phase 30), approved 2026-12-05 (decisions 446–448)

## Goal
Scanned letters and photographed invoices become searchable like digital PDFs. Text recognition is heavy, so it runs in a separate container that can be switched off on weak hardware without affecting anything else.

## Users and roles
- Nobody starts it by hand: every new document that needs it is recognized in the background.
- Users who may change the document (`MASTER_DATA_WRITE`) see "Try again" on a failed document.
- Operators switch it on or off in the self-hosting package (`OCR_ENABLED`).

## Flow (main scenario)
1. Requirement 167 marks a PDF without text layer or an image (JPEG, PNG, WebP) as `OCR_PENDING`.
2. The job `document-ocr` (every minute, ShedLock, one document per run and installation, so a small machine is never flooded) takes the oldest `OCR_PENDING` row, sets `OCR_RUNNING`, sends the file to the OCR service and stores the text with source `OCR` and status `DONE`.
3. The OCR service (container `ocr`, image `opentenancy-ocr`) runs OCRmyPDF with Tesseract (languages `deu+eng`, page rotation and deskew) and returns only the recognized text (sidecar) and the page count. It keeps nothing: files exist only in a temporary directory during the request. The original in OpenTenancy stays unchanged (decision 442).
4. The document shows "Recognizing text …" while pending or running; afterwards "Recognized text" (requirement 167).
5. **Failure** (timeout 10 minutes, service error, unreadable file): up to 3 attempts, then `FAILED`; the document shows "Text not recognized" and "Try again" (sets `OCR_PENDING`, attempts 0). No notification (decision 447).

## Edge cases and error cases
- **OCR switched off / not configured** (`app.ocr.url` empty; desktop app, decision 448): rows stay `DONE` with the text layer result; nothing waits; the organization settings say "Text recognition is not available in this installation".
- **Service temporarily down:** the row goes back to `OCR_PENDING` without counting an attempt; the job tries again in the next run; a hint in the organization settings shows "Text recognition not reachable since …".
- **Backend restarted during recognition:** rows `OCR_RUNNING` older than 15 minutes return to `OCR_PENDING`.
- **More than 100 pages:** only the first 100 pages are recognized (decision 440); the panel says so.
- **Image too small or no text found:** `DONE` with empty text; the panel says "No text found".
- **Security:** the service is only on the internal network, accepts at most 20 MB (the upload limit), PDF and image types only, runs as non-root with a read-only file system except its temporary directory, no network access from it needed.

## Performance (to be measured on the NAS)
Expectation on the NAS (AMD Ryzen R1600, 2 cores/4 threads): about 3–8 seconds per A4 page at 300 dpi; a 10-page scan about a minute. The PR reports the measured numbers for a 1-page and a 10-page scan and the memory peak; the container gets a memory limit (1 GB) and `OMP_THREAD_LIMIT=2` so the application stays responsive.

## Data
`document_text` (requirement 167): states `OCR_PENDING`, `OCR_RUNNING`; `source = OCR`.

## Acceptance criteria
- [x] Image of a letter with known text: the text is recognized (integration test against the real OCR image in Testcontainers, tagged so it runs in the Docker job; a fake OCR server in the regular tests).
- [x] Service down: no attempt counted, row back to `OCR_PENDING` (integration test with the fake).
- [x] Three failures → `FAILED`; "Try again" resets (integration test, Vitest).
- [x] Without OCR configuration a scan stays `DONE` with empty text and nothing waits (integration test).
- [x] Self-hosting: `OCR_ENABLED=false` starts no `ocr` container; install test runs with OCR on.
- [x] E2E against the Docker stack: upload a scanned PDF, the search finds a word of it after recognition.
- [x] Measured times on the NAS in the PR.

## User documentation
- **Help:** "Documents" (what is recognized, how long it takes, "Try again"), "Search"; operating help/self-hosting README: `OCR_ENABLED`, hardware notes.
- **Screenshots:** document with "Recognizing text …" is not stable – only the finished panel (requirement 167).
- **What's new:** part of "Search in the text of documents".
- **Website:** feature list entry (text recognition for scans).

## Not included
Searchable PDF output stored in OpenTenancy (the original is kept, decision 442); languages beyond German and English; handwriting.

## Implementation plan
1. **Image** `infra/images/ocr/`: Debian slim, `ocrmypdf`, `tesseract-ocr-deu`, `-eng`, `-osd`, a small Python HTTP server (`POST /ocr`, `GET /health`) using OCRmyPDF with `--sidecar`, `--skip-text`/`--force-ocr` as needed, `--rotate-pages --deskew`, page limit; licenses in `/licenses`.
2. **Compose:** `infra/docker-compose.yml` service `ocr` (dev stack and profile `app`); self-hosting `compose.yml` with profile switched by `OCR_ENABLED` (setup/update scripts), `.env.example`; CI and release build the image (`opentenancy-ocr`, multi-arch); license check of the image's packages.
3. **Backend:** `OcrClient` (`RestClient`, timeout 10 minutes), `DocumentOcrJob`, settings `app.ocr.url`; organization settings status endpoint extended (pending, running, failed, available).
4. **Frontend:** status chip, "Try again", settings hint.
5. **Desktop:** no `app.ocr.url` (decision 448); documented.
6. **Tests and NAS measurement** as above.

## Implementation notes
- **Measured on the NAS** (Synology, AMD Ryzen R1600, 2 cores/4 threads, amd64 image, standalone test container, 300 dpi): photo of a one-page letter (PNG) 2.3 s, one-page scan (PDF) 6.5 s, ten-page scan 27.7 s; peak memory 340 MB, about 2 cores busy. The expectation of 3–8 s per page holds; multi-page scans are faster per page (about 2.8 s).
- **Switch:** instead of one `OCR_ENABLED` the self-hosting `.env` has `COMPOSE_PROFILES='ocr'` (starts the container `ocr`, profile `ocr`) and `APP_OCR_URL='http://ocr:8090'` (tells the backend). Docker Compose reads `COMPOSE_PROFILES` from `.env` itself, so a manual `docker compose up -d` behaves like the scripts; `setup.sh` writes both, `update.sh` adds them to an older `.env` (on by default, decision 446). Switching off: both `''`.
- **Job:** `DocumentOcrJob` every minute (cron `app.document-ocr.cron`), separate lock from the text layer job; one document at a time, as many as fit into 50 seconds per run; a document that fails waits for the next run (no three attempts in one run). Container down (connection error, 502/503): the document waits again without counting, the organization settings show "has not answered since …". Recognition still `OCR_RUNNING` after 15 minutes waits again.
- **OCR switched off later:** documents still waiting keep what their text layer had (`DONE`).
- **Image:** Debian trixie slim with the distribution's OCRmyPDF and Tesseract (`deu`, `eng`, `osd`), Python standard library server, non-root, read-only file system with `/tmp` as tmpfs, licences in `/licenses`. OCRmyPDF runs with `--force-ocr --rotate-pages --deskew --pages 1-100 --sidecar`, images go to Tesseract directly.
- **Tests:** `DocumentOcrIntegrationTest` against a stand-in HTTP server; the real container is used by the E2E test "a photo of a letter is found by its text after recognition" (local Compose stack and the Docker stack of CI). No Testcontainers test of the real image: the E2E covers it without a second build.
- **CI and release:** the image `opentenancy-ocr` is built in "Docker · images", saved with the stack images, licence-checked and scanned; `release.yml` builds and tags it with the others; install, backup and update tests build it.
