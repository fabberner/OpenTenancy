# Text recognition (OCR) service

The container `ocr` of OpenTenancy (requirement 168, ADR-051): OCRmyPDF with Tesseract (German and English) behind a
small HTTP server. The backend sends scans and photos of letters one at a time and stores only the text; the service
keeps nothing.

- `POST /ocr?maxPages=100` with the file as body and its `Content-Type` (`application/pdf`, `image/jpeg`,
  `image/png`, `image/webp`) → `{"text": "...", "pages": n}`; errors `{"code": ...}` with 413 (too large), 415
  (type), 422 (`BAD_INPUT`, `ENCRYPTED`, `FAILED`), 504 (`TIMEOUT`).
- `GET /health` → 200 when OCRmyPDF and Tesseract are installed.
- Settings (environment): `OCR_LANGUAGES` (`deu+eng`), `OCR_MAX_PAGES` (100), `OCR_MAX_BYTES` (20 MB),
  `OCR_TIMEOUT_SECONDS` (600), `OCR_JOBS` (2), `OMP_THREAD_LIMIT` (2).
- Logs name only method and status, never file names or content (GDPR).

Build: `docker build -f infra/images/ocr/Dockerfile -t opentenancy-ocr:local .` (from the repository root).
