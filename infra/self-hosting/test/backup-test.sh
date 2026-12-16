#!/bin/sh
# Backup and restore test of the self-hosting package (requirement 082), the CI job "backup-restore":
#   1. setup.sh with an S3 target (SeaweedFS behind TLS, test/backup-target.yml), mode external on port 18080;
#   2. a property with a document and a Keycloak user at time T; WAL reaches the target within 2 minutes;
#   3. after T the property, the document and the user are deleted;
#   4. backup/restore.sh --time T brings all three back and keeps the old volume until --cleanup;
#   5. the monthly restore test, a wrong key ("key-wrong"), the clean-up of old deleted documents;
#   6. backup/restore.sh --latest --new-machine on an emptied machine with the same .env.
# Run from the repository root:  infra/self-hosting/test/backup-test.sh   (KEEP=1, SKIP_BUILD=1 as install-test.sh)
set -eu

repo=$(cd "$(dirname "$0")/../../.." && pwd)
images=${OT_TEST_IMAGES:-ot-install-test/opentenancy}
version=${OT_TEST_VERSION:-0.0.0-install-test}
export OT_PROJECT=ot-backup-test

say() {
    printf '\n==> %s\n' "$*"
}

fail() {
    printf 'FAILED: %s\n' "$*" >&2
    exit 1
}

if [ "${SKIP_BUILD:-0}" != 1 ]; then
    say "Building the images"
    (cd "$repo/backend" && APP_VERSION=$version ./gradlew bootJar -q)
    docker build -q -f "$repo/backend/Dockerfile" --build-arg APP_VERSION="$version" -t "$images-backend:$version" "$repo"
    docker build -q -f "$repo/frontend/Dockerfile" --build-arg APP_VERSION="$version" -t "$images-frontend:$version" \
        "$repo"
    docker build -q -f "$repo/infra/images/postgres/Dockerfile" --build-arg APP_VERSION="$version" \
        -t "$images-postgres:$version" "$repo"
    docker build -q -f "$repo/infra/images/ocr/Dockerfile" --build-arg APP_VERSION="$version" \
        -t "$images-ocr:$version" "$repo"
fi

work=$(mktemp -d)
cp -R "$repo/infra/self-hosting/." "$work/"
rm -f "$work/.env"
printf '%s\n' "$version" > "$work/VERSION"
compose() {
    (cd "$work" && docker compose --project-name "$OT_PROJECT" "$@")
}
cleanup() {
    status=$?
    if [ "$status" != 0 ]; then
        compose logs --no-color --tail 60 backup db >&2 || true
    fi
    if [ "${KEEP:-0}" = 1 ]; then
        printf '\nKept the stack in %s (project %s).\n' "$work" "$OT_PROJECT"
    else
        compose down -v --remove-orphans > /dev/null 2>&1 || true
        # Restored database volumes are created by restore.sh, not by Compose.
        docker volume ls -q | grep "^${OT_PROJECT}_" | xargs -r docker volume rm > /dev/null 2>&1 || true
        rm -rf "$work"
    fi
}
trap cleanup EXIT

cat > "$work/answers" <<EOF
OT_IMAGES='$images'
OT_HOST='localhost'
OT_TLS_MODE='external'
OT_HTTP_PORT='18080'
OT_COMPOSE_EXTRA='test/mailpit.yml:test/backup-target.yml'
SMTP_HOST='mail'
SMTP_PORT='1025'
SMTP_USERNAME=''
SMTP_STARTTLS='false'
SMTP_FROM='noreply@localhost'
APP_SETUP_ORGANIZATION_NAME='Hausverwaltung Sicherungstest'
APP_SETUP_ADMIN_EMAIL='chef@example.com'
BACKUP_TARGET='s3'
BACKUP_S3_ENDPOINT='backup-s3'
BACKUP_S3_BUCKET='ot-backup'
BACKUP_S3_KEY='backup_test'
BACKUP_S3_SECRET='backup_test_secret_key'
BACKUP_S3_VERIFY_TLS='false'
OT_ASSUME_YES='yes'
EOF
# The mailpit of the install test publishes 18025; this test does not need it outside.
sed -i.bak 's/- "127.0.0.1:18025:8025"/- "127.0.0.1:18026:8025"/' "$work/test/mailpit.yml"

