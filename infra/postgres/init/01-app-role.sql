-- Runs once when the PostgreSQL volume is initialized (local development and integration tests).
-- Creates the login role the application connects with (ADR-002): not superuser, no BYPASSRLS,
-- member of the group role app_rw, which receives the table privileges from Liquibase.
-- In other environments these roles are created by the operator with a real password.
DO $$
BEGIN
    IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'app_rw') THEN
        CREATE ROLE app_rw NOLOGIN;
    END IF;
    IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'ot_app') THEN
        CREATE ROLE ot_app LOGIN PASSWORD 'ot_app_dev_only' NOSUPERUSER NOBYPASSRLS IN ROLE app_rw;
    END IF;
END
$$;
