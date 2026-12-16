#!/bin/sh
# Runs once when the PostgreSQL volume is initialized (local development and integration tests): the owner role of the
# schema, which runs the migrations (requirement 188, ADR-061). Self-hosted installations use the same SQL with their
# own password (infra/images/postgres).
set -eu
psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" \
    -v owner_password=ot_owner_dev_only -f /ot/owner-role.sql
