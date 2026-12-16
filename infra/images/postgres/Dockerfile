# Database image of the self-hosting package (requirement 080, ADR-036): PostgreSQL 19 with pgBackRest (continuous
# backups, requirement 082), rclone (document copy) and supercronic (the backup schedule). The backup scripts and
# the schedule are in bin/ (requirement 082); the init script creates the roles (requirement 081). The binaries of
# the previous major version upgrade an existing cluster on start (ot-upgrade, requirement 102).
#   docker build -f infra/images/postgres/Dockerfile .
#   (PG_MAJOR=18 PG_UPGRADE_FROM= builds the previous image, used by the upgrade test)

ARG PG_MAJOR=19
FROM postgres:${PG_MAJOR}
ARG PG_UPGRADE_FROM=18
ARG APP_VERSION=0.0.0-dev
ARG TARGETARCH
ARG SUPERCRONIC_VERSION=v0.2.51
LABEL org.opencontainers.image.title="opentenancy-postgres" \
      org.opencontainers.image.version="${APP_VERSION}" \
      org.opencontainers.image.licenses="AGPL-3.0-only" \
      org.opencontainers.image.source="https://github.com/fabberner/OpenTenancy"
# Security fixes of Debian that are newer than the base image (requirement 089).
RUN apt-get update \
    && apt-get upgrade -y \
    && apt-get install -y --no-install-recommends pgbackrest rclone ca-certificates curl jq \
    && rm -rf /var/lib/apt/lists/*
# The server of the previous major version for pg_upgrade; its packages are in the repository component of that
# version.
RUN set -eu; \
    if [ -n "${PG_UPGRADE_FROM}" ] && [ "${PG_UPGRADE_FROM}" != "${PG_MAJOR}" ]; then \
      sed -i "s/\$/ ${PG_UPGRADE_FROM}/" /etc/apt/sources.list.d/pgdg.list; \
      apt-get update; \
      apt-get install -y --no-install-recommends "postgresql-${PG_UPGRADE_FROM}"; \
      rm -rf /var/lib/apt/lists/* "/usr/share/postgresql/${PG_UPGRADE_FROM}/man" /usr/share/doc/*; \
    fi
# supercronic: checksums of the release assets, verified before installing.
RUN set -eu; \
    case "${TARGETARCH}" in \
      amd64) sha=cc232108374e8e2b537045f2d5eaa1229f619db314c3ba6a14d38b35dc0aa123 ;; \
      arm64) sha=4ae22576a78223d8ccdf5f3b3660a5cbb5288416bf0ca96afc4a36d195932b94 ;; \
      *) echo "unsupported architecture ${TARGETARCH}" >&2; exit 1 ;; \
    esac; \
    curl -fsSLo /usr/local/bin/supercronic \
      "https://github.com/aptible/supercronic/releases/download/${SUPERCRONIC_VERSION}/supercronic-linux-${TARGETARCH}"; \
    echo "${sha}  /usr/local/bin/supercronic" | sha256sum -c -; \
    chmod 0755 /usr/local/bin/supercronic
COPY LICENSE THIRD-PARTY-NOTICES.md /licenses/
# Roles and the Keycloak database on the first start (requirement 081).
COPY --chmod=0755 infra/images/postgres/initdb/ /docker-entrypoint-initdb.d/
# Backup jobs and the entrypoint (requirement 082): OT_ROLE=db runs PostgreSQL with WAL archiving, OT_ROLE=backup
# the job schedule.
COPY --chmod=0755 infra/images/postgres/bin/ /usr/local/lib/ot-backup/
COPY infra/postgres/owner-role.sql /usr/local/lib/ot-backup/owner-role.sql
RUN ln -s /usr/local/lib/ot-backup/ot-entrypoint /usr/local/bin/ot-entrypoint \
    && ln -s /usr/local/lib/ot-backup/ot-backup /usr/local/bin/ot-backup \
    && ln -s /usr/local/lib/ot-backup/ot-upgrade /usr/local/bin/ot-upgrade \
    && ln -s /usr/local/lib/ot-backup/ot-owner-role /usr/local/bin/ot-owner-role \
    && mkdir -p /var/lib/ot-backup /backup-status \
    && chown postgres:postgres /var/lib/ot-backup /backup-status
ENTRYPOINT ["ot-entrypoint"]
CMD ["postgres"]
