-- The owner role of the schema (requirement 188, decision 547, ADR-061): Liquibase runs as ot_owner instead of the
-- superuser, so the backend holds no superuser password. ot_owner is no superuser (no COPY ... TO PROGRAM, no file
-- access, no ALTER SYSTEM, only trusted extensions) but bypasses row-level security like the superuser before, so
-- migrations, audit triggers and the SECURITY DEFINER functions work unchanged. The application role ot_app stays
-- subject to row-level security.
--
-- Idempotent; run as superuser with the password as psql variable: psql -v owner_password=... -f owner-role.sql.
-- Used by the init scripts (development, tests, database image), update.sh (existing installations) and restore.sh
-- (a backup from before the switch).
\set ON_ERROR_STOP on

SELECT format('CREATE ROLE ot_owner LOGIN NOSUPERUSER BYPASSRLS NOCREATEDB NOCREATEROLE PASSWORD %L',
              :'owner_password')
WHERE NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'ot_owner') \gexec
ALTER ROLE ot_owner LOGIN NOSUPERUSER BYPASSRLS NOCREATEDB NOCREATEROLE PASSWORD :'owner_password';
SELECT format('GRANT CONNECT, CREATE, TEMPORARY ON DATABASE %I TO ot_owner', current_database()) \gexec
ALTER SCHEMA public OWNER TO ot_owner;

-- Objects of the schema that belong to another role (the superuser of older installations); objects of extensions
-- stay with the extension.
CREATE TEMPORARY VIEW ot_foreign_objects AS
SELECT d.objid FROM pg_depend d WHERE d.deptype = 'e';

SELECT format('ALTER %s %I.%I OWNER TO ot_owner',
              CASE c.relkind WHEN 'v' THEN 'VIEW' WHEN 'm' THEN 'MATERIALIZED VIEW' ELSE 'TABLE' END,
              n.nspname, c.relname)
FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace
WHERE n.nspname = 'public' AND c.relkind IN ('r', 'p', 'v', 'm')
  AND c.relowner <> 'ot_owner'::regrole AND c.oid NOT IN (SELECT objid FROM ot_foreign_objects) \gexec

-- Sequences of a column change with their table; the others here.
SELECT format('ALTER SEQUENCE %I.%I OWNER TO ot_owner', n.nspname, c.relname)
FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace
WHERE n.nspname = 'public' AND c.relkind = 'S' AND c.relowner <> 'ot_owner'::regrole
  AND c.oid NOT IN (SELECT objid FROM ot_foreign_objects)
  AND NOT EXISTS (SELECT FROM pg_depend d WHERE d.classid = 'pg_class'::regclass AND d.objid = c.oid
                  AND d.deptype IN ('a', 'i')) \gexec

SELECT format('ALTER %s %s OWNER TO ot_owner',
              CASE p.prokind WHEN 'p' THEN 'PROCEDURE' WHEN 'a' THEN 'AGGREGATE' ELSE 'FUNCTION' END,
              p.oid::regprocedure)
FROM pg_proc p
WHERE p.pronamespace = 'public'::regnamespace AND p.proowner <> 'ot_owner'::regrole
  AND p.oid NOT IN (SELECT objid FROM ot_foreign_objects) \gexec

SELECT format('ALTER %s %s OWNER TO ot_owner', CASE t.typtype WHEN 'd' THEN 'DOMAIN' ELSE 'TYPE' END,
              t.oid::regtype)
FROM pg_type t
WHERE t.typnamespace = 'public'::regnamespace AND t.typowner <> 'ot_owner'::regrole
  AND t.typtype IN ('e', 'd', 'r')
  AND t.oid NOT IN (SELECT objid FROM ot_foreign_objects) \gexec

SELECT format('ALTER TEXT SEARCH DICTIONARY %s OWNER TO ot_owner', d.oid::regdictionary)
FROM pg_ts_dict d
WHERE d.dictnamespace = 'public'::regnamespace AND d.dictowner <> 'ot_owner'::regrole
  AND d.oid NOT IN (SELECT objid FROM ot_foreign_objects) \gexec

SELECT format('ALTER TEXT SEARCH CONFIGURATION %s OWNER TO ot_owner', c.oid::regconfig)
FROM pg_ts_config c
WHERE c.cfgnamespace = 'public'::regnamespace AND c.cfgowner <> 'ot_owner'::regrole
  AND c.oid NOT IN (SELECT objid FROM ot_foreign_objects) \gexec

-- Tables and sequences ot_owner creates are granted to the application roles (as changeset 0001 did for the
-- superuser).
SELECT 'ALTER DEFAULT PRIVILEGES FOR ROLE ot_owner IN SCHEMA public '
       || 'GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO app_rw'
WHERE EXISTS (SELECT FROM pg_roles WHERE rolname = 'app_rw') \gexec
SELECT 'ALTER DEFAULT PRIVILEGES FOR ROLE ot_owner IN SCHEMA public GRANT USAGE, SELECT ON SEQUENCES TO app_rw'
WHERE EXISTS (SELECT FROM pg_roles WHERE rolname = 'app_rw') \gexec

DROP VIEW ot_foreign_objects;
