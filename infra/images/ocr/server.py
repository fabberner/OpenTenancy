"""Text recognition service of OpenTenancy (requirement 168, ADR-051).

POST /ocr with the file as body and its Content-Type (application/pdf, image/jpeg, image/png, image/webp) returns
{"text": "...", "pages": n}. Files only exist in a temporary directory during the request; nothing is kept and
nothing of the content is logged. GET /health answers when Tesseract and OCRmyPDF are usable.
"""
import json
import os
import shutil
import subprocess
import sys
import tempfile
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, urlparse

MAX_BYTES = int(os.environ.get("OCR_MAX_BYTES", str(20 * 1024 * 1024)))
MAX_PAGES = int(os.environ.get("OCR_MAX_PAGES", "100"))
TIMEOUT_SECONDS = int(os.environ.get("OCR_TIMEOUT_SECONDS", "600"))
LANGUAGES = os.environ.get("OCR_LANGUAGES", "deu+eng")
JOBS = os.environ.get("OCR_JOBS", "2")
SUFFIXES = {
    "application/pdf": ".pdf",
    "image/jpeg": ".jpg",
    "image/png": ".png",
    "image/webp": ".webp",
}


class Problem(Exception):
    def __init__(self, status, code):
        super().__init__(code)
        self.status = status
        self.code = code


def recognize(content, content_type, max_pages):
    suffix = SUFFIXES.get(content_type)
    if suffix is None:
        raise Problem(415, "UNSUPPORTED_TYPE")
    with tempfile.TemporaryDirectory(prefix="ocr-") as work:
        source = os.path.join(work, "in" + suffix)
        with open(source, "wb") as f:
            f.write(content)
        if suffix == ".pdf":
            return recognize_pdf(work, source, max_pages)
        return recognize_image(source)


def recognize_pdf(work, source, max_pages):
    sidecar = os.path.join(work, "text.txt")
    command = [
        "ocrmypdf", "--force-ocr", "--rotate-pages", "--deskew", "--language", LANGUAGES,
        "--jobs", JOBS, "--output-type", "pdf", "--optimize", "0", "--quiet",
        "--pages", f"1-{max_pages}", "--sidecar", sidecar, source, os.path.join(work, "out.pdf"),
    ]
    run(command)
    with open(sidecar, encoding="utf-8", errors="replace") as f:
        text = f.read()
    # OCRmyPDF separates pages with a form feed.
    pages = text.count("\f") or (1 if text.strip() else 0)
    return {"text": text.replace("\f", "\n\n").strip(), "pages": pages}


def recognize_image(source):
    result = run(["tesseract", source, "stdout", "-l", LANGUAGES, "--psm", "1"])
    text = result.stdout.decode("utf-8", errors="replace").strip()
    return {"text": text, "pages": 1}


def run(command):
    try:
        result = subprocess.run(command, capture_output=True, timeout=TIMEOUT_SECONDS, check=False)
    except subprocess.TimeoutExpired as e:
        raise Problem(504, "TIMEOUT") from e
    if result.returncode != 0:
        # Exit codes of OCRmyPDF: 2 bad input, 6 already has text (not with --force-ocr), 8 encrypted.
        code = {2: "BAD_INPUT", 8: "ENCRYPTED"}.get(result.returncode, "FAILED")
        print(f"ocr: {command[0]} exited with {result.returncode}", file=sys.stderr, flush=True)
        raise Problem(422, code)
    return result


class Handler(BaseHTTPRequestHandler):
    server_version = "opentenancy-ocr"

    def log_message(self, format, *args):
        # Only method and status; never content or file names.
        status = args[1] if len(args) > 1 else ""
        sys.stderr.write("ocr: %s %s\n" % (self.command, status))

    def do_GET(self):
        if urlparse(self.path).path != "/health":
            return self.answer(404, {"code": "NOT_FOUND"})
        ok = shutil.which("ocrmypdf") is not None and shutil.which("tesseract") is not None
        return self.answer(200 if ok else 503, {"status": "ok" if ok else "missing", "languages": LANGUAGES})

    def do_POST(self):
        url = urlparse(self.path)
        if url.path != "/ocr":
            return self.answer(404, {"code": "NOT_FOUND"})
        length = int(self.headers.get("Content-Length") or 0)
        if length <= 0:
            return self.answer(400, {"code": "EMPTY"})
        if length > MAX_BYTES:
            return self.answer(413, {"code": "TOO_LARGE"})
        content = self.rfile.read(length)
        content_type = (self.headers.get("Content-Type") or "").split(";")[0].strip().lower()
        try:
            pages = int(parse_qs(url.query).get("maxPages", [str(MAX_PAGES)])[0])
        except ValueError:
            pages = MAX_PAGES
        try:
            return self.answer(200, recognize(content, content_type, max(1, min(pages, MAX_PAGES))))
        except Problem as p:
            return self.answer(p.status, {"code": p.code})

    def answer(self, status, body):
        data = json.dumps(body, ensure_ascii=False).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)


if __name__ == "__main__":
    port = int(os.environ.get("PORT", "8090"))
    print(f"ocr: listening on {port} ({LANGUAGES})", file=sys.stderr, flush=True)
    # Plain HTTP on the internal Docker network only (no published port when self-hosted, 127.0.0.1 in development);
    # it takes files from the backend only.
    ThreadingHTTPServer(("0.0.0.0", port), Handler).serve_forever()  # NOSONAR python:S5332
