#!/bin/sh
# Installation of Property Management on your own server (requirement 081). See README.md.
#
#   ./setup.sh                    first installation (questions), or "check and start" when .env exists
#   ./setup.sh --answers FILE     the same without questions; FILE sets the variables of .env.example
#   ./setup.sh invite EMAIL       invites the first administrator again (when the first invitation expired)
#   ./setup.sh export-folder PATH folder of the automatic export, e.g. a mounted cloud storage ("off": none)
#   ./setup.sh --reset            deletes .env before the first start, to begin again
#
# POSIX sh (also the BusyBox shell of Synology DSM). Needs root or membership of the group docker.
set -eu

cd "$(dirname "$0")"
# shellcheck source-path=SCRIPTDIR
. ./lib.sh

ENV_FILE=.env

usage() {
    sed -n '2,9p' "$0" | sed 's/^# \{0,1\}//'
}

# --- Arguments ---------------------------------------------------------------------------------------------
command=install
invite_email=""
export_folder=""
OT_ANSWERS=""
while [ $# -gt 0 ]; do
    case "$1" in
        --answers)
            [ $# -ge 2 ] || die "--answers needs a file."
            OT_ANSWERS=$2
            shift 2
            ;;
        --reset)
            command=reset
            shift
            ;;
        invite)
            [ $# -ge 2 ] || die "invite needs the email address."
            command=invite
            invite_email=$2
            shift 2
            ;;
        export-folder)
            [ $# -ge 2 ] || die "export-folder needs the path of the folder, or off."
            command=export-folder
            export_folder=$2
            shift 2
            ;;
        -h | --help)
            usage
            exit 0
            ;;
        *)
            usage >&2
            die "Unknown argument: $1"
            ;;
    esac
done

installation_started() {
    docker volume inspect "${OT_DB_VOLUME:-${OT_PROJECT}_db-data}" > /dev/null 2>&1
}

load_env() {
    [ -f "$ENV_FILE" ] || die "$ENV_FILE is missing; run ./setup.sh first."
    # shellcheck disable=SC1090 # written by this script
    . "./$ENV_FILE"
}

