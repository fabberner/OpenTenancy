# Frontend image. Build context is the repository root, because the API client is generated
# from backend/openapi.yaml (ADR-012):
#   docker build -f frontend/Dockerfile .
# The Angular build runs once on the build machine's platform; the browser bundle does not depend on the
# architecture, so only the nginx runtime layer differs between amd64 and arm64 (requirement 080, ADR-036).

FROM --platform=$BUILDPLATFORM node:26-alpine AS build
WORKDIR /repo/frontend
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY backend/openapi.yaml /repo/backend/openapi.yaml
COPY frontend/ ./
RUN npm run build

FROM nginxinc/nginx-unprivileged:1.31-alpine
# Security fixes of the Alpine packages that are newer than the base image (requirement 089); then unprivileged again.
USER root
RUN apk upgrade --no-cache
ARG APP_VERSION=0.0.0-dev
LABEL org.opencontainers.image.title="opentenancy-frontend" \
      org.opencontainers.image.version="${APP_VERSION}" \
      org.opencontainers.image.licenses="AGPL-3.0-only" \
      org.opencontainers.image.source="https://github.com/fabberner/OpenTenancy"
COPY LICENSE THIRD-PARTY-NOTICES.md /licenses/
COPY frontend/nginx/default.conf.template /etc/nginx/templates/default.conf.template
COPY --from=build /repo/frontend/dist/opentenancy/browser/ /usr/share/nginx/html/
ENV OIDC_AUTHORITY=http://localhost:8180/realms/opentenancy \
    BACKEND_URL=http://backend:8080 \
    APP_VERSION=${APP_VERSION}
# The base image runs as the unprivileged user nginx (101); stated explicitly for the image scanners (requirement 089).
USER 101
EXPOSE 8080
HEALTHCHECK --interval=10s --timeout=5s --retries=5 CMD ["wget", "-q", "--spider", "http://127.0.0.1:8080/config.json"]
