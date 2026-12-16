# Feature: Published images

- **Phase:** 14 – Self-hosting package, item 1
- **Status:** Approved (2026-11-29), with the answers of `phase-14.md`; done
- **Superseded in part:** private images: the images are public since the publication on 2026-12-12 (requirements 101 and 201).

## Goal
Customers install and update the application from ready images for their machine, without building anything.
- **Architectures:** `linux/amd64` (rented servers, Synology DS723+) and `linux/arm64` (ARM servers, Raspberry Pi class, Apple machines).
- **Versions:** every release has a fixed version, and the application shows which version runs.

## Users and roles
- **Maintainer (you):** asks for a release (Q3). I set the Git tag, and the workflow builds and publishes.
- **Installers:** pull the images with a read-only token (`docker login ghcr.io`), because the images are private for now (Q1, decision 249).
- **All staff users:** see the installed version in the help ("About" line); administrators also see it in Settings › Backup.

## Flow (main scenario)
1. You ask for a release, e.g. "Release 2026.12.0-alpha.1" (calendar versions, Q2, decision 250).
2. I check that `main` is green in CI, add the version heading to "What's new" and push the tag `v2026.12.0-alpha.1`.
3. The workflow `release.yml`:
   - builds the backend jar and the frontend once;
   - builds the four images (backend, frontend, postgres, installer) for `linux/amd64` and `linux/arm64`;
   - pushes them to `ghcr.io/fabberner/propertymanager-<name>` with the tags `2026.12.0-alpha.1` and `2026.12-alpha`, each with an SBOM and a provenance attestation;
   - creates a GitHub release with the "What's new" text.
4. A smoke test job pulls the published `amd64` images, starts the self-hosting stack with them (item 2) and checks the health endpoints.

## Rules
- **Version source:** the Git tag. Gradle and the frontend receive it as a build argument (`APP_VERSION`). Builds without a tag get `0.0.0-dev+<short sha>`.
- **Version in the application:** `GET /api/v1/system/version` (no login needed: version only, no build host or commit for anonymous callers) and `/config.json` of the frontend. The help shows "Version 2026.12.0-alpha.1".
- **Multi-arch without emulated builds:** Java and Angular output does not depend on the architecture.
  - The jar and the browser bundle are built once on the runner (`FROM --platform=$BUILDPLATFORM` for the Node stage).
  - Only the small runtime layers (user creation, apt for pgBackRest) run under QEMU for `arm64`. This keeps the build within a few minutes and the Actions minutes low.
- **Base images** stay pinned (`eclipse-temurin:25-jre-noble`, `nginx-unprivileged:1.31-alpine`, `postgres:18`). Updating them is a normal dependency change.
- **Licenses:** every image contains `LICENSE` and the third-party notices (requirement 050) under `/licenses`.
- **No `latest` tag.** Only tags `v*` publish; `main` and pull requests build the images without pushing (as the `docker-images` job does today).

## Edge cases and error cases
- **Tag on a commit that is not on `main`:** the workflow refuses.
- **Version already published:** the workflow refuses to overwrite it, because images are immutable per version.
- **One architecture fails:** nothing is pushed, because the images are pushed only after both architectures were built and the smoke test passed.
- **Tag does not match the "What's new" heading:** the workflow fails with a message.

## Data
No database change. New endpoint `GET /api/v1/system/version` → `{ "version": "2026.12.0-alpha.1" }`.

## Implementation plan
- **Backend:**
  - read `APP_VERSION` into `build-info` (Spring Boot `springBoot { buildInfo() }`);
  - `SystemController` (`/api/v1/system/version`, `permitAll`, tag `System`);
  - test of the endpoint and of the anonymous access.
- **Frontend:**
  - `/config.json` gets `version`;
  - "About" line in the help page footer;
  - Transloco keys de/en; Vitest.
- **Dockerfiles:**
  - frontend Node stage with `--platform=$BUILDPLATFORM`;
  - `/licenses` in both images;
  - new `infra/images/postgres/Dockerfile` (postgres:18 + pgBackRest + rclone + supercronic; content in item 3, here only the build) and `infra/images/installer/Dockerfile` (busybox + `infra/self-hosting/`, entrypoint copies to `/out`).
