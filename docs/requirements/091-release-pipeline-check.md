# Feature: Check of the release pipeline

- **Phase:** 15 – Website, quality and usability, item 7
- **Status:** Done (2026-11-30)

## Goal
The release workflow (requirement 080, `docs/release.md`) has never run, because GitHub Actions is blocked. It is checked as far as possible without Actions, so that the first release (private alpha) works at the first attempt (decision 266).

## Users and roles
Maintainer.

## Flow (main scenario)
1. **Static checks:**
   - `actionlint` (with shellcheck) for all workflows;
   - the pinned action versions exist;
   - the permissions are minimal (`packages: write` only where pushed);
   - the triggers are right (tag pattern, only `main`).
2. **Local runs with `act`:**
   - the check job: version pattern, commit on `main`, "What's new" section;
   - the jar job;
   - the publish step as a dry run against a local registry (`registry:2`) instead of GHCR, with the same `imagetools create` calls.
3. **Multi-arch build** of the four images with `docker buildx` for `linux/amd64` and `linux/arm64`. arm64 runs under emulation, and the backend starts in it.
4. **Smoke test:** `install-test.sh` with the amd64 candidates from the local registry, as in the workflow.
5. **Problems found** are fixed in this item (workflow, scripts, `docs/release.md`).
6. **Checklist** for the first real release, kept in `docs/release.md`:
   - the GHCR package visibility (private, decision 249);
   - the token for the NAS;
   - what to check after the first run.
7. **The first real release `2026.12.0-alpha.1`** follows when Actions works again and you ask for it. It runs this checklist and then updates the NAS installation with `update.sh`.

## Edge cases and error cases
What `act` cannot reproduce (the GitHub release itself, GHCR authentication, attestations) is listed as "checked on the first real run".

## Data
None.

## Acceptance criteria
- [ ] `actionlint` passes for all workflows.
- [ ] The check, jar and publish dry runs pass locally; a wrong tag and a missing "What's new" section are refused.
- [ ] Both architectures build; the arm64 backend starts.
- [ ] The smoke test passes with images from the local registry.
- [ ] `docs/release.md` has the checklist and the list of what is checked only on the first real run.

## User documentation
None (label `no-docs`).

## Not included
The real release and the update of the NAS (after Actions works again, on request).

## Implementation notes (2026-11-30)
- **Results:** in `docs/release.md`, section "Checked before the first release".
- **Fixed:**
  - the check job ran `git fetch origin main` after a checkout without kept credentials;
  - in the private repository this fails ("could not read Username"); `act` reproduced it;
  - `fetch-depth: 0` brings `origin/main`, so the fetch is gone.
- **Publish dry run:**
  - the same `buildx build` and `imagetools create` commands, against a local `registry:2` instead of GHCR;
  - all four images are multi-arch (amd64 and arm64) with SBOM and provenance;
  - the tags are version, month and `-rc`.
- **Smoke test:** `install-test.sh` with the candidates from the local registry passed; arm64 natively on the Mac, so the arm64 backend starts.
- **Jar:** with `APP_VERSION`, built outside `act`, because jOOQ generation needs Docker inside the job container.
- **Checklist:** for the first real release and the NAS update, in `docs/release.md`.