say "setup.sh with an S3 backup target"
output=$("$work/setup.sh" --answers "$work/answers" < /dev/null) || {
    printf '%s\n' "$output"
    fail "setup.sh"
}
printf '%s\n' "$output" | grep -q "The first full backup is on the target" || {
    printf '%s\n' "$output"
    fail "no first full backup"
}
printf '%s\n' "$output" | grep -q "Backup key" || fail "the backup key was not shown"

sql() {
    compose exec -T db psql -X -q -t -A -U ot -d opentenancy -c "$1"
}
storage() {
    compose exec -T backup sh -c ". /usr/local/lib/ot-backup/ot-backup-env.sh && rclone_env && $1"
}
kcadm() {
    compose exec -T keycloak sh -c "/opt/keycloak/bin/kcadm.sh config credentials --server http://localhost:8080/auth \
        --realm master --user admin --password \"\$KC_BOOTSTRAP_ADMIN_PASSWORD\" > /dev/null && /opt/keycloak/bin/kcadm.sh $1"
}
status_value() {
    compose exec -T backup jq -r "$1" /backup-status/status.json
}

say "Data at time T"
tenant=$(sql "select id from organization")
property=$(sql "insert into property (tenant_id, name, street, house_number, zip_code, city, created_at, updated_at)
    values ($tenant, 'Sicherungstest Ahornweg', 'Ahornweg', '5', '12345', 'Musterstadt', now(), now()) returning id")
printf 'Backup test document\n' | compose exec -T backup sh -c \
    ". /usr/local/lib/ot-backup/ot-backup-env.sh && rclone_env && rclone rcat storage:ot-documents/backup-test-document"
sql "insert into document (tenant_id, property_id, file_name, mime_type, size_bytes, sha256, storage_key, category,
    created_at, updated_at) values ($tenant, $property, 'test.txt', 'text/plain', 21, '$(printf '%064d' 0)',
    'backup-test-document', 'OTHER', now(), now())" > /dev/null
kcadm "create users -r opentenancy -s username=backup-test -s enabled=true" > /dev/null
compose exec -T backup ot-backup documents > /dev/null
sleep 2
T=$(TZ=Europe/Berlin date '+%Y-%m-%d %H:%M:%S')
t_epoch=$(date +%s)
sleep 2
sql "select pg_switch_wal()" > /dev/null

say "WAL reaches the target within 2 minutes"
tries=0
until [ "$(sql "select coalesce(extract(epoch from last_archived_time)::bigint, 0) >= $t_epoch from pg_stat_archiver")" = t ]; do
    tries=$((tries + 1))
    [ "$tries" -lt 60 ] || fail "no WAL archived after T within 2 minutes"
    sleep 2
done

say "Deletions after T"
sql "delete from document where storage_key = 'backup-test-document'" > /dev/null
storage "rclone deletefile storage:ot-documents/backup-test-document"
sql "delete from property where id = $property" > /dev/null
user_id=$(kcadm "get users -r opentenancy -q username=backup-test --fields id --format csv --noquotes")
kcadm "delete users/$user_id -r opentenancy"
compose exec -T backup ot-backup documents > /dev/null
[ -z "$(storage "rclone lsf storage:ot-documents/backup-test-document" 2>/dev/null || true)" ] || fail "document not deleted"

say "Refused restore times"
if (cd "$work" && backup/restore.sh --time "2020-01-01 00:00" --yes > /dev/null 2>&1); then
    fail "a time before the oldest backup was accepted"
fi
if (cd "$work" && backup/restore.sh --time "2099-01-01 00:00" --yes > /dev/null 2>&1); then
    fail "a time in the future was accepted"
fi

