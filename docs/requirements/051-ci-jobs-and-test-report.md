# Feature: CI in visible jobs with a test report

- **Phase:** 8 – Usability and quality, item 10
- **Status:** Approved; done

## Goal
The CI workflow has three large jobs ("Backend build and tests", "Frontend lint, tests and build", "Docker images and end-to-end tests"). It is not visible what is being built and which kind of tests is running, and a failed test has to be searched in long logs. Afterwards the workflow is split into jobs per step and test kind, and a report job lists all tests with passed and failed results – failed ones first with message – directly on the pull request.

## Users and roles
Developers and reviewers of pull requests.

## Flow (main scenario)
Jobs of `ci.yml` (names as shown on GitHub):

```
Backend · compile ──┬─ Backend · unit tests
                    ├─ Backend · integration tests (Testcontainers)
                    └─ Backend · OpenAPI and changelog checks
Frontend · lint and format │ Frontend · unit tests │ Frontend · build
Licenses · check
Docker · images ──→ E2E · shard 1/3 │ E2E · shard 2/3 │ E2E · shard 3/3 ──→ E2E · access log check
Test report (needs all test jobs, runs also when they fail)
```

1. A pull request shows these checks separately; a failing step is visible by its name.
2. The check **"Test report"** has a summary: totals per kind (backend unit, backend integration, frontend unit, E2E) and a table of failed tests with message and file/line; passed tests are listed collapsed. The same summary appears on the workflow run page (job summary).
3. On a failure the HTML reports (Gradle, Playwright with traces) are uploaded as artifacts, as today.

## Rules
- **Unit vs. integration (backend):** integration tests are the classes with `@IntegrationTest` (47 today; Testcontainers); unit tests are all others. Gradle tasks `test` (unit, excludes the tag `integration`) and `integrationTest` (only the tag); `check` depends on both, so `./gradlew build` locally stays complete.
- **Compile job:** compiles main and test sources and generates jOOQ (needs Docker); the result (build directories) is passed to the test jobs as artifact or restored from the Gradle build cache.
- **E2E shards:** Playwright `--shard=i/3` against the stack started in each shard job from the images of "Docker · images" (images passed as artifact via `docker save`/`load`).
- **Reports:** JUnit XML from Gradle (`build/test-results`), Vitest (`junit` reporter), Playwright (`junit` reporter, merged shards); published by `EnricoMi/publish-unit-test-result-action` (Apache 2.0, pinned to a commit SHA) as check "Test report" with job summary and – for pull requests – one updated comment.
- **Required checks** for branch protection (memory list "pending ops tasks"): all jobs except "Count lines of code".

## Edge cases and error cases
- A job is cancelled: the report shows the results that exist and says which kinds are missing.
- Forks: no comment permission – the job summary still shows the report.
- Flaky E2E test: retries stay as today (2 in CI); a test passed on retry is shown as "flaky" in the report.

## Data
None.

## Implementation plan
- **ADR-026 – CI structure and test report:** jobs per step and test kind, artifacts between jobs, report action; supersedes the job part of ADR-009.
- `backend/build.gradle.kts`: tag `integration` on the `@IntegrationTest` annotation (`@Tag("integration")`), tasks `test` / `integrationTest`, JaCoCo merging both.
- `frontend`: Vitest `junit` reporter in CI (`angular.json` test options / `--reporters`), Playwright `junit` reporter added for CI, `--shard` support in `e2e:stack`.
- `.github/workflows/ci.yml` rewritten with the jobs above, caches (Gradle, npm, Playwright browsers), concurrency as today; `docs.yml` and `cloc.yml` unchanged.
- **Verification (Q19):** locally – `./gradlew test`, `./gradlew integrationTest`, the JUnit XML files of all three tools, `act` for the workflow syntax if available; the full workflow when GitHub Actions works again at the beginning of December 2026; findings of that run are fixed in a follow-up pull request.
- README "Continuous integration" section updated.

## Implementation notes
- `@IntegrationTest` carries `@Tag("integration")`; Gradle `test` excludes and `integrationTest` includes the tag; `check` depends on both, JaCoCo merges `test.exec` and `integrationTest.exec`. Locally: 276 unit and 329 integration tests (605 as before the split).
- Compile job: `./gradlew testClasses`; the test jobs reuse its outputs through the Gradle build cache (enabled in `gradle.properties`, cached by `setup-gradle`) and compile again on a cache miss – no artifact of the build directories (Gradle would not trust outputs without its execution history).
- Frontend: `npm run test:report` (Vitest `junit` reporter → `frontend/reports/vitest-junit.xml`); Playwright adds a `junit` reporter in CI (`E2E_JUNIT_FILE` per shard); `npm run e2e:stack -- --shard=i/3`.
- Docker images are built once, saved with `docker save` as artifact and loaded in each shard (`up --no-build`); the Liquibase path check runs in shard 1; each shard uploads the frontend access log, the job "E2E · access log check" checks all.
- Test report: `scripts/test-summary.mjs` writes totals per kind (and "no results" for missing kinds) to the job summary; `EnricoMi/publish-unit-test-result-action` v2.26.0 (pinned SHA) publishes the check "Test report" with failed tests and messages, a job summary and – on pull requests – one updated comment. Playwright retries appear as flaky tests.
- Verified locally (Q19): both Gradle tasks with their JUnit XML, Vitest and Playwright JUnit XML (shard 1/3), the summary script on these files, the workflow YAML parsed; `act`/`actionlint` were not available. The full workflow runs when GitHub Actions is available again at the beginning of December 2026.

## Acceptance criteria
- [x] The workflow shows separate jobs for compile, backend unit tests, backend integration tests, checks, frontend lint, frontend unit tests, frontend build, license check, Docker images, E2E shards, access log check.
- [x] A check "Test report" lists totals per test kind and every failed test with message, without opening logs.
- [x] `./gradlew build` still runs all backend tests locally.

## User documentation
None for users (label `no-docs`); README and ADR updated.

## Not included
Test coverage gates, nightly runs, performance tests, deployment jobs.

## Open questions
Q19 – see `phase-8.md`.
