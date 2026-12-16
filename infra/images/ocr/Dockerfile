# Text recognition of the self-hosting package (requirement 168, ADR-051): OCRmyPDF and Tesseract (German, English,
# page orientation) behind a small HTTP server (server.py). It keeps nothing: files exist only during a request.
#   docker build -f infra/images/ocr/Dockerfile .

FROM debian:trixie-slim
ARG APP_VERSION=0.0.0-dev
LABEL org.opencontainers.image.title="opentenancy-ocr" \
      org.opencontainers.image.version="${APP_VERSION}" \
      org.opencontainers.image.licenses="AGPL-3.0-only" \
      org.opencontainers.image.source="https://github.com/fabberner/OpenTenancy"
# Security fixes of Debian that are newer than the base image (requirement 089).
RUN apt-get update \
    && apt-get upgrade -y \
    && apt-get install -y --no-install-recommends ocrmypdf tesseract-ocr tesseract-ocr-deu tesseract-ocr-eng \
        tesseract-ocr-osd python3 \
    && rm -rf /var/lib/apt/lists/* /usr/share/doc/*/changelog* \
    && useradd --system --uid 10001 --home-dir /nonexistent --shell /usr/sbin/nologin ocr
COPY LICENSE THIRD-PARTY-NOTICES.md /licenses/
COPY infra/images/ocr/server.py /opt/ocr/server.py
# Two threads per page and one request at a time keep a small machine (e.g. a NAS) responsive.
ENV PORT=8090 OCR_JOBS=2 OMP_THREAD_LIMIT=2 PYTHONDONTWRITEBYTECODE=1 PYTHONUNBUFFERED=1
USER 10001
EXPOSE 8090
HEALTHCHECK --interval=30s --timeout=5s --start-period=10s --retries=3 \
    CMD ["python3", "-c", "import sys, urllib.request; sys.exit(0 if urllib.request.urlopen('http://127.0.0.1:8090/health', timeout=4).status == 200 else 1)"]
ENTRYPOINT ["python3", "/opt/ocr/server.py"]