# --- Questions of the first installation --------------------------------------------------------------------
# The answers are written by write_env, which reads them by name.
# shellcheck disable=SC2034
ask_settings() {
    say ""
    say "Address"
    ask OT_HOST "Host name of the installation (e.g. verwaltung.example.com; in mode lan the address in the local network)"
    OT_HOST=$(printf '%s' "$OT_HOST" | sed 's#^https\{0,1\}://##; s#/.*$##' | tr '[:upper:]' '[:lower:]')
    case "$OT_HOST" in
        "" | *[!a-z0-9.-]* | .* | *.) die "The host name $OT_HOST is not valid." ;;
    esac

    default_mode=caddy
    if port_in_use 80 || port_in_use 443; then
        warn "Port 80 or 443 is in use on this machine (e.g. by the NAS). Use the mode external with a free port."
        default_mode=external
    fi
    ask OT_TLS_MODE "TLS: caddy (Let's Encrypt), external (reverse proxy in front) or lan (local network only)" \
        "$default_mode"
    case "$OT_TLS_MODE" in
        caddy)
            COMPOSE_FILE=compose.yml:ports-caddy.yml
            OT_HTTP_PORT=${OT_HTTP_PORT:-8080}
            if client_addresses_hidden; then
                warn "This Docker (Docker Desktop or rootless) hides the addresses of visitors. The Keycloak administration /auth/admin is then reachable from the internet, protected by its password only. Use Docker Engine with root on Linux for an installation on the internet."
                confirm "Continue anyway?" || die "Stopped."
            fi
            address=$(resolve_host "$OT_HOST")
            if [ -z "$address" ]; then
                warn "$OT_HOST does not resolve. Let's Encrypt needs a DNS record pointing to this machine."
                confirm "Continue anyway?" || die "Stopped. Create the DNS record and run ./setup.sh again."
            else
                say "$OT_HOST resolves to $address; it must reach this machine on ports 80 and 443."
            fi
            ;;
        external)
            COMPOSE_FILE=compose.yml:ports-external.yml
            ask OT_HTTP_PORT "HTTP port for the reverse proxy" 8080
            case "$OT_HTTP_PORT" in
                "" | *[!0-9]*) die "The port $OT_HTTP_PORT is not a number." ;;
            esac
            if port_in_use "$OT_HTTP_PORT"; then
                die "Port $OT_HTTP_PORT is in use; choose another one."
            fi
            # Only the reverse proxy may name the client address (finding 5.2 of the open-source audit).
            OT_PROXY_ADDRESS=${OT_PROXY_ADDRESS-}
            if interactive && [ -z "$OT_PROXY_ADDRESS" ]; then
                printf '%s' "IP address of the reverse proxy if it runs on another machine (empty: on this machine): "
                read -r OT_PROXY_ADDRESS
            fi
            case "$OT_PROXY_ADDRESS" in
                "")
                    OT_HTTP_BIND=127.0.0.1
                    OT_TRUSTED_PROXIES=private_ranges
                    ;;
                *[!0-9a-fA-F.:]*) die "The address $OT_PROXY_ADDRESS is not an IP address." ;;
                *:*)
                    OT_HTTP_BIND=0.0.0.0
                    OT_TRUSTED_PROXIES="$OT_PROXY_ADDRESS/128"
                    ;;
                *)
                    OT_HTTP_BIND=0.0.0.0
                    OT_TRUSTED_PROXIES="$OT_PROXY_ADDRESS/32"
                    ;;
            esac
            ;;
        lan)
            # Local network only: Caddy issues its own certificate for the address; the port is part of the URLs.
            COMPOSE_FILE=compose.yml:ports-lan.yml
            OT_LAN_ADDRESS=$OT_HOST
            OT_HTTPS_PORT=${OT_HTTPS_PORT:-}
            ask OT_HTTPS_PORT "HTTPS port in the local network" 8443
            case "$OT_HTTPS_PORT" in
                "" | *[!0-9]*) die "The port $OT_HTTPS_PORT is not a number." ;;
            esac
            if port_in_use "$OT_HTTPS_PORT"; then
                die "Port $OT_HTTPS_PORT is in use; choose another one."
            fi
            OT_HOST="$OT_LAN_ADDRESS:$OT_HTTPS_PORT"
            OT_HTTP_PORT=${OT_HTTP_PORT:-8080}
            ;;
        *) die "OT_TLS_MODE must be caddy, external or lan." ;;
    esac
    # Own additions, e.g. compose.override.yml (colon-separated, relative to this folder).
    if [ -n "${OT_COMPOSE_EXTRA:-}" ]; then
        COMPOSE_FILE="$COMPOSE_FILE:$OT_COMPOSE_EXTRA"
    fi

    say ""
    say "Email (SMTP server of your provider; invitations, letters, password reset)"
    # Requirement 146: presets for common sending services; README "Sending emails" lists them.
    ask SMTP_PROVIDER "Provider (mailgun, mailgun-eu, brevo, mailjet, ses-eu, postmark, other)" other
    smtp_preset "$SMTP_PROVIDER"
    ask SMTP_HOST "SMTP server"
    ask SMTP_PORT "SMTP port (587 STARTTLS, 465 TLS)" 587
    ask SMTP_USERNAME "SMTP user (empty without login)" "-"
    if [ "$SMTP_USERNAME" = "-" ]; then
        SMTP_USERNAME=""
    fi
    ask_secret SMTP_PASSWORD "SMTP password"
    ask SMTP_FROM "Sender address" "${SMTP_USERNAME:-noreply@$OT_HOST}"
    SMTP_AUTH=false
    if [ -n "$SMTP_USERNAME" ]; then
        SMTP_AUTH=true
    fi
    SMTP_STARTTLS=${SMTP_STARTTLS:-true}
    SMTP_SSL=${SMTP_SSL:-false}
    if [ "$SMTP_PORT" = 465 ]; then
        SMTP_STARTTLS=false
        SMTP_SSL=true
    fi

    say ""
    say "Your organization and its first administrator"
    ask APP_SETUP_ORGANIZATION_NAME "Name of the organization (e.g. Hausverwaltung Müller)"
    ask APP_SETUP_ADMIN_EMAIL "Email address of the first administrator"
    case "$APP_SETUP_ADMIN_EMAIL" in
        *@*.*) ;;
        *) die "$APP_SETUP_ADMIN_EMAIL is not an email address." ;;
    esac
    ask APP_SETUP_ADMIN_LANGUAGE "Language of the organization (de or en)" de
    case "$APP_SETUP_ADMIN_LANGUAGE" in
        de | en) ;;
        *) die "The language must be de or en." ;;
    esac
    ask OT_TIMEZONE "Time zone" Europe/Berlin
    ask_backup

    OT_VERSION=${OT_VERSION:-$(cat VERSION 2>/dev/null || true)}
    [ -n "$OT_VERSION" ] || die "OT_VERSION is missing (the file VERSION of the package)."
    OT_IMAGES=${OT_IMAGES:-ghcr.io/fabberner/opentenancy}
}

