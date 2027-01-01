#!/bin/sh
# The backup service without a backup target (BACKUP_TARGET=none) writes its status file right at the start. The health
# check of the container waits for it, and with it setup.sh: the schedule alone writes it only every ten minutes.
# Run from the repository root:  infra/images/postgres/test/status-test.sh
# SKIP_BUILD=1 uses the image of the backup test (OT_TEST_IMAGES, OT_TEST_VERSION as there).
set -eu

repo=$(cd "$(dirname "$0")/../../../.." && pwd)
image=${OT_TEST_IMAGES:-ot-install-test/opentenancy}-postgres:${OT_TEST_VERSION:-0.0.0-install-test}
name=ot-status-test

fail() {
    printf 'FAILED: %s\n' "$*" >&2
    docker logs --tail 40 "$name" >&2 || true
    exit 1
}
trap 'docker rm -f -v "$name" > /dev/null 2>&1 || true' EXIT

if [ "${SKIP_BUILD:-0}" != 1 ]; then
    docker build -q -f "$repo/infra/images/postgres/Dockerfile" -t "$image" "$repo" > /dev/null
fi

docker run -d --name "$name" --tmpfs /backup-status -e OT_ROLE=backup -e BACKUP_TARGET=none "$image" > /dev/null
tries=0
until docker exec "$name" test -f /backup-status/status.json; do
    tries=$((tries + 1))
    [ "$tries" -lt 30 ] || fail "no status file within 30 seconds"
    sleep 1
done
[ "$(docker exec "$name" jq -r .target /backup-status/status.json)" = none ] || fail "the status does not name the target"
printf 'Status test passed\n'