- **Workflows:**
  - `release.yml`: jobs build → images (buildx, QEMU, matrix of images) → smoke test → push and release;
  - `ci.yml` builds the new images on pull requests without pushing;
  - checks on tag, version and "What's new".
- **Local verification** (while Actions is unavailable): `docker buildx build --platform linux/amd64,linux/arm64` of all four images. Then start the `amd64` images emulated and the `arm64` images natively, and check the health endpoints and the version.
- **Docs:** ADR-036; `docs/release.md` (how a release is made: checks, tag, what the workflow does, what to do when it fails).

## Acceptance criteria
- [ ] Given a tag `v2026.12.0-alpha.1` on `main`, when the workflow runs, then four images with the tags `2026.12.0-alpha.1` and `2026.12-alpha` exist for `amd64` and `arm64` in GHCR, each with an SBOM.
- [ ] Given the published images, when the smoke test starts them, then backend and frontend report healthy and `/api/v1/system/version` returns `2026.12.0-alpha.1`.
- [ ] Given a tag that already exists in the registry, when the workflow runs, then it fails without pushing.
- [ ] Given a pull request, when CI runs, then all four images are built and nothing is pushed.
- [ ] Given a logged-in user, when they open the help, then it shows "Version 2026.12.0-alpha.1" (development: `0.0.0-dev+…`).
- [ ] Every image contains `/licenses/LICENSE` and the third-party notices.

## User documentation
- **Help:** `installation-and-operation` (created in item 5) gets the section "Version". In this item, the version line in the help footer and the "What's new" entry ("The help shows the installed version").
- **Screenshots:** none needed; the footer line is visible in existing screenshots, which are regenerated where it appears.
- **Repository:** `docs/release.md`.

## Not included
- Image signing with cosign (possible later; provenance attestations come with buildx).
- Publishing images of `main` builds.
- A second registry (Docker Hub).

## Open questions
Q1–Q3 in `phase-14.md`.

## Implementation notes
- **Version:** Gradle takes `APP_VERSION` (or `-PappVersion`), otherwise `0.0.0-dev+<commit>`, and writes it into `build-info.properties` (without the build time). `GET /api/v1/system/version` (package `shared.system`, open without login) returns only the version; nginx adds `version` to `/config.json`; the help shows "Version …" below the chapters.
- **Images:** all four Dockerfiles build from the repository root and contain `/licenses/LICENSE` and `/licenses/THIRD-PARTY-NOTICES.md` plus OCI labels with the version. The frontend's Node stage runs on `$BUILDPLATFORM`. New: `infra/images/postgres/Dockerfile` (postgres:18, pgBackRest, rclone, supercronic v0.2.51 with checksums per architecture) and `infra/images/installer/Dockerfile` (busybox; copies `infra/self-hosting/` and `VERSION` to `/out`). `infra/self-hosting/README.md` is a placeholder until requirement 081.
- **Workflows:** `release.yml` (checks → jar → images as `…-rc` candidates for both architectures with SBOM and provenance → smoke test of the `amd64` candidates with the development stack → version tags without rebuild and a GitHub pre-release); `ci.yml` builds the postgres and installer images without pushing and checks `/licenses` in all four images. Both pass actionlint.
- **Local verification (2026-11-29):** `docker buildx build --platform linux/amd64,linux/arm64` of all four images with a `docker-container` builder; the `arm64` backend and frontend ran in the local stack and reported `2026.12.0-alpha.0` through `/api/v1/system/version` and `/config.json`; the `amd64` postgres image (emulated) runs pgBackRest 2.60.1, rclone and supercronic, the `amd64` backend starts Java; the installer wrote the package. The release workflow itself runs first when GitHub Actions is available again and a release is requested.
- **Deviations:**
  - Calendar versions and private images (decisions 249, 250) instead of `1.0.0` and public images.
  - The images are pushed as `…-rc` candidates before the smoke test and tagged with the version afterwards (the candidates stay in the registry); "nothing is pushed before the smoke test" applies to the version tags.
  - The smoke test used the development Compose stack at first; since requirement 081 it runs the install test of the self-hosting package.
