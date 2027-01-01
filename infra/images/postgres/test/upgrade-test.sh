#!/bin/sh
# Major upgrade test of the database image (requirement 102), locally and in CI:
#   - the image of the previous major version (18) creates a cluster with data and a pgBackRest repository on a share;
#   - the current image (19) starts on the same volume: pg_upgrade keeps the data and the roles, the old cluster stays
#     with a marker, the backup repository follows the new version and takes a full backup;
#   - a restart does not upgrade again; "ot-upgrade remove-old" removes the old cluster only after its time.
# Run from the repository root:  infra/images/postgres/test/upgrade-test.sh   (SKIP_BUILD=1: images exist, KEEP=1)
set -eu

repo=$(cd "$(dirname "$0")/../../../.." && pwd)
old_image=ot-upgrade-test/postgres:18
new_image=ot-upgrade-test/postgres:19
project=ot-upgrade-test
volume=${project}_db
# ot-backup refuses a share on the disk of the database. On Linux both would be on the disk of Docker, so the share lies in
# memory there; on macOS the folder comes from another file system anyway.
if [ "$(uname)" = Linux ] && [ -d /dev/shm ]; then
    share=$(mktemp -d -p /dev/shm)
else
    share=$(mktemp -d)
fi

say() {
    printf '\n==> %s\n' "$*"
}

fail() {
    printf 'FAILED: %s\n' "$*" >&2
    docker logs --tail 40 "$project-db" >&2 2> /dev/null || true
    exit 1
}

cleanup() {
    if [ "${KEEP:-0}" = 1 ]; then
        printf '\nKept the volume %s and the share %s.\n' "$volume" "$share"
        return
    fi
    docker rm -f "$project-db" > /dev/null 2>&1 || true
    docker volume rm "$volume" > /dev/null 2>&1 || true
    docker run --rm -v "$share:/share" alpine sh -c 'rm -rf /share/*' > /dev/null 2>&1 || true
    rm -rf "$share"
}
trap cleanup EXIT

if [ "${SKIP_BUILD:-0}" != 1 ]; then
    say "Building the images of PostgreSQL 18 and 19"
    docker build -q -f "$repo/infra/images/postgres/Dockerfile" --build-arg PG_MAJOR=18 --build-arg PG_UPGRADE_FROM= \
        -t "$old_image" "$repo" > /dev/null
    docker build -q -f "$repo/infra/images/postgres/Dockerfile" -t "$new_image" "$repo" > /dev/null
fi

# The share is the backup target of the test (BACKUP_TARGET=share); postgres (uid 999) writes into it.
chmod 777 "$share"

start_db() {
    docker rm -f "$project-db" > /dev/null 2>&1 || true
    docker run -d --name "$project-db" -v "$volume:/var/lib/postgresql" -v "$share:/backup-share" \
        -e POSTGRES_USER=ot -e POSTGRES_DB=opentenancy -e POSTGRES_PASSWORD=owner-secret \
        -e OT_APP_PASSWORD=app-secret -e OT_OWNER_PASSWORD=owner-role-secret -e KEYCLOAK_DB_PASSWORD=keycloak-secret \
        -e BACKUP_TARGET=share -e BACKUP_KEY=upgrade-test-key-0123456789 -e OT_TIMEZONE=Europe/Berlin \
        "$1" > /dev/null
    tries=0
    until docker exec "$project-db" pg_isready -U ot -d opentenancy > /dev/null 2>&1; do
        tries=$((tries + 1))
        [ "$tries" -lt 90 ] || fail "the database of $1 did not start"
        sleep 1
    done
    # The official entrypoint restarts the server once after the init scripts on the first start.
    sleep 3
    until docker exec "$project-db" pg_isready -U ot -d opentenancy > /dev/null 2>&1; do sleep 1; done
}

sql() {
    docker exec "$project-db" psql -X -q -t -A -U ot -d "${2:-opentenancy}" -c "$1"
}

say "PostgreSQL 18 with data and a backup"
start_db "$old_image"
sql "create table upgrade_check (id int primary key, name text); insert into upgrade_check values (1, 'Lindenhof');"
output=$(docker exec "$project-db" ot-backup init 2>&1) || fail "the first backup on 18 failed: $output"
[ "$(sql "show server_version_num" | cut -c1-2)" = 18 ] || fail "the old image is not PostgreSQL 18"
docker stop "$project-db" > /dev/null

say "PostgreSQL 19 on the same volume"
start_db "$new_image"
[ "$(sql "show server_version_num" | cut -c1-2)" = 19 ] || fail "the server is not PostgreSQL 19 after the upgrade"
[ "$(sql "select name from upgrade_check where id = 1")" = Lindenhof ] || fail "the data are missing after the upgrade"
[ "$(sql "select count(*) from pg_roles where rolname in ('ot_app', 'app_rw', 'keycloak', 'ot_owner')")" = 4 ] \
    || fail "the roles are missing after the upgrade"
[ "$(sql "select count(*) from pg_database where datname = 'keycloak'")" = 1 ] || fail "the keycloak database is missing"
docker exec "$project-db" test -s /var/lib/postgresql/18/docker/UPGRADED || fail "the old cluster has no marker"
docker logs "$project-db" 2>&1 | grep -q "Upgraded to PostgreSQL 19" || fail "the log does not name the upgrade"

say "The backup repository follows the new version"
output=$(docker exec "$project-db" ot-backup init 2>&1) || fail "the backup after the upgrade failed: $output"
info=$(docker exec "$project-db" gosu postgres pgbackrest --stanza=ot --output=json info)
[ "$(printf '%s' "$info" | jq -r '[.[0].db[].version] | last')" = 19 ] || fail "the stanza was not upgraded"
[ "$(printf '%s' "$info" | jq -r '.[0] | ([.db[].id] | max) == ([.backup[].database.id] | last)')" = true ] \
    || fail "no full backup of the new version"
output=$(docker exec "$project-db" ot-backup check 2>&1) || fail "pgbackrest check fails after the upgrade: $output"

say "A restart does not upgrade again"
docker restart "$project-db" > /dev/null
until docker exec "$project-db" pg_isready -U ot -d opentenancy > /dev/null 2>&1; do sleep 1; done
[ "$(docker logs "$project-db" 2>&1 | grep -c "Upgrading the database")" = 1 ] || fail "the upgrade ran twice"
[ "$(sql "select count(*) from upgrade_check")" = 1 ] || fail "the data changed after the restart"

say "The old cluster is removed only by a later update"
docker exec "$project-db" ot-upgrade remove-old "$(($(date +%s) - 3600))"
docker exec "$project-db" test -d /var/lib/postgresql/18 || fail "the old cluster was removed too early"
docker exec "$project-db" ot-upgrade remove-old "$(($(date +%s) + 60))"
if docker exec "$project-db" test -d /var/lib/postgresql/18; then
    fail "the old cluster was not removed"
fi

say "Upgrade test passed"
