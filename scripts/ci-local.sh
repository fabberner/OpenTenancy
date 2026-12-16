#!/usr/bin/env bash
# Runs the jobs of .github/workflows/ci.yml locally with act (requirement 142), for contributors and while GitHub
# Actions is not available. See docs/developer/ci.md.
#
#   scripts/ci-local.sh                 the jobs a pull request would run for the changes against origin/main
#   scripts/ci-local.sh --all           every job (like a push to main)
#   scripts/ci-local.sh --job frontend  one job with the jobs it needs
#   scripts/ci-local.sh --base REF      compare with REF instead of origin/main
#   scripts/ci-local.sh --list          the jobs of the workflow
#   scripts/ci-local.sh --no-security   without the workflow security.yml (gitleaks, Trivy), which runs after ci.yml
#                                       unless a single job is chosen
#
# Environment: CI_LOCAL_IMAGE (runner image, default catthehacker/ubuntu:act-24.04), CI_LOCAL_ARCH (container
# architecture, default the machine's own; linux/amd64 is GitHub's but emulated on Apple Silicon), CI_LOCAL_JOBS
# (jobs at the same time, default 2 – more need more memory than Docker Desktop's default 8 GB). Jobs that cannot run
# locally are skipped by the workflow itself (iOS needs macOS; the test report and SonarQube need GitHub; Android
# needs the SDK of the full image) and listed as "skipped".
set -euo pipefail

usage() {
    sed -n '2,15p' "$0" | sed 's/^# \{0,1\}//'
}

mode=changed
job=""
security=true
base=origin/main
while [ $# -gt 0 ]; do
    case "$1" in
        --all) mode=all ;;
        --job)
            [ $# -ge 2 ] || { echo "--job needs the id of a job (see --list)" >&2; exit 2; }
            job=$2
            shift
            ;;
        --base)
            [ $# -ge 2 ] || { echo "--base needs a commit or branch" >&2; exit 2; }
            base=$2
            shift
            ;;
        --list) mode=list ;;
        --no-security) security=false ;;
        -h | --help)
            usage
            exit 0
            ;;
        *)
            echo "Unknown option: $1" >&2
            usage >&2
            exit 2
            ;;
    esac
    shift
done

if ! command -v act > /dev/null; then
    echo "act is not installed: brew install act (macOS) or see https://nektosact.com/installation/" >&2
    exit 2
fi
if ! command -v jq > /dev/null; then
    echo "jq is not installed: brew install jq (macOS) or apt install jq" >&2
    exit 2
fi
if ! docker info > /dev/null 2>&1; then
    echo "Docker is not running; act runs every job in a container." >&2
    exit 2
fi

root=$(git rev-parse --show-toplevel)
cd "$root"
# act copies the folder into the job containers; in a git worktree ".git" is a file pointing outside it, and every
# git command of a job (changed areas, "is the generated file up to date") fails.
if [ -f .git ]; then
    echo "Run this from a normal clone, not from a git worktree (act cannot see the repository of a worktree)." >&2
    exit 2
fi
workflow=.github/workflows/ci.yml
# Requirement 188: the secret and dependency scans of security.yml run locally too while GitHub Actions is blocked.
workflows=("$workflow")
if [ "$security" = true ] && [ -z "$job" ]; then
    workflows+=(.github/workflows/security.yml)
fi
image=${CI_LOCAL_IMAGE:-catthehacker/ubuntu:act-24.04}
case "$(uname -m)" in
    arm64 | aarch64) native=linux/arm64 ;;
    *) native=linux/amd64 ;;
esac
arch=${CI_LOCAL_ARCH:-$native}
jobs=${CI_LOCAL_JOBS:-2}

if [ "$mode" = list ]; then
    act --list -W "$workflow"
    exit 0
fi

work=$(mktemp -d "${TMPDIR:-/tmp}/ci-local.XXXXXX")
trap 'rm -rf "$work"' EXIT

# The event: a pull request from the merge base to HEAD, or a manual run (everything; also for a single job, so that
# its area counts as changed).
if [ "$mode" = all ] || [ -n "$job" ]; then
    event=workflow_dispatch
    echo '{}' > "$work/event.json"
