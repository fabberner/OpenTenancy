#!/bin/sh
# Update and rollback test of the self-hosting package (requirement 084), locally and in CI:
#   - version A (2000.1.1) is installed with an S3 backup target (test/backup-target.yml) and gets data;
#   - an older version is refused;
#   - update.sh to B (2000.1.2, an additional test changeset) continues with the script of B, keeps the data and
#     writes update-history.log;
#   - update.sh --rollback returns to A with the data of the restore point;
#   - an update to C (2000.1.3, a failing changeset) rolls back by itself and names the changeset.
# The tags exist only locally and are removed at the end.
# B and C are the backend image of A with one changeset and the version changed, so no second build is needed.
# Run from the repository root:  infra/self-hosting/test/update-test.sh   (KEEP=1, SKIP_BUILD=1 as install-test.sh)
set -eu

repo=$(cd "$(dirname "$0")/../../.." && pwd)
base=ot-install-test/opentenancy
base_version=0.0.0-install-test
images=ghcr.io/fabberner/opentenancy
A=2000.1.1
B=2000.1.2
C=2000.1.3
export OT_PROJECT=ot-update-test

say() {
    printf '\n==> %s\n' "$*"
}

fail() {
    printf 'FAILED: %s\n' "$*" >&2
    exit 1
}

if [ "${SKIP_BUILD:-0}" != 1 ]; then
    say "Building the images of version A"
    (cd "$repo/backend" && APP_VERSION=$base_version ./gradlew bootJar -q)
    docker build -q -f "$repo/backend/Dockerfile" --build-arg APP_VERSION="$base_version" \
        -t "$base-backend:$base_version" "$repo" > /dev/null
    docker build -q -f "$repo/frontend/Dockerfile" --build-arg APP_VERSION="$base_version" \
        -t "$base-frontend:$base_version" "$repo" > /dev/null
    docker build -q -f "$repo/infra/images/postgres/Dockerfile" --build-arg APP_VERSION="$base_version" \
        -t "$base-postgres:$base_version" "$repo" > /dev/null
    docker build -q -f "$repo/infra/images/ocr/Dockerfile" --build-arg APP_VERSION="$base_version" \
        -t "$base-ocr:$base_version" "$repo" > /dev/null
fi

say "Versions A, B and C"
build=$(mktemp -d)
work=$(mktemp -d)
compose() {
    (cd "$work" && docker compose --project-name "$OT_PROJECT" "$@")
}
cleanup() {
    status=$?
    if [ "$status" != 0 ]; then
        compose logs --no-color --tail 40 backend backup >&2 || true
    fi
    rm -rf "$build"
    for version in $A $B $C; do
        for image in frontend postgres ocr backend installer; do
            docker rmi "$images-$image:$version" > /dev/null 2>&1 || true
        done
    done
    if [ "${KEEP:-0}" = 1 ]; then
        printf '\nKept the stack in %s (project %s).\n' "$work" "$OT_PROJECT"
    else
        compose down -v --remove-orphans > /dev/null 2>&1 || true
        docker volume ls -q | grep "^${OT_PROJECT}_" | xargs -r docker volume rm > /dev/null 2>&1 || true
        rm -rf "$work"
    fi
}
trap cleanup EXIT

for version in $A $B $C; do
    for image in frontend postgres ocr; do
        docker tag "$base-$image:$base_version" "$images-$image:$version"
    done
    docker build -q -f "$repo/infra/images/installer/Dockerfile" --build-arg APP_VERSION="$version" \
        -t "$images-installer:$version" "$repo" > /dev/null
done
# The update.sh of B says that it runs: the update continues with the script of the new version.
printf 'FROM %s\nRUN sed -i "s/^say \\"Installing the files of/say \\"update.sh of the new version\\"\\n&/" /package/update.sh\n' \
    "$images-installer:$B" | docker build -q -t "$images-installer:$B" - > /dev/null