say "restore.sh --time T ($T)"
old_volume=$(sed -n "s/^OT_DB_VOLUME='\(.*\)'$/\1/p" "$work/.env")
"$work/backup/restore.sh" --time "$T" --yes || fail "restore.sh"
[ "$(sql "select name from property where id = $property")" = "Sicherungstest Ahornweg" ] || fail "property not restored"
[ "$(sql "select count(*) from document where storage_key = 'backup-test-document'")" = 1 ] || fail "document row"
[ -n "$(storage "rclone lsf storage:ot-documents/backup-test-document")" ] || fail "document file not restored"
# Keycloak answers its admin API a few seconds after it reports healthy.
tries=0
until [ -n "$(kcadm "get users -r opentenancy -q username=backup-test --fields id --format csv --noquotes" \
    2>/dev/null || true)" ]; do
    tries=$((tries + 1))
    [ "$tries" -lt 30 ] || fail "Keycloak user not restored"
    sleep 2
done
docker volume inspect "$old_volume" > /dev/null || fail "the old volume was not kept"
grep -q "^OT_DB_VOLUME_PREVIOUS='$old_volume'" "$work/.env" || fail "OT_DB_VOLUME_PREVIOUS"
curl -fsS -H 'X-Forwarded-Proto: https' http://localhost:18080/api/v1/system/version > /dev/null || fail "app after restore"

say "Monthly restore test"
compose exec -T backup ot-backup restore-test || fail "restore test"
[ "$(status_value .restoreTest.result)" = ok ] || fail "restore test status"
[ "$(status_value '.restoreTest.checks | length')" -ge 10 ] || fail "restore test checks"

say "Wrong key"
# The output of the run itself: the hourly check of the schedule may write the status file in between.
if wrong=$(compose run --rm --no-deps -T -e BACKUP_KEY=0123456789abcdef0123456789abcdef backup ot-backup check 2>&1); then
    fail "check passed with a wrong key"
fi
printf '%s\n' "$wrong" | grep -q '"job":"check","result":"key-wrong"' || fail "a wrong key was not recognized: $wrong"
compose exec -T backup ot-backup check > /dev/null || fail "check with the right key"
[ "$(status_value .repository.result)" = ok ] || fail "status after the right key"

say "Clean-up of deleted documents after the retention"
storage "printf old | rclone rcat target:deleted/2020-01-01T0000Z/old-document"
compose exec -T backup ot-backup cleanup > /dev/null
[ -z "$(storage "rclone lsf -R --files-only target:deleted/2020-01-01T0000Z" 2>/dev/null || true)" ] \
    || fail "an old deleted document was kept"
[ -n "$(storage "rclone lsf -R --files-only target:deleted" 2>/dev/null || true)" ] \
    || fail "the clean-up removed deleted documents within the retention"

say "restore.sh --cleanup"
"$work/backup/restore.sh" --cleanup --yes > /dev/null
if docker volume inspect "$old_volume" > /dev/null 2>&1; then
    fail "the old volume still exists"
fi

say "restore.sh --latest --new-machine"
sql "update property set name = 'Sicherungstest Neuer Rechner' where id = $property" > /dev/null
sql "select pg_switch_wal()" > /dev/null
sleep 5
compose exec -T backup ot-backup documents > /dev/null
current_volume=$(sed -n "s/^OT_DB_VOLUME='\(.*\)'$/\1/p" "$work/.env")
compose down > /dev/null 2>&1
for name in "$current_volume" "${OT_PROJECT}_storage-data" "${OT_PROJECT}_backup-state" "${OT_PROJECT}_backup-status" \
    "${OT_PROJECT}_pg-socket" "${OT_PROJECT}_setup-link"; do
    docker volume rm "$name" > /dev/null
done
rm -f "$work/storage/s3.json"
# The backup target lives outside the machine; in this test it is part of the project.
compose up -d --wait backup-seaweed backup-s3 > /dev/null 2>&1
"$work/backup/restore.sh" --latest --new-machine --yes || fail "restore.sh --new-machine"
[ "$(sql "select name from property where id = $property")" = "Sicherungstest Neuer Rechner" ] \
    || fail "data up to the last archived WAL"
[ -n "$(storage "rclone lsf storage:ot-documents/backup-test-document")" ] || fail "documents on the new machine"

say "Backup test passed"
