#!/bin/sh
# Local SonarQube scan of the whole repository (requirement 107): starts SonarQube Community Build
# (infra/sonarqube/compose.yml), builds what the analysis needs (backend classes, coverage of all unit and
# integration tests, frontend and desktop coverage), scans with the scanner image and writes the open issues to
# docs/developer/sonar-baseline.md. Needs Docker; the backend build needs the Testcontainers database.
#   scripts/sonar-local.sh            build, scan, report
#   SKIP_BUILD=1 scripts/sonar-local.sh   scan what was built before
#   scripts/sonar-local.sh --down     stop SonarQube and delete its data
# The server keeps running after the scan (http://localhost:9000, user admin, password in .sonar-local/password).
set -eu

root=$(cd "$(dirname "$0")/.." && pwd)
compose="docker compose -f $root/infra/sonarqube/compose.yml"
state=$root/.sonar-local
url=http://localhost:9000
scanner=sonarsource/sonar-scanner-cli:12.5.0.4351_8.5.0
report=$root/docs/developer/sonar-baseline.md

if [ "${1:-}" = --down ]; then
    $compose down -v
    rm -rf "$state"
    exit 0
fi

say() {
    printf '\n==> %s\n' "$*"
}

say "Starting SonarQube"
$compose up -d > /dev/null
# The image has no wget or curl for a health check; the status page says when it is up.
tries=0
until curl -sf "$url/api/system/status" | grep -q '"status":"UP"'; do
    tries=$((tries + 1))
    [ "$tries" -lt 120 ] || { echo "SonarQube did not start" >&2; exit 1; }
    sleep 5
done
mkdir -p "$state"
chmod 700 "$state"

# The first start has admin/admin; a new password is set once and kept in .sonar-local (not in Git).
if [ ! -s "$state/password" ]; then
    openssl rand -hex 16 > "$state/password"
    curl -sf -u admin:admin -X POST "$url/api/users/change_password" \
        --data-urlencode login=admin --data-urlencode previousPassword=admin \
        --data-urlencode "password=$(cat "$state/password")A!" > /dev/null
fi
auth="admin:$(cat "$state/password")A!"
curl -sf -u "$auth" -X POST "$url/api/user_tokens/revoke" --data-urlencode name=local-scan > /dev/null || true
token=$(curl -sf -u "$auth" -X POST "$url/api/user_tokens/generate" --data-urlencode name=local-scan \
    | sed -n 's/.*"token":"\([^"]*\)".*/\1/p')
[ -n "$token" ] || { echo "No SonarQube token" >&2; exit 1; }

if [ "${SKIP_BUILD:-0}" != 1 ]; then
    say "Backend build with coverage"
    (cd "$root/backend" && ./gradlew build jacocoTestReport sonarLibraries --console=plain -q)
    say "Frontend and desktop unit tests with coverage"
    (cd "$root/frontend" && npm run --silent test:coverage > /dev/null)
    (cd "$root/desktop" && npm run --silent test:coverage > /dev/null)
fi

say "Scanning"
libraries=$(paste -sd, "$root/backend/build/sonar-libraries.txt")
# The repository and the Gradle cache are mounted at their own paths, so the paths of the build stay valid.
docker run --rm --add-host=host.docker.internal:host-gateway -e SONAR_HOST_URL=http://host.docker.internal:9000 \
    -e SONAR_TOKEN="$token" \
    -v "$root:$root" -v "$HOME/.gradle:$HOME/.gradle:ro" -w "$root" "$scanner" \
    -Dsonar.java.libraries="$libraries" -Dsonar.java.test.libraries="$libraries" \
    -Dsonar.scm.disabled=true -Dsonar.qualitygate.wait=false > "$state/scan.log" 2>&1 || {
    tail -40 "$state/scan.log" >&2
    exit 1
}

say "Waiting for the analysis"
task=$(sed -n 's#.*api/ce/task?id=\([A-Za-z0-9_-]*\).*#\1#p' "$state/scan.log" | tail -1)
while :; do
    status=$(curl -sf -u "$token:" "$url/api/ce/task?id=$task" | sed -n 's/.*"status":"\([A-Z_]*\)".*/\1/p')
    case "$status" in
        SUCCESS) break ;;
        FAILED | CANCELED) echo "Analysis $status" >&2; exit 1 ;;
    esac
    sleep 5
done

say "Report"
node "$root/scripts/sonar-report.mjs" "$url" "$token" opentenancy > "$report"
echo "Written: $report (details on $url/dashboard?id=opentenancy)"
