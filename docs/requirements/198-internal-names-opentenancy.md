# Feature: Internal names follow OpenTenancy

- **Status:** Approved (2026-12-11); done
- **Superseded in part:** the GitHub organization `opentenancy`: the repository is `fabberner/OpenTenancy` (requirement 201, decision 578).

## Goal
- **Today:** ADR-042 renamed only what users see; Java packages, database, realm, variables and the `pm` prefix kept the old name "Property Manager".
- **Afterwards (decision 572):** with the domain `opentenancy.org` registered and only test installations in use, every internal name follows the product name, before the publication makes a change expensive.

## Names
| Before | After |
|---|---|
| Java package `de.propertymanagement`, `PropertyManagementApplication`, Gradle project `property-management-backend` | `org.opentenancy`, `OpenTenancyApplication`, `opentenancy-backend` |
| database `propertymanagement`, realm `property-management`, login theme and Compose project `propertymanager` | `opentenancy` |
| abbreviation `pm`: roles `pm`/`pm_owner`/`pm_app`, settings `pm.*`, variables `PM_*`, clients `pm-frontend`/`pm-dev-cli`, scripts `pm-backup` …, desktop backups `*.pmbackup`, Angular prefix `pm-`/`pm…`/`--pm-` | `ot`: `ot`/`ot_owner`/`ot_app`, `ot.*`, `OT_*`, `ot-frontend`/`ot-dev-cli`, `ot-backup` …, `*.otbackup`, `ot-`/`ot…`/`--ot-` |

What stays:
- `APP_*` variables, which name no product
- the BVED field `pmNumber`, a term of the interface
- the GitHub repository `fabberner/propertymanager` until its transfer
- the contact address until `opentenancy.org` has a mailbox

## Edge cases
- **Existing installations** (NAS, local stacks, desktop app with a local installation) are set up again with test data; there is no migration. `update.sh` no longer changes over from the image names before requirement 103, and the desktop app no longer moves its folder from before the rename or lists backups with the old names.
- Settings kept in the browser (`ot.*`) start empty once.

## Tests
- Backend, frontend, desktop and mobile unit tests and the self-hosting install, update and backup tests run with the new names; E2E against a fresh stack.
