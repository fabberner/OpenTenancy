# Feature: Replace Liquibase 5

- **Phase:** 17 – Distribution, item 1
- **Status:** Done (2026-11-30)

## Goal
- **Today:** the application uses Liquibase 5.0.4, which comes with Spring Boot 4.1. Since version 5, Liquibase is under the **Functional Source License 1.1** (source-available, with a non-compete clause). It cannot be part of an AGPL-3.0 distribution (security analysis, section 4; decision 258). The license check allows it by name only until the publication.
- **Afterwards:** the database migrations run with a tool under an AGPL-compatible license. All 107 changesets, the demo data, the jOOQ code generation and existing installations (the NAS) keep working without manual steps.

## Options
| | Liquibase 4.33 (last Apache-2.0 version) | Flyway Community (Apache 2.0) |
|---|---|---|
| Changesets | unchanged (XML, ADR-021) | 107 XML files converted to SQL (`V0001__…sql`) |
| Existing databases | same table `databasechangelog`, nothing to do | baseline of existing databases; a one-time switch in `update.sh` |
| Spring Boot 4 | auto-configuration is written for Liquibase 5; the API of 4.33 is compatible as far as Spring Boot uses it, to be proven by the tests | supported auto-configuration |
| `customChange` (changeset 0061) | unchanged | rewritten as Java migration |
| Rollback blocks | kept | Flyway Community has no rollback; restore is the rollback anyway (ADR-031) |
| Future | no more updates for 4.x (security fixes only for a while) | maintained |

**Recommendation (Q-L1):** Liquibase 4.33 now: it changes the least, keeps the reviewed changesets and needs nothing on existing installations. If Spring Boot or a later Liquibase 4 release stops working, Flyway follows as its own item with the conversion.

## Users and roles
Nobody notices the change; operators of installations see no new step.

## Flow
1. Pin `org.liquibase:liquibase-core` to 4.33.x in `build.gradle.kts` (application and jOOQ code generation).
2. Adjust the Spring Boot integration if needed (property names, `LiquibaseAutoConfiguration` with 4.x).
3. Remove the exception for Liquibase from the license allow list. The license check then proves that nothing under FSL remains.
4. Check an existing database: a database migrated with Liquibase 5 (the Docker stack, a copy of the NAS schema) starts with 4.33 without changes and without new checksums.
5. Note the version pin in ADR-021 and in the security analysis (section 4 → done).

## Edge cases and error cases
- **Checksums:** Liquibase 5 and 4 compute the same checksums for XML changesets. If a difference shows up in the test, `validCheckSum` entries are added; existing databases are never changed by hand.
- **New changesets** keep using only features that 4.33 has (no Liquibase-5-only change types).

## Data
No change of the schema; the `databasechangelog` table stays.

## Acceptance criteria
- [ ] The backend and the jOOQ code generation run with Liquibase 4.33; all unit and integration tests pass.
- [ ] A database created with Liquibase 5 (Docker stack) starts with the new version, runs no changeset again and reports no checksum error.
- [ ] `checkLicenses` passes without an exception for Liquibase; the license report lists Apache-2.0.
- [ ] A fresh database built from the changelog has the same schema as before (schema dump compared).

## User documentation
None (label `no-docs`); developer docs and ADR-021 note the pin.

## Not included
The conversion to Flyway (only if Liquibase 4 stops working).

## Open questions
Q-L1, see `phase-17.md` (answered as recommended, decision 285).

## Implementation notes (2026-11-30)
- `liquibase-core` is pinned with `strictly("4.33.0")` in the version catalog for the application and the jOOQ code generator; Spring Boot 4.1.2 works with it without changes.
- **Existing database:** the Docker stack (migrated with 5.0.4, 108 changesets, checksums `9:`) started with 4.33.0. Nothing ran again, there was no checksum error, and `databasechangelog` was unchanged.
- **Fresh database:** built with 4.33.0 from the changelog, its `pg_dump --schema-only` is identical to that of the database built with 5.0.4 (6,996 lines, no difference).
- **Contexts variable (deviation):** Liquibase 4 warns about unknown `LIQUIBASE_*` environment variables, so the variable is now `MIGRATION_CONTEXTS`. `LIQUIBASE_CONTEXTS` still works as fallback, so installations updated before their compose file changes keep running.
- The license allow list has no exception any more; `checkLicenses` passes.