# derived VERSION [SQL]: the backend image with the version and, with SQL, one more changeset.
derived() {
    dir="$build/$1"
    mkdir -p "$dir/classes/db/changelog/changes" "$dir/META-INF"
    docker run --rm --entrypoint cat "$base-backend:$base_version" /app/META-INF/build-info.properties \
        | sed "s/^build.version=.*/build.version=$1/" > "$dir/META-INF/build-info.properties"
    if [ -z "${2:-}" ]; then
        printf 'FROM %s\nCOPY META-INF/build-info.properties /app/META-INF/build-info.properties\n' \
            "$base-backend:$base_version" > "$dir/Dockerfile"
        docker build -q -t "$images-backend:$1" "$dir" > /dev/null
        return 0
    fi
    docker run --rm --entrypoint cat "$base-backend:$base_version" /app/BOOT-INF/classes/db/changelog/db.changelog-master.xml \
        | sed 's#</databaseChangeLog>#    <include file="changes/9999-update-test.xml" relativeToChangelogFile="true"/>\n</databaseChangeLog>#' \
        > "$dir/classes/db/changelog/db.changelog-master.xml"
    cat > "$dir/classes/db/changelog/changes/9999-update-test.xml" <<EOF
<?xml version="1.0" encoding="UTF-8"?>
<databaseChangeLog xmlns="http://www.liquibase.org/xml/ns/dbchangelog"
        xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
        xsi:schemaLocation="http://www.liquibase.org/xml/ns/dbchangelog
            https://www.liquibase.org/xml/ns/dbchangelog/dbchangelog-latest.xsd">
    <changeSet id="9999-update-test" author="update-test">
        <sql splitStatements="false">$2</sql>
    </changeSet>
</databaseChangeLog>
EOF
    cat > "$dir/Dockerfile" <<EOF
FROM $base-backend:$base_version
COPY classes/ /app/BOOT-INF/classes/
COPY META-INF/build-info.properties /app/META-INF/build-info.properties
EOF
    docker build -q -t "$images-backend:$1" "$dir" > /dev/null
}
derived "$A"
derived "$B" "CREATE TABLE update_test_marker (id integer PRIMARY KEY)"
derived "$C" "SELECT 1 / 0"

say "Installing version A"
cp -R "$repo/infra/self-hosting/." "$work/"
rm -f "$work/.env"
printf '%s\n' "$A" > "$work/VERSION"
sed -i.bak 's/- "127.0.0.1:18025:8025"/- "127.0.0.1:18027:8025"/' "$work/test/mailpit.yml"
cat > "$work/answers" <<EOF
OT_IMAGES='$images'
OT_HOST='localhost'
OT_TLS_MODE='external'
OT_HTTP_PORT='18082'
OT_COMPOSE_EXTRA='test/mailpit.yml:test/backup-target.yml'
SMTP_HOST='mail'
SMTP_PORT='1025'
SMTP_USERNAME=''
SMTP_STARTTLS='false'
SMTP_FROM='noreply@localhost'
APP_SETUP_ORGANIZATION_NAME='Hausverwaltung Updatetest'
APP_SETUP_ADMIN_EMAIL='chef@example.com'
BACKUP_TARGET='s3'
BACKUP_S3_ENDPOINT='backup-s3'
BACKUP_S3_BUCKET='ot-backup'
BACKUP_S3_KEY='backup_test'
BACKUP_S3_SECRET='backup_test_secret_key'
BACKUP_S3_VERIFY_TLS='false'
OT_ASSUME_YES='yes'
EOF
"$work/setup.sh" --answers "$work/answers" < /dev/null > "$build/setup.log" 2>&1 || {
    cat "$build/setup.log"
    fail "setup.sh"
}

sql() {
    compose exec -T db psql -X -q -t -A -U ot -d opentenancy -c "$1"
}
version() {
    curl -fsS -H 'X-Forwarded-Proto: https' http://localhost:18082/api/v1/system/version \
        | sed -n 's/.*"version":"\([^"]*\)".*/\1/p'
}
[ "$(version)" = "$A" ] || fail "A is not running"
tenant=$(sql "select id from organization")
sql "insert into property (tenant_id, name, street, house_number, zip_code, city, created_at, updated_at)
    values ($tenant, 'Vor dem Update', 'Ahornweg', '5', '12345', 'Musterstadt', now(), now())" > /dev/null

# An installation from before requirement 086 has the Keycloak login page; the update sets the theme.
kcadm() {
    # shellcheck disable=SC2016 # expanded inside the container
    compose exec -T keycloak sh -c '/opt/keycloak/bin/kcadm.sh config credentials --server http://localhost:8080/auth \
        --realm master --user admin --password "$KC_BOOTSTRAP_ADMIN_PASSWORD" > /dev/null && /opt/keycloak/bin/kcadm.sh '"$1"
}
kcadm "update realms/opentenancy -s loginTheme=keycloak.v2"

# An installation from before requirement 188 migrates as the superuser: the schema belongs to ot, there is no role
# ot_owner and no OT_OWNER_PASSWORD; the update to B creates both (ADR-061).
[ "$(sql "select pg_get_userbyid(relowner) from pg_class where relname = 'property'")" = ot_owner ] \
    || fail "a new installation does not migrate as ot_owner"