else
    event=pull_request
    base_sha=$(git merge-base "$base" HEAD)
    head_sha=$(git rev-parse HEAD)
    jq -n --arg base "$base_sha" --arg head "$head_sha" \
        '{pull_request: {base: {sha: $base}, head: {sha: $head}}}' > "$work/event.json"
    echo "Changes $(git rev-parse --short "$base_sha")..$(git rev-parse --short "$head_sha"):"
    .github/scripts/changed-areas.sh "$base_sha" "$head_sha" | sed 's/^/  /'
    if [ -n "$(git status --porcelain)" ]; then
        echo "Note: uncommitted changes are tested too, but do not count for the changed areas."
    fi
fi

cache_port=${CI_LOCAL_CACHE_PORT:-47777}
args=(
    "$event"
    -e "$work/event.json"
    -P "ubuntu-24.04=$image"
    --container-architecture "$arch"
    --artifact-server-path "$work/artifacts"
    # The job containers reach the Mac only through Docker's own route (host.docker.internal arrives on the
    # loopback, past the macOS firewall): the cache server listens there.
    --cache-server-addr 127.0.0.1
    --cache-server-port "$cache_port"
    --cache-server-external-url "http://host.docker.internal:$cache_port"
    --concurrent-jobs "$jobs"
    # Remove the job containers also after a failure; left over, they hold memory for the next run.
    --rm
    --json
)
# Docker Desktop (macOS) publishes the ports of containers on the Mac, not in its VM: Testcontainers in a job reaches
# them through host.docker.internal.
if [ "$(uname -s)" = Darwin ]; then
    args+=(--env TESTCONTAINERS_HOST_OVERRIDE=host.docker.internal)
fi
# The small image has no Android SDK (GitHub's runners and the full image have one).
case "$image" in
    *:full-*) ;;
    *) args+=(--var CI_LOCAL_NO_ANDROID_SDK=true) ;;
esac
if docker image inspect "$image" > /dev/null 2>&1; then
    args+=(--pull=false)
fi
if [ -n "$job" ]; then
    args+=(-j "$job")
fi

log="$work/act.jsonl"
: > "$log"
status=0
for file in "${workflows[@]}"; do
    echo "Running act $event on $(basename "$file") ${job:+(job $job) }with $image ($arch); this takes a while."
    set +e
    act "${args[@]}" -W "$file" 2>&1 | tee -a "$log" | jq --unbuffered -rR 'fromjson? | select(.jobResult or (.msg | test("^ *(✅|❌)"))) |
        "\(.job // "act"): \(.msg | gsub("^\\s+"; ""))"'
    result=${PIPESTATUS[0]}
    set -e
    [ "$result" -eq 0 ] || status=$result
done

# Summary: every job with its result and duration (from its first to its last log line).
echo
echo "Job | Result | Duration"
echo "--- | --- | ---"
jq -rRs '
    [split("\n")[] | fromjson? | select(.job)]
    | group_by(.job)[]
    | {
        job: .[0].job,
        result: ((map(select(.jobResult)) | last | .jobResult) // "skipped"),
        seconds: ((map(.time[0:19] + "Z" | fromdateiso8601)) as $t | ($t | max) - ($t | min))
      }
    | "\(.job | sub("^CI/"; "")) | \(.result) | \(.seconds / 60 | floor)m \(.seconds % 60)s"
' "$log"

failed=$(jq -rR 'fromjson? | select(.jobResult == "failure") | .job' "$log" | sort -u)
if [ -n "$failed" ] || [ "$status" -ne 0 ]; then
    echo
    echo "Failed:${failed:+ }$(echo "$failed" | sed 's/^CI\///' | paste -sd, -)"
    mkdir -p "$root/ci-local-artifacts"
    cp "$log" "$root/ci-local-artifacts/act.jsonl"
    [ -d "$work/artifacts" ] && cp -R "$work/artifacts/." "$root/ci-local-artifacts/"
    while IFS= read -r name; do
        [ -n "$name" ] || continue
        echo
        echo "--- last lines of ${name#CI/} ---"
        jq -rR --arg job "$name" 'fromjson? | select(.job == $job) | .msg' "$log" | tail -n 30
    done <<< "$failed"
    echo
    echo "The whole log and the uploaded test reports are in ci-local-artifacts/."
    exit 1
fi
echo
echo "All jobs passed."
