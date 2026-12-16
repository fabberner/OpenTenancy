#!/bin/sh
# Update of a self-hosted installation to a new version (requirement 084). See README.md, chapter "Updates".
#
#   ./update.sh VERSION            update, e.g. ./update.sh 2027.1.0 (only forward; skipping versions is fine)
#   ./update.sh --rollback         back to the version and data before the last update (point-in-time restore)
#   options: --dry-run (only checks), --yes (no confirmation), --without-backup (no target: no way back)
#
# Before the update the application stops and a restore point is taken; if the new version does not become healthy
# within 10 minutes, the script restores the restore point and starts the old version again. POSIX sh.
set -eu

# The script of the new version runs from its package against the installation folder (OT_INSTALL_DIR, see below).
script_dir=$(cd "$(dirname "$0")" && pwd)
cd "${OT_INSTALL_DIR:-$script_dir}"
# shellcheck source-path=SCRIPTDIR source=lib.sh
. "$script_dir/lib.sh"

ENV_FILE=.env
STATE_FILE=.update-state
HISTORY=update-history.log
KEEP=.update-backup
# Files of the package that stay; everything else comes from the new installer image.
LOCAL_FILES=".env update-history.log .update-state .update-backup storage backup/ssh"

original_args="$*"
target_version=""
rollback=no
dry_run=no
without_backup=no
OT_ANSWERS=""
while [ $# -gt 0 ]; do
    case "$1" in
        --rollback)
            rollback=yes
            shift
            ;;
        --dry-run)
            dry_run=yes
            shift
            ;;
        --without-backup)
            without_backup=yes
            shift
            ;;
        --yes)
            OT_ANSWERS=yes
            OT_ASSUME_YES=yes
            shift
            ;;
        -h | --help)
            sed -n '2,9p' "$0" | sed 's/^# \{0,1\}//'
            exit 0
            ;;
        -*) die "Unknown option: $1 (see --help)" ;;
        *)
            target_version=$1
            shift
            ;;
    esac
done

[ -f "$ENV_FILE" ] || die "$ENV_FILE is missing; this is not an installation folder."
# shellcheck disable=SC1090 # written by setup.sh
. "./$ENV_FILE"
current=$OT_VERSION

history() {
    # history RESULT FROM TO RESTORE_TIME: one line per update; versions and times only.
    printf '%s\t%s\t%s\t%s\t%s\n' "$(date -u +%Y-%m-%dT%H:%M:%SZ)" "$1" "$2" "$3" "${4:--}" >> "$HISTORY"
}

state() {
    printf 'from=%s\nto=%s\nstep=%s\nrestore_time=%s\n' "$current" "$target_version" "$1" "${restore_time:-}" \
        > "$STATE_FILE"
}

# The version the backend reports, asked inside the network (the frontend image has wget).
reported_version() {
    compose exec -T frontend wget -q -O - http://backend:8080/api/v1/system/version 2>/dev/null \
        | sed -n 's/.*"version":"\([^"]*\)".*/\1/p'
}

# Healthy within OT_UPDATE_TIMEOUT seconds (default 10 minutes) and reporting the version.
healthy_on() {
    compose up -d --wait --wait-timeout "${OT_UPDATE_TIMEOUT:-600}" > /dev/null 2>&1 \
        && [ "$(reported_version)" = "$1" ]
}

# Realms imported before requirements 086 and 089 keep the Keycloak login page and reusable refresh tokens; the update
# sets the theme of the application and single-use refresh tokens (the realm import applies only to a new installation);
# the realm shows the product name OpenTenancy (requirement 103).
login_theme() {
    [ -d keycloak-themes/opentenancy ] || return 0
    # shellcheck disable=SC2016 # expanded inside the container
    if ! compose exec -T keycloak sh -c '/opt/keycloak/bin/kcadm.sh config credentials --server http://localhost:8080/auth \
        --realm master --user admin --password "$KC_BOOTSTRAP_ADMIN_PASSWORD" > /dev/null \
        && /opt/keycloak/bin/kcadm.sh update realms/opentenancy -s loginTheme=opentenancy \
        -s revokeRefreshToken=true -s refreshTokenMaxReuse=0 -s displayName=OpenTenancy' > /dev/null 2>&1; then
        warn "The realm settings could not be updated (login theme, single-use refresh tokens, name)."
    fi
}

