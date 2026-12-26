# Installer image of the self-hosting package (requirement 080, ADR-036): hands the files of infra/self-hosting/ to
# the customer, so the registry is the only distribution channel:
#   docker run --rm -v "$PWD:/out" ghcr.io/fabberner/opentenancy-installer:<version>
#   docker build -f infra/images/installer/Dockerfile .

FROM busybox:1.38
ARG APP_VERSION=0.0.0-dev
LABEL org.opencontainers.image.title="opentenancy-installer" \
      org.opencontainers.image.version="${APP_VERSION}" \
      org.opencontainers.image.licenses="AGPL-3.0-only" \
      org.opencontainers.image.source="https://github.com/fabberner/OpenTenancy"
COPY LICENSE THIRD-PARTY-NOTICES.md /licenses/
COPY infra/self-hosting/ /package/
COPY LICENSE THIRD-PARTY-NOTICES.md /package/
RUN echo "${APP_VERSION}" > /package/VERSION
# Copies the package into /out without overwriting an existing .env, and gives the files to the owner of the folder:
# the container runs as root, and root-owned files would block setup.sh and update.sh on Linux (requirement 084).
# Without --chmod: Synology DSM 7.4 builds without BuildKit (the update test builds this image there).
COPY infra/images/installer/install.sh /install.sh
RUN chmod 0755 /install.sh
ENTRYPOINT ["/install.sh"]
