#!/bin/sh
# Runs once when the database volume of a self-hosted installation is initialized (requirement 081).
# The same roles as infra/postgres/init for development, but with the passwords from .env (setup.sh):
#   - app_rw: group role with the table privileges (granted by Liquibase);
#   - ot_app: the login of the application, subject to row-level security (ADR-002);
#   - keycloak: owner of the separate database keycloak;
#   - ot_owner: owner of the schema, runs the migrations without superuser rights (requirement 188, ADR-061).
# The superuser (POSTGRES_USER) stays inside the database and backup containers.
# psql variables quote the passwords (:'name'), so no password is part of the SQL text.
set -eu

: "${OT_APP_PASSWORD:?OT_APP_PASSWORD is missing}"
: "${KEYCLOAK_DB_PASSWORD:?KEYCLOAK_DB_PASSWORD is missing}"
: "${OT_OWNER_PASSWORD:?OT_OWNER_PASSWORD is missing}"

psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" \
    -v app_password="$OT_APP_PASSWORD" -v keycloak_password="$KEYCLOAK_DB_PASSWORD" <<'SQL'
CREATE ROLE app_rw NOLOGIN;
CREATE ROLE ot_app LOGIN NOSUPERUSER NOBYPASSRLS IN ROLE app_rw PASSWORD :'app_password';
CREATE ROLE keycloak LOGIN NOSUPERUSER NOBYPASSRLS PASSWORD :'keycloak_password';
CREATE DATABASE keycloak OWNER keycloak;
SQL
/usr/local/lib/ot-backup/ot-owner-role