sql "alter schema public owner to ot; reassign owned by ot_owner to ot; drop owned by ot_owner; drop role ot_owner" \
    > /dev/null
sed -i.bak '/^OT_OWNER_PASSWORD=/d' "$work/.env"

say "An older version is refused"
if (cd "$work" && ./update.sh 2000.1.0 --yes > /dev/null 2>&1); then
    fail "update.sh accepted an older version"
fi

say "update.sh $B"
(cd "$work" && ./update.sh "$B" --yes) > "$build/update-b.log" 2>&1 || {
    cat "$build/update-b.log"
    fail "update.sh $B"
}
grep -q "update.sh of the new version" "$build/update-b.log" || fail "the update did not continue with the script of B"
grep -q "update.sh of the new version" "$work/update.sh" || fail "the script of B was not installed"
[ "$(version)" = "$B" ] || fail "B is not running"
[ "$(sql "select count(*) from property where name = 'Vor dem Update'")" = 1 ] || fail "data lost by the update"
[ "$(sql "select to_regclass('update_test_marker') is not null")" = t ] || fail "the changeset of B did not run"
grep -q "	updated	$A	$B	" "$work/update-history.log" || fail "update-history.log"
kcadm "get realms/opentenancy --fields loginTheme" | grep -q '"opentenancy"' || fail "login theme after the update"
kcadm "get realms/opentenancy --fields displayName" | grep -q '"OpenTenancy"' || fail "realm name after the update"
grep -q '^APP_SETUP_ADMIN_EMAIL=' "$work/.env" && fail "the setup variables were not removed"
grep -q 'APP_SETUP_' "$build/update-b.log" && fail "the setup variables were reported as new settings"
[ "$(sql "select count(*) from pg_class c join pg_namespace n on n.oid = c.relnamespace
    where n.nspname = 'public' and c.relkind in ('r', 'p') and pg_get_userbyid(c.relowner) <> 'ot_owner'")" = 0 ] \
    || fail "the update did not give the schema to ot_owner"
[ "$(sql "select rolsuper from pg_roles where rolname = 'ot_owner'")" = f ] || fail "ot_owner is a superuser"
grep -q "^OT_OWNER_PASSWORD='[^c]" "$work/.env" || fail "the update did not add OT_OWNER_PASSWORD"
compose exec -T backend env | grep -q '^DB_MIGRATION_USERNAME=ot_owner$' || fail "the backend migrates as superuser"
compose exec -T backend env | grep -q "^DB_MIGRATION_PASSWORD=$(sed -n "s/^POSTGRES_PASSWORD='\(.*\)'$/\1/p" "$work/.env")$" \
    && fail "the backend has the superuser password"
[ ! -f "$work/.update-state" ] || fail "the state file was left"

say "update.sh --rollback"
sql "insert into property (tenant_id, name, street, house_number, zip_code, city, created_at, updated_at)
    values ($tenant, 'Nach dem Update', 'Ahornweg', '7', '12345', 'Musterstadt', now(), now())" > /dev/null
(cd "$work" && ./update.sh --rollback --yes) || fail "update.sh --rollback"
[ "$(version)" = "$A" ] || fail "A is not running after the rollback"
grep -q "^OT_IMAGES='$images'" "$work/.env" || fail "the image names of A are not back after the rollback"
[ "$(sql "select to_regclass('update_test_marker') is null")" = t ] || fail "the changeset of B is still there"
[ "$(sql "select count(*) from property where name = 'Vor dem Update'")" = 1 ] || fail "data before the update"
[ "$(sql "select count(*) from property where name = 'Nach dem Update'")" = 0 ] || fail "data after the update"
grep -q "	rolled-back	$B	$A	" "$work/update-history.log" || fail "update-history.log after the rollback"
(cd "$work" && backup/restore.sh --cleanup --yes > /dev/null)

say "A failing migration rolls back by itself"
if (cd "$work" && OT_UPDATE_TIMEOUT=240 ./update.sh "$C" --yes) > "$build/update-c.log" 2>&1; then
    cat "$build/update-c.log"
    fail "the update to C did not fail"
fi
grep -q "9999-update-test" "$build/update-c.log" || {
    cat "$build/update-c.log"
    fail "the failed changeset is not named"
}
[ "$(version)" = "$A" ] || fail "A is not running after the failed update"
[ "$(sql "select count(*) from property where name = 'Vor dem Update'")" = 1 ] || fail "data after the failed update"
grep -q "	failed	$A	$C	" "$work/update-history.log" || fail "update-history.log after the failure"

say "Update test passed"