# The package files of a version, saved before the update so a rollback can use them again.
save_package() {
    rm -rf "${KEEP:?}/$1"
    mkdir -p "$KEEP/$1"
    for file in * .env.example; do
        case " $LOCAL_FILES " in
            *" $file "*) continue ;;
        esac
        [ -e "$file" ] && cp -R "$file" "$KEEP/$1/"
    done
    # The SSH key of the backup target stays only in backup/ssh.
    rm -rf "${KEEP:?}/$1/backup/ssh"
    # The image names of that version.
    printf '%s\n' "${images_before-${OT_IMAGES:-}}" > "$KEEP/$1.images"
    chmod 700 "$KEEP"
}

restore_package() {
    [ -d "$KEEP/$1" ] || die "The package files of version $1 are missing in $KEEP/."
    cp -R "$KEEP/$1/." .
}

# The restore to the point before the update, with the package and the version of then.
roll_back() {
    from=$1
    time=$2
    say ""
    say "Rolling back to $from (restore point $time) ..."
    restore_package "$from"
    set_env "$ENV_FILE" OT_VERSION "$from"
    if [ -s "$KEEP/$from.images" ]; then
        set_env "$ENV_FILE" OT_IMAGES "$(cat "$KEEP/$from.images")"
        OT_IMAGES=$(cat "$KEEP/$from.images")
        export OT_IMAGES
    fi
    if ! backup/restore.sh --time "$time" --yes; then
        history rollback-failed "$target_version" "$from" "$time"
        die "The rollback failed. The data of the new version is kept in the old database volume; see backup/restore.sh --help."
    fi
    history rolled-back "$target_version" "$from" "$time"
    rm -f "$STATE_FILE"
}

# --- Rollback of the last update ----------------------------------------------------------------------------------
if [ "$rollback" = yes ]; then
    if [ -f "$STATE_FILE" ]; then
        from=$(sed -n 's/^from=//p' "$STATE_FILE")
        target_version=$(sed -n 's/^to=//p' "$STATE_FILE")
        restore_time=$(sed -n 's/^restore_time=//p' "$STATE_FILE")
    else
        last=$(grep "	updated	" "$HISTORY" 2>/dev/null | tail -1 || true)
        [ -n "$last" ] || die "No update to roll back (update-history.log has none)."
        from=$(printf '%s' "$last" | cut -f3)
        target_version=$(printf '%s' "$last" | cut -f4)
        restore_time=$(printf '%s' "$last" | cut -f5)
        [ "$target_version" = "$current" ] || die "The last update was to $target_version, but $current is installed."
    fi
    if [ -z "$restore_time" ] || [ "$restore_time" = - ]; then
        die "The update to $target_version has no restore point (no backup target); no rollback is possible."
    fi
    say "Rollback from $target_version to $from: the database and the documents go back to $restore_time."
    say "Everything entered since then is lost (it stays in the old volume until backup/restore.sh --cleanup)."
    [ "$dry_run" = no ] || { say "Dry run: nothing was changed."; exit 0; }
    confirm "Roll back now?" || die "Stopped; nothing was changed."
    current=$target_version
    roll_back "$from" "$restore_time"
    say "Rolled back to $from."
    exit 0
fi

# --- Checks before the update -------------------------------------------------------------------------------------
[ -n "$target_version" ] || die "Name the version, e.g. ./update.sh 2027.1.0 (see --help)."
[ -n "$(version_key "$target_version")" ] || die "$target_version is not a version like 2027.1.0 or 2026.12.0-alpha.2."
resume=no
if [ -f "$STATE_FILE" ]; then
    if [ "$(sed -n 's/^to=//p' "$STATE_FILE")" = "$target_version" ]; then
        resume=yes
        current=$(sed -n 's/^from=//p' "$STATE_FILE")
        restore_time=$(sed -n 's/^restore_time=//p' "$STATE_FILE")
        say "An update to $target_version was interrupted; it continues now. To undo it instead: ./update.sh --rollback"
    else
        die "An update to $(sed -n 's/^to=//p' "$STATE_FILE") was interrupted; finish it or run ./update.sh --rollback."
    fi
