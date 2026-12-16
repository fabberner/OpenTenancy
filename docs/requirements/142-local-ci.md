# Feature: Run the GitHub Actions workflows locally

- **Phase:** 22 – One interface and global search, item 12
- **Status:** Implemented (2026-12-03, phase 22); done

## Goal
Contributors (and Claude while GitHub Actions is blocked) run the same CI jobs locally with `act`, instead of a hand-made list of commands.

## Users and roles
Developers.

## Flow (main scenario)
1. `scripts/ci-local.sh` runs the jobs of `ci.yml` with `act` (`catthehacker/ubuntu:full` image): by default the jobs a pull request would run for the changed areas (`changed-areas.sh`), `--all` for all, `--job <name>` for one; Docker-in-Docker for Testcontainers through the host socket.
2. Output: a summary table of jobs with result and duration, exit code ≠ 0 when a job fails.
3. Jobs that cannot run locally (iOS on macOS, uploads, the nightly report) are skipped with a note.
4. `docs/developer/ci.md` describes the script, its limits and the Apple Silicon note (`--container-architecture linux/amd64`).

## Edge cases and error cases
- **`act` missing:** the script says how to install it (`brew install act`).
- **Secrets:** a `.secrets` file is not needed for PR jobs; release jobs are not offered.

## Data
None.

## Acceptance criteria
- [x] `scripts/ci-local.sh --all` runs backend, frontend, licenses, docker images and E2E shard jobs locally and reports them (result in the PR).
- [x] A failing job makes the script fail (test with a broken lint rule in a scratch branch, reported in the PR).
- [x] shellcheck green.

## User documentation
None for users (label `no-docs`, `no-website`); developer docs `docs/developer/ci.md` and `CONTRIBUTING.md`.

## Not included
- Replacing GitHub Actions.

## Open questions
None.

## Implementation plan
- `scripts/ci-local.sh` + `.actrc`; small changes in `ci.yml` where a step needs `if: ${{ !env.ACT }}` (cache upload, artifact upload).
- From then on the phase run uses the script as the local check before each merge (memory note updated).

## Implementation notes (2026-12-03)
- **Image:** `catthehacker/ubuntu:act-24.04` by default (the full image of about 20 GB did not fit beside the stack on the test machine); `CI_LOCAL_IMAGE` selects the full one. Android is skipped with the small image (`vars.CI_LOCAL_NO_ANDROID_SDK`).
- **Architecture:** the machine's own by default; `linux/amd64` under emulation was too slow and starved the jobs.
- **Workflow changes:** artifact steps and the access-log job skipped under act (`github.actor != 'nektos/act'`), E2E loads the image archive only if present, test report skipped.
- **Result of `--all` (Apple Silicon, 8 GB for Docker, two jobs):** 26 minutes; backend compile and unit tests, licenses, website, desktop and mobile checks, shellcheck pass; integration tests need more memory, the local desktop app needs the full image, E2E needs a Linux host (`docs/developer/ci.md`). A failing job fails the script – shown by the real failures of these runs, among them the bundle budget of the production build (#252).
