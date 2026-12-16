#!/bin/sh
# Restore of a self-hosted installation from its backups (requirement 082). See README.md, chapter "Restore".
#
#   backup/restore.sh --time "2026-12-03 14:32"   database and documents as at that time (time zone OT_TIMEZONE)
#   backup/restore.sh --latest                    up to the last archived change
#   backup/restore.sh --latest --new-machine      on a new machine with the old .env (and this package)
#   backup/restore.sh --cleanup                   removes the database volume from before the last restore
#   options: --dry-run (only show what would happen), --yes (no confirmation)
#
# The database is restored into a new volume; the old one is kept until --cleanup. POSIX sh.
set -eu

cd "$(dirname "$0")/.."
# shellcheck source-path=SCRIPTDIR/..
. ./lib.sh

ENV_FILE=.env
time_label=""
new_machine=no
dry_run=no
cleanup=no
OT_ANSWERS=""
while [ $# -gt 0 ]; do
    case "$1" in
        --time)
            [ $# -ge 2 ] || die "--time needs a time like \"2026-12-03 14:32\"."
            time_label=$2
            shift 2
            ;;
        --latest)
            time_label=latest
            shift
            ;;
        --new-machine)
            new_machine=yes
            shift
            ;;
        --dry-run)
            dry_run=yes
            shift
            ;;
        --cleanup)
            cleanup=yes
            shift
            ;;
        --yes)
            OT_ANSWERS=yes
            OT_ASSUME_YES=yes
            shift
            ;;
        -h | --help)
            sed -n '2,10p' "$0" | sed 's/^# \{0,1\}//'
            exit 0
            ;;
        *) die "Unknown argument: $1 (see --help)" ;;
    esac
done

[ -f "$ENV_FILE" ] || die "$ENV_FILE is missing. On a new machine copy the .env of the old installation here first."
# shellcheck disable=SC1090 # written by setup.sh
. "./$ENV_FILE"
[ "${BACKUP_TARGET:-none}" != none ] || die "This installation has no backup target (BACKUP_TARGET=none)."

if [ "$cleanup" = yes ]; then
    previous=${OT_DB_VOLUME_PREVIOUS:-}
    [ -n "$previous" ] || die "There is no database volume from before a restore."
    say "Removes the database volume $previous from before the last restore. Its data cannot be recovered after this."
    confirm "Remove it?" || die "Stopped; nothing was removed."
    docker volume rm "$previous" > /dev/null
    remove_env "$ENV_FILE" OT_DB_VOLUME_PREVIOUS
    say "Removed $previous."
    exit 0
fi

[ -n "$time_label" ] || die "Choose --time \"YYYY-MM-DD HH:MM\" or --latest (see --help)."
if [ -f .update-running ]; then
    die "An update is running; restore after it finished."
fi
check_machine
# The data directory of the image's PostgreSQL major version (requirement 102).
# shellcheck disable=SC2016 # $PG_MAJOR is expanded in the container
pg_major=$(compose run --rm --no-deps -T --entrypoint sh backup -c 'printf %s "$PG_MAJOR"')
[ -n "$pg_major" ] || die "The database image does not name its PostgreSQL version."

if [ "$new_machine" = yes ]; then
    # An empty volume is fine (Compose 2.20 creates all volumes of the project when one service starts).
    if docker volume inspect "$OT_DB_VOLUME" > /dev/null 2>&1 \
        && ! compose run --rm --no-deps -T --entrypoint sh backup -c \
            "test ! -e /var/lib/postgresql/$pg_major/docker/PG_VERSION" > /dev/null 2>&1; then
        die "This machine has a database already ($OT_DB_VOLUME); --new-machine is for an empty machine."
    fi
    if [ ! -f storage/s3.json ]; then
        write_storage_config
    fi
    mkdir -p backup/ssh
fi

# The time must lie between the oldest backup and now.
if ! message=$(compose run --rm --no-deps -T backup ot-backup validate-time "$time_label" 2>&1); then
    die "$(printf '%s\n' "$message" | tail -1)"
fi

volume="${OT_PROJECT}_db-data-$(date -u +%Y%m%d%H%M%S)"
if [ "$new_machine" = yes ]; then
    volume=$OT_DB_VOLUME
fi
say "Restore of the installation $OT_HOST to: $time_label ($OT_TIMEZONE)"
say "  1. stop the application, Keycloak, the backup jobs and the database"
say "  2. restore the database into the new volume $volume"
if [ "$new_machine" = no ]; then
    say "     (the current volume $OT_DB_VOLUME is kept until backup/restore.sh --cleanup)"
fi
say "  3. copy the documents of that time back from the backup target ($BACKUP_TARGET)"
say "  4. start everything, check health and take a new full backup"
say "Changes after that time are lost (they stay in the old volume until --cleanup)."
if [ "$dry_run" = yes ]; then
    say "Dry run: nothing was changed."
    exit 0
fi
confirm "Restore now?" || die "Stopped; nothing was changed."

say ""
say "Stopping ..."
compose stop backend keycloak backup db > /dev/null 2>&1 || true

say "Restoring the database ..."
docker volume create "$volume" > /dev/null
compose run --rm --no-deps -T -v "$volume:/restore" --entrypoint sh backup -c \
    "mkdir -p /restore/$pg_major/docker && chown -R postgres:postgres /restore && chmod 700 /restore/$pg_major/docker"
if ! compose run --rm --no-deps -T -v "$volume:/restore" backup ot-backup restore-db "/restore/$pg_major/docker" \
    "$time_label"; then
    if [ "$new_machine" = no ]; then
        docker volume rm "$volume" > /dev/null 2>&1 || true
        compose up -d > /dev/null 2>&1 || true
        die "The restore failed; the installation runs on with the unchanged database."
    fi
    die "The restore failed."
fi
if [ "$new_machine" = no ]; then
    set_env "$ENV_FILE" OT_DB_VOLUME_PREVIOUS "$OT_DB_VOLUME"
    set_env "$ENV_FILE" OT_DB_VOLUME "$volume"
    # Compose before 2.2x (Synology DSM 7.4) does not notice the changed volume name and would start the old
    # containers on the old volume; removed containers are created again with the new one. Volumes stay.
    compose rm -f -s backend keycloak backup db > /dev/null 2>&1 || true
fi

say "Starting the database (it replays the archived changes up to the time) ..."
compose up -d --wait --wait-timeout 1800 db storage
# A backup from before requirement 188 has the schema of the superuser; the migrations run as ot_owner (ADR-061).
compose exec -T db ot-owner-role || die "The owner role could not be set up; see docker compose logs db."

say "Restoring the documents ..."
compose run --rm --no-deps -T backup ot-backup restore-documents "$time_label"

say "Starting the installation ..."
compose up -d --wait --wait-timeout 900
say "Taking a new full backup ..."
compose exec -T backup ot-backup full > /dev/null || warn "The full backup failed; see docker compose logs backup."

say ""
say "Restored to $time_label: https://$OT_HOST"
if [ "$new_machine" = no ]; then
    say "Check the data. Then remove the old database volume with: backup/restore.sh --cleanup"
fi