fi
if [ "$resume" = no ]; then
    version_newer "$target_version" "$current" \
        || die "$target_version is not newer than the installed $current; only updates forward are possible."
fi
check_machine
if [ "${BACKUP_TARGET:-none}" = none ] && [ "$without_backup" = no ]; then
    die "There is no backup target, so there is no way back after the update. Set a target, or run with --without-backup."
fi
free_mb=$(df -Pk . | awk 'NR == 2 { print int($4 / 1024) }')
[ "$free_mb" -ge 5120 ] || die "Only $free_mb MB are free; the update needs 5 GB for the images and the restore point."

say "Getting version $target_version ..."
# A package handed over by the script of the previous version (below) is used again.
package=${OT_UPDATE_PACKAGE:-$(mktemp -d)}
trap 'rm -rf "$package" 2> /dev/null || true' EXIT
# The image names of the running version, kept with the restore point for a rollback.
images_before=${OT_IMAGES:-}
installer="${OT_IMAGES:-ghcr.io/fabberner/opentenancy}-installer:$target_version"
if ! docker image inspect "$installer" > /dev/null 2>&1 && ! docker pull -q "$installer" > /dev/null; then
    die "Version $target_version cannot be downloaded ($installer). Check the version and the network."
fi
docker run --rm -v "$package:/out" "$installer" > /dev/null
[ "$(cat "$package/VERSION")" = "$target_version" ] || die "The installer image has a different version."
# The update goes on with the script of the new version: it knows what that version needs (new image names, new
# steps), which this script cannot know. The installation is unchanged up to here.
if [ -z "${OT_UPDATE_HANDED_OVER:-}" ]; then
    trap - EXIT
    OT_UPDATE_HANDED_OVER=yes OT_INSTALL_DIR=$PWD OT_UPDATE_PACKAGE=$package
    export OT_UPDATE_HANDED_OVER OT_INSTALL_DIR OT_UPDATE_PACKAGE
    # shellcheck disable=SC2086 # the arguments are a version and options without spaces
    exec sh "$package/update.sh" $original_args
fi
# Own Compose files (OT_COMPOSE_EXTRA of setup.sh) are not in the package; they stay.
for file in $(printf '%s' "${COMPOSE_FILE:-compose.yml}" | tr ':' ' '); do
    if [ ! -e "$package/$file" ] && [ -e "$file" ]; then
        mkdir -p "$package/$(dirname "$file")"
        cp "$file" "$package/$file"
    fi
done
# The images of the new version, pulled before anything changes.
# Image by image: Compose 2.20 (Synology DSM 7.4) has no "pull --policy missing"; local images are not pulled.
# OT_OWNER_PASSWORD: versions from requirement 188 on need it; an older .env gets it below, before the start.
new_images=$(OT_VERSION=$target_version OT_OWNER_PASSWORD=${OT_OWNER_PASSWORD:-pending} docker compose \
    --project-name "$OT_PROJECT" --project-directory "$package" \
    --env-file "$PWD/$ENV_FILE" config --images) || die "The Compose files of $target_version are not valid."
for image in $new_images; do
    if ! docker image inspect "$image" > /dev/null 2>&1 && ! docker pull -q "$image" > /dev/null; then
        die "The image $image cannot be downloaded; nothing was changed."
    fi
done
if [ "$resume" = no ]; then
    status=$(docker ps --filter "label=com.docker.compose.project=$OT_PROJECT" \
        --format '{{.Names}} {{.Status}}' 2>/dev/null || true)
    if printf '%s\n' "$status" | grep -Eiq 'unhealthy|exited|restarting'; then
        printf '%s\n' "$status" >&2
        die "The installation is not healthy; fix it before the update (docker compose ps)."
    fi
fi

say ""
say "Update from $current to $target_version. The application is unavailable for a few minutes."
if [ "${BACKUP_TARGET:-none}" = none ]; then
    warn "Without a backup target there is no restore point and no way back."
fi
[ "$dry_run" = no ] || { say "Dry run: the checks passed, nothing was changed."; exit 0; }
confirm "Update now?" || die "Stopped; nothing was changed."

