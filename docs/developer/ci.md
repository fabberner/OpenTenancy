# Running CI locally

The jobs of `.github/workflows/ci.yml` run on your machine with [act](https://nektosact.com) (requirement 142): the
same steps as on GitHub, in containers, without pushing. Use it before a pull request, and as a check before merging
while GitHub Actions is not available.

## Setup

- Docker; on macOS Docker Desktop with at least 8 GB of memory (more is better, see [Limits](#limits)).
- `act` and `jq`: `brew install act jq` (macOS); other systems see the act installation page.
- A normal clone of the repository – not a git worktree: act copies the folder into the job containers, and the `.git`
  file of a worktree points outside it.
- The first run pulls the runner image `catthehacker/ubuntu:act-24.04` (about 1.6 GB, once). The full image
  `catthehacker/ubuntu:full-24.04` (about 20 GB) has every tool of GitHub's runners, including the Android SDK and
  `xvfb-run`: `CI_LOCAL_IMAGE=catthehacker/ubuntu:full-24.04 scripts/ci-local.sh`.

## Usage

| Command | Runs |
| --- | --- |
| `scripts/ci-local.sh` | the jobs a pull request would run: the areas changed between `origin/main` and `HEAD` (`.github/scripts/changed-areas.sh`) |
| `scripts/ci-local.sh --all` | every job, like a push to `main` |
| `scripts/ci-local.sh --job frontend` | one job with the jobs it needs (`changes`, for E2E also `docker-images`) |
| `scripts/ci-local.sh --base REF` | compare with another branch or commit |
| `scripts/ci-local.sh --no-security` | without `security.yml`; by default its jobs (gitleaks over the history, Trivy on the dependencies) run after `ci.yml` unless `--job` is given (requirement 188) |
| `scripts/ci-local.sh --list` | the jobs of the workflow |

| Variable | Default | Meaning |
| --- | --- | --- |
| `CI_LOCAL_IMAGE` | `catthehacker/ubuntu:act-24.04` | runner image |
| `CI_LOCAL_ARCH` | the machine's own (`linux/arm64` on Apple Silicon) | `linux/amd64` is GitHub's, but emulated on Apple Silicon and two to four times slower |
| `CI_LOCAL_JOBS` | 2 | jobs at the same time; more need more memory |
| `CI_LOCAL_CACHE_PORT` | 47777 | port of act's cache server |

The script prints each step's result while it runs and a table of all jobs with result and duration at the end. It
exits with 1 when a job failed, prints the last lines of each failed job and keeps the whole log in
`ci-local-artifacts/act.jsonl` (ignored by git).

## How it works

- The event is a `pull_request` from the merge base to `HEAD`, so `changes` decides the areas as on GitHub; `--all`
  and `--job` send `workflow_dispatch` (every area). Uncommitted changes are tested too but do not count as changed.
- Steps that upload or download artifacts are skipped under act (`github.actor != 'nektos/act'`): all jobs share the
  host's Docker, so the E2E shards find the images of `docker-images` without the artifact; the E2E access-log check
  and the test report (a check run on GitHub) are skipped as well.
- act's cache server listens on the loopback and the jobs reach it through `host.docker.internal`; on macOS the
  firewall blocks the default address and the setup actions hang otherwise.
- On macOS, Testcontainers in a job uses `TESTCONTAINERS_HOST_OVERRIDE=host.docker.internal`: Docker Desktop
  publishes container ports on the Mac, not inside its VM.
- Job containers are removed also after a failure (`--rm`); left over, they hold memory for the next run.

## Limits

Measured on an Apple Silicon Mac with Docker Desktop (10 CPUs, 8 GB), `--all` with two jobs at a time: about
26 minutes.

| Job | Result locally | Why |
| --- | --- | --- |
| Backend compile, unit tests, licenses, desktop and mobile checks, shellcheck | pass | – |
| Backend integration tests | may fail: the Gradle daemon is killed | memory: Testcontainers, Gradle and a second job do not fit into 8 GB; give Docker 12 GB or run `--job backend-integration` with `CI_LOCAL_JOBS=1` |
| Frontend unit tests | single tests may time out (5 s) | load of the second job; run `--job frontend` alone |
| Desktop · local app | fails with the small image | needs `xvfb-run` (full image) |
| Mobile · Android | skipped with the small image | needs the Android SDK (full image) |
| E2E shards and browsers | only on Linux | the browser in the job container reaches the stack on `localhost:8000` only when the job shares the network of the host's Docker – true on Linux, not with Docker Desktop. On a Mac run `npm run e2e:stack` against the Docker stack instead |
| Mobile · iOS | skipped | needs a macOS runner |
| Test report, SonarQube | skipped | need GitHub (check run, repository variable); for SonarQube use `scripts/sonar-local.sh` |

No secrets are needed: the pull request jobs use none. Release, security and backup workflows are not offered.

The first `--all` run already found a real problem that the usual local checks missed: the production build exceeded
its bundle budget (fixed in #252).