# Backup target (requirement 082, Q11-Q14): S3, SFTP, a share outside the data disk, or none.
# shellcheck disable=SC2034
ask_backup() {
    say ""
    say "Backups (continuous, encrypted, outside this machine)"
    ask BACKUP_TARGET "Backup target: s3, sftp, share or none" s3
    case "$BACKUP_TARGET" in
        s3)
            ask BACKUP_S3_ENDPOINT "S3 endpoint without https:// (e.g. s3.eu-central-1.amazonaws.com)"
            BACKUP_S3_ENDPOINT=$(printf '%s' "$BACKUP_S3_ENDPOINT" | sed 's#^https\{0,1\}://##; s#/.*$##')
            ask BACKUP_S3_BUCKET "Bucket"
            ask BACKUP_S3_REGION "Region" us-east-1
            ask BACKUP_S3_KEY "Access key"
            ask_secret BACKUP_S3_SECRET "Secret key"
            [ -n "${BACKUP_S3_SECRET:-}" ] || die "The secret key of the backup target is missing."
            ask BACKUP_S3_URI_STYLE "Addressing: path or host" path
            BACKUP_S3_VERIFY_TLS=${BACKUP_S3_VERIFY_TLS:-true}
            ;;
        sftp)
            ask BACKUP_SFTP_HOST "SFTP server"
            ask BACKUP_SFTP_PORT "SFTP port" 22
            ask BACKUP_SFTP_USER "SFTP user"
            ask BACKUP_SFTP_PATH "Folder on the server" /opentenancy
            ask BACKUP_SFTP_KEY_FILE "Private SSH key file for the server (no passphrase)"
            [ -f "$BACKUP_SFTP_KEY_FILE" ] || die "The key file $BACKUP_SFTP_KEY_FILE does not exist."
            ;;
        share)
            ask BACKUP_SHARE_PATH "Mounted share (absolute path, e.g. /mnt/backup)"
            case "$BACKUP_SHARE_PATH" in
                /*) ;;
                *) die "The share must be an absolute path." ;;
            esac
            [ -d "$BACKUP_SHARE_PATH" ] || die "$BACKUP_SHARE_PATH does not exist or is not mounted."
            docker_root=$(docker info --format '{{.DockerRootDir}}' 2>/dev/null || true)
            if [ -n "$docker_root" ] && [ -e "$docker_root" ] && same_device "$BACKUP_SHARE_PATH" "$docker_root"; then
                die "$BACKUP_SHARE_PATH is on the same disk as the data ($docker_root); a backup there is lost with it."
            fi
            COMPOSE_FILE="$COMPOSE_FILE:backup-share.yml"
            ;;
        none)
            warn "Without a backup target nothing is backed up. A broken disk loses all data."
            warn "The application shows a red warning to administrators until a target is set."
            confirm "Continue without backups?" || die "Stopped. Run ./setup.sh again and choose a target."
            ;;
        *) die "The backup target must be s3, sftp, share or none." ;;
    esac
    BACKUP_RETENTION_FULL=${BACKUP_RETENTION_FULL:-4}
    case "$BACKUP_RETENTION_FULL" in
        "" | *[!0-9]*) die "BACKUP_RETENTION_FULL must be a number." ;;
    esac
}

write_env() {
    OT_DB_VOLUME="${OT_PROJECT}_db-data"
    # Text recognition is on unless switched off beforehand (requirement 168).
    COMPOSE_PROFILES=${COMPOSE_PROFILES-ocr}
    APP_OCR_URL=${APP_OCR_URL-http://ocr:8090}
    for name in OT_VERSION OT_IMAGES OT_HOST OT_TLS_MODE OT_HTTP_PORT OT_HTTPS_PORT OT_LAN_ADDRESS COMPOSE_FILE \
        OT_PROXY_ADDRESS OT_HTTP_BIND OT_TRUSTED_PROXIES \
        OT_TIMEZONE \
        SMTP_HOST SMTP_PORT SMTP_USERNAME SMTP_PASSWORD SMTP_AUTH SMTP_STARTTLS SMTP_SSL SMTP_FROM \
        APP_SETUP_ORGANIZATION_NAME APP_SETUP_ADMIN_EMAIL APP_SETUP_ADMIN_LANGUAGE OT_DB_VOLUME \
        BACKUP_TARGET BACKUP_RETENTION_FULL BACKUP_S3_ENDPOINT BACKUP_S3_BUCKET BACKUP_S3_REGION BACKUP_S3_KEY \
        BACKUP_S3_SECRET BACKUP_S3_URI_STYLE BACKUP_S3_VERIFY_TLS BACKUP_SFTP_HOST BACKUP_SFTP_PORT BACKUP_SFTP_USER \
        BACKUP_SFTP_PATH BACKUP_SHARE_PATH COMPOSE_PROFILES APP_OCR_URL; do
        eval "value=\${$name:-}"
        # shellcheck disable=SC2154 # set by eval
        require_plain "$name" "$value"
        require_no_placeholder "$name" "$value"
    done
    tmp="$ENV_FILE.new"
    (
        umask 077
        {
            say "# Written by setup.sh on $(date -u +%Y-%m-%d); see .env.example for every setting."
            for name in OT_VERSION OT_IMAGES OT_HOST OT_TLS_MODE OT_HTTP_PORT OT_HTTPS_PORT OT_LAN_ADDRESS COMPOSE_FILE \
        OT_PROXY_ADDRESS OT_HTTP_BIND OT_TRUSTED_PROXIES \
        OT_TIMEZONE \
                SMTP_HOST SMTP_PORT SMTP_USERNAME SMTP_PASSWORD SMTP_AUTH SMTP_STARTTLS SMTP_SSL SMTP_FROM \
                APP_SETUP_ORGANIZATION_NAME APP_SETUP_ADMIN_EMAIL APP_SETUP_ADMIN_LANGUAGE OT_DB_VOLUME \
        BACKUP_TARGET BACKUP_RETENTION_FULL BACKUP_S3_ENDPOINT BACKUP_S3_BUCKET BACKUP_S3_REGION BACKUP_S3_KEY \
        BACKUP_S3_SECRET BACKUP_S3_URI_STYLE BACKUP_S3_VERIFY_TLS BACKUP_SFTP_HOST BACKUP_SFTP_PORT BACKUP_SFTP_USER \
        BACKUP_SFTP_PATH BACKUP_SHARE_PATH COMPOSE_PROFILES APP_OCR_URL; do
                eval "value=\${$name:-}"
                printf "%s='%s'\n" "$name" "$value"
            done
            # Secrets: generated once, never again for this installation.
            for name in POSTGRES_PASSWORD OT_APP_PASSWORD OT_OWNER_PASSWORD KEYCLOAK_DB_PASSWORD \
                KEYCLOAK_ADMIN_PASSWORD S3_ACCESS_KEY S3_SECRET_KEY BACKUP_KEY APP_SECRET_KEY; do
                printf "%s='%s'\n" "$name" "$(random_secret)"
            done
        } > "$tmp"
    )
    mv "$tmp" "$ENV_FILE"
    chmod 600 "$ENV_FILE"
}

start() {
    say ""
    say "Starting (the first start downloads the images and takes a few minutes) ..."
    if ! compose up -d --wait --wait-timeout 600; then
        compose ps >&2 || true
        die "The start failed. Check the network and the logs: docker compose logs"
    fi
    master_realm_protection
}

# show_link TRIES
show_link() {
    if link=$(wait_for_link "$1"); then
        say ""
        say "Invitation of the first administrator ($APP_SETUP_ADMIN_EMAIL), shown only now:"
        say ""
        say "    $link"
        say ""
        say "It was also sent by email. Open it, register and accept the invitation (valid for 7 days)."
    elif [ "$1" -gt 1 ]; then
        warn "No new invitation link. The organization has an administrator or an open invitation already."
    fi
}

# The SSH key of the SFTP target, as a copy in the package folder (mounted read-only into the containers).
write_backup_key_file() {
    mkdir -p backup/ssh
    chmod 700 backup/ssh
    if [ "${BACKUP_TARGET:-none}" = sftp ] && [ -n "${BACKUP_SFTP_KEY_FILE:-}" ]; then
        cp "$BACKUP_SFTP_KEY_FILE" backup/ssh/id
        chmod 600 backup/ssh/id
    fi
}

# Waits for the first full backup (requirement 082) and shows the backup key once (Q14).
finish_backup() {
    if [ "$BACKUP_TARGET" = none ]; then
        warn "No backups (BACKUP_TARGET=none)."
        return 0
    fi
    say ""
    say "Waiting for the first full backup ..."
    tries=0
    while [ "$tries" -lt 150 ]; do
        if compose exec -T backup jq -e '.fullBackup.result == "ok"' /backup-status/status.json \
            > /dev/null 2>&1; then
            break
        fi
        tries=$((tries + 1))
        sleep 4
    done
    if [ "$tries" -ge 150 ]; then
        warn "The first full backup is not finished; check: docker compose logs backup"
    else
        say "The first full backup is on the target ($BACKUP_TARGET)."
    fi
    say ""
    say "Backup key – without it no backup can be restored after the machine is lost. Write it down or keep it in a"
    say "password manager, separate from this machine (it is also in .env as BACKUP_KEY):"
    say ""
    say "    $BACKUP_KEY"
    say ""
    if interactive; then
        expected=$(printf '%s' "$BACKUP_KEY" | tail -c 6)
        while :; do
            printf 'To confirm, type the last 6 characters of the key: '
            read -r answer || answer=""
            [ "$answer" = "$expected" ] && break
            warn "That does not match."
        done
    fi
}

check_env() {
    for name in POSTGRES_PASSWORD OT_APP_PASSWORD OT_OWNER_PASSWORD KEYCLOAK_DB_PASSWORD KEYCLOAK_ADMIN_PASSWORD \
        S3_ACCESS_KEY S3_SECRET_KEY SMTP_PASSWORD BACKUP_KEY; do
        eval "value=\${$name:-}"
        require_no_placeholder "$name" "$value"
    done
    mode=$(stat -c %a "$ENV_FILE" 2>/dev/null || stat -f %Lp "$ENV_FILE")
    if [ "$mode" != 600 ]; then
        warn "$ENV_FILE had mode $mode; set to 600."
        chmod 600 "$ENV_FILE"
    fi
}

# The folder of the automatic export (requirement 206), mounted into the backend by export-folder.yml.
set_export_folder() {
    if [ "$1" = off ]; then
        set_env "$ENV_FILE" COMPOSE_FILE "$(without_compose_file "$COMPOSE_FILE" export-folder.yml)"
        set_env "$ENV_FILE" OT_EXPORT_DIR ""
        compose up -d --wait backend || die "The backend did not start; see docker compose logs backend."
        say "The automatic export has no folder any more. The files written so far stay."
        return 0
    fi
    case "$1" in
        *:*) die "The path of the folder must not contain a colon." ;;
        /*) ;;
        *) die "The folder must be an absolute path." ;;
    esac
    [ -d "$1" ] || die "$1 does not exist or is not mounted."
    set_env "$ENV_FILE" OT_EXPORT_DIR "$1"
    set_env "$ENV_FILE" OT_EXPORT_GID "$(group_of "$1")"
    set_env "$ENV_FILE" COMPOSE_FILE "$(with_compose_file "$COMPOSE_FILE" export-folder.yml)"
    compose up -d --wait backend || die "The backend did not start; see docker compose logs backend."
    if ! compose exec -T backend test -w /export; then
        warn "The application cannot write to $1."
        warn "Allow the group of the folder to write, then run this command again:  chmod g+w '$1'"
        warn "For a network drive set the group and its rights in the mount options (README, Automatic export)."
        exit 1
    fi
    say "The automatic export can use $1."
    say "Switch it on in the application: Settings > Organization > Export and import data."
}

# --- Commands ----------------------------------------------------------------------------------------------
case "$command" in
    reset)
        if [ -f "$ENV_FILE" ]; then
            load_env
        fi
        installation_started && die "The installation was started already; --reset would lose its secrets."
        rm -f "$ENV_FILE" storage/s3.json backup/ssh/id
        say "Removed $ENV_FILE. Run ./setup.sh to begin again."
        ;;
    invite)
        load_env
        check_env
        require_plain APP_SETUP_ADMIN_EMAIL "$invite_email"
        case "$invite_email" in
            *@*.*) ;;
            *) die "$invite_email is not an email address." ;;
        esac
        set_env "$ENV_FILE" APP_SETUP_ADMIN_EMAIL "$invite_email"
        APP_SETUP_ADMIN_EMAIL=$invite_email
        # The backend invites on start while the organization has no administrator and no open invitation.
        compose up -d --wait --force-recreate backend
        show_link 60
        ;;
    export-folder)
        load_env
        check_env
        set_export_folder "$export_folder"
        ;;
    install)
        if [ -n "$OT_ANSWERS" ]; then
            [ -f "$OT_ANSWERS" ] || die "The answers file $OT_ANSWERS does not exist."
            # shellcheck disable=SC1090 # the operator's file
            . "$OT_ANSWERS"
        fi
        check_machine
        if [ -f "$ENV_FILE" ]; then
            say "$ENV_FILE exists: checking and starting the installation (no new secrets)."
            load_env
            check_env
            start
            show_link 1
        else
            ask_settings
            write_env
            load_env
            write_storage_config
            write_backup_key_file
            say "Wrote $ENV_FILE (mode 600) with new secrets. Keep a copy in a safe place."
            start
            show_link 60
            finish_backup
        fi
        say ""
        say "Done: https://$OT_HOST"
        if [ "$OT_TLS_MODE" = external ]; then
            if [ -n "$OT_PROXY_ADDRESS" ]; then
                say "Forward https://$OT_HOST of your reverse proxy ($OT_PROXY_ADDRESS) to port $OT_HTTP_PORT of this machine."
            else
                say "Forward https://$OT_HOST of your reverse proxy to http://127.0.0.1:$OT_HTTP_PORT."
            fi
        elif [ "$OT_TLS_MODE" = lan ]; then
            say "The certificate is Caddy's own: the browser warns once, or trust caddy-root.crt (README, mode lan)."
            # Requirement 119: phones and tablets trust the installation through its page /device-setup.
            say "Phones and tablets: open https://$OT_HOST/device-setup and compare the fingerprint of the root certificate:"
            say "    $(root_fingerprint)"
        fi
        say "Keycloak console (local network only): https://$OT_HOST/auth/admin, user admin, password in $ENV_FILE."
        ;;
esac