# --- Restore point ------------------------------------------------------------------------------------------------
started=$(date +%s)
state stopping
compose stop caddy frontend backend keycloak > /dev/null 2>&1 || true
if [ -z "${restore_time:-}" ] && [ "${BACKUP_TARGET:-none}" != none ]; then
    say "Taking the restore point ..."
    if ! restore_time=$(compose exec -T backup ot-backup restore-point "before-update-$target_version"); then
        compose up -d > /dev/null 2>&1 || true
        rm -f "$STATE_FILE"
        die "The restore point failed; the installation runs on with $current. See docker compose logs backup."
    fi
fi
state restore-point
save_package "$current"

# --- New package and version --------------------------------------------------------------------------------------
say "Installing the files of $target_version ..."
(cd "$package" && for file in * .env.example; do
    case " $LOCAL_FILES " in
        *" $file "*) continue ;;
    esac
    [ -e "$file" ] && cp -R "$file" "$OLDPWD/"
done)
# The first organization exists; the setup variables are no longer needed (requirement 081): they are neither added
# (nor reported as new) nor kept from an installation that still has them.
added=$(merge_env "$ENV_FILE" .env.example "APP_SETUP_ORGANIZATION_NAME APP_SETUP_ADMIN_EMAIL")
if [ -n "$added" ]; then
    say "New settings in .env (with their defaults; see .env.example):"
    printf '%s\n' "$added" | sed 's/^/    /'
fi
remove_env "$ENV_FILE" APP_SETUP_ORGANIZATION_NAME
remove_env "$ENV_FILE" APP_SETUP_ADMIN_EMAIL
# Requirement 188 (ADR-061): the owner role of the schema gets its own password, once.
owner_password=$(sed -n "s/^OT_OWNER_PASSWORD='\(.*\)'$/\1/p" "$ENV_FILE")
case "$owner_password" in
    '' | *change-me* | *dev_only*) set_env "$ENV_FILE" OT_OWNER_PASSWORD "$(random_secret)" ;;
esac
set_env "$ENV_FILE" OT_VERSION "$target_version"
if [ "${OT_IMAGES:-}" != "$images_before" ]; then
    set_env "$ENV_FILE" OT_IMAGES "$OT_IMAGES"
fi
state starting

# The migrations run as ot_owner (requirement 188, ADR-061): the database of the new version starts first and gives
# the schema to that role; idempotent, so a resumed update runs it again.
say "Preparing the database ..."
prepared=yes
if ! compose up -d --wait --wait-timeout "${OT_UPDATE_TIMEOUT:-600}" db > /dev/null 2>&1 \
    || ! compose exec -T db ot-owner-role; then
    prepared=no
    warn "The database could not be prepared (owner role ot_owner); see docker compose logs db."
fi
say "Starting $target_version (the database is migrated on start) ..."
if [ "$prepared" = yes ] && healthy_on "$target_version"; then
    login_theme
    master_realm_protection
    # The cluster of an older PostgreSQL version, kept as way back by the previous update's upgrade (requirement 102).
    compose exec -T db ot-upgrade remove-old "$started" > /dev/null 2>&1 || true
    history updated "$current" "$target_version" "${restore_time:--}"
    rm -f "$STATE_FILE"
    say ""
    say "Updated to $target_version."
    if [ -n "${restore_time:-}" ]; then
        say "If something is wrong, go back with: ./update.sh --rollback (restores $restore_time)"
    fi
    exit 0
fi

# --- Automatic rollback -------------------------------------------------------------------------------------------
[ "$prepared" = no ] || warn "$target_version did not become healthy within $((${OT_UPDATE_TIMEOUT:-600} / 60)) minutes."
failed=$(compose logs --no-color backend 2>/dev/null | grep -Eo 'ChangeSet [^ ]+ encountered an exception|Migration failed for changeset [^ ]+' \
    | tail -1 || true)
if [ -n "$failed" ]; then
    warn "Database migration: $failed"
fi
history failed "$current" "$target_version" "${restore_time:--}"
if [ -z "${restore_time:-}" ]; then
    die "There is no restore point (no backup target); the installation stays on $target_version and needs help."
fi
roll_back "$current" "$restore_time"
die "The update to $target_version failed; the installation runs on $current with the data of $restore_time."
