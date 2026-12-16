# Configuration of pgBackRest and rclone from the environment of .env (requirement 082). Sourced by ot-entrypoint and
# ot-backup. POSIX sh.
# shellcheck shell=sh

OT_BACKUP_STATE=/var/lib/ot-backup
OT_BACKUP_STATUS=/backup-status
PGBACKREST_CONF=/etc/pgbackrest/pgbackrest.conf
# The cluster of the image's major version (PGDATA of the official image).
OT_PGDATA=${PGDATA:-/var/lib/postgresql/$PG_MAJOR/docker}
OT_SOCKET=/var/run/postgresql
BACKUP_TARGET=${BACKUP_TARGET:-none}
BACKUP_RETENTION_FULL=${BACKUP_RETENTION_FULL:-4}
export PGBACKREST_CONFIG="$PGBACKREST_CONF"

# shellcheck source=images/postgres/bin/ot-backup-lib.sh
. /usr/local/lib/ot-backup/ot-backup-lib.sh

fail_config() {
    printf '{"job":"configuration","result":"failed","message":%s}\n' "$(json_string "$1")" >&2
    exit 1
}

require() {
    eval "value=\${$1:-}"
    # shellcheck disable=SC2154 # set by eval
    [ -n "$value" ] || fail_config "$1 is missing in .env (backup target $BACKUP_TARGET)."
}

# The repository path on the target; the documents lie next to it.
target_base() {
    case "$BACKUP_TARGET" in
        s3) echo "/${BACKUP_S3_PATH:-opentenancy}" ;;
        sftp) echo "${BACKUP_SFTP_PATH:-/opentenancy}" ;;
        share) echo /backup-share/opentenancy ;;
        *) echo "" ;;
    esac
}

write_pgbackrest_conf() {
    [ "$(id -u)" = 0 ] || return 0
    mkdir -p /etc/pgbackrest
    conf=$PGBACKREST_CONF.new
    umask 027
    {
        echo "[global]"
        echo "log-level-console=info"
        echo "log-level-file=off"
        echo "compress-type=zst"
        echo "start-fast=y"
        echo "process-max=2"
        echo "archive-timeout=120"
        echo "lock-path=/tmp/pgbackrest"
        echo "spool-path=$OT_BACKUP_STATE/spool"
        if [ "$BACKUP_TARGET" != none ]; then
            require BACKUP_KEY
            require_no_placeholder BACKUP_KEY "$BACKUP_KEY"
            echo "repo1-path=$(target_base)/pgbackrest"
            echo "repo1-cipher-type=aes-256-cbc"
            echo "repo1-cipher-pass=$BACKUP_KEY"
            echo "repo1-retention-full=$BACKUP_RETENTION_FULL"
        fi
        case "$BACKUP_TARGET" in
            s3)
                require BACKUP_S3_ENDPOINT
                require BACKUP_S3_BUCKET
                require BACKUP_S3_KEY
                require BACKUP_S3_SECRET
                echo "repo1-type=s3"
                echo "repo1-s3-endpoint=${BACKUP_S3_ENDPOINT%%:*}"
                case "$BACKUP_S3_ENDPOINT" in
                    *:*) echo "repo1-storage-port=${BACKUP_S3_ENDPOINT##*:}" ;;
                esac
                echo "repo1-s3-bucket=$BACKUP_S3_BUCKET"
                echo "repo1-s3-region=${BACKUP_S3_REGION:-us-east-1}"
                echo "repo1-s3-key=$BACKUP_S3_KEY"
                echo "repo1-s3-key-secret=$BACKUP_S3_SECRET"
                echo "repo1-s3-uri-style=${BACKUP_S3_URI_STYLE:-path}"
                if [ "${BACKUP_S3_VERIFY_TLS:-true}" = false ]; then
                    echo "repo1-storage-verify-tls=n"
                fi
                ;;
            sftp)
                require BACKUP_SFTP_HOST
                require BACKUP_SFTP_USER
                echo "repo1-type=sftp"
                echo "repo1-sftp-host=$BACKUP_SFTP_HOST"
                echo "repo1-sftp-host-port=${BACKUP_SFTP_PORT:-22}"
                echo "repo1-sftp-host-user=$BACKUP_SFTP_USER"
                echo "repo1-sftp-private-key-file=$OT_BACKUP_STATE/ssh/id"
                echo "repo1-sftp-host-key-check-type=accept-new"
                echo "repo1-sftp-known-host=$OT_BACKUP_STATE/ssh/known_hosts"
                ;;
            share)
                [ -d /backup-share ] || fail_config "The share is not mounted at /backup-share."
                echo "repo1-type=posix"
                ;;
            none) ;;
            *) fail_config "BACKUP_TARGET must be s3, sftp, share or none." ;;
        esac
        echo ""
        echo "[ot]"
        echo "pg1-path=$OT_PGDATA"
        echo "pg1-socket-path=$OT_SOCKET"
        echo "pg1-user=${POSTGRES_USER:-pm}"
        echo "pg1-database=${POSTGRES_DB:-opentenancy}"
    } > "$conf"
    chown root:postgres "$conf"
    chmod 640 "$conf"
    mv "$conf" "$PGBACKREST_CONF"
    umask 022
}

# State volume (status parts, spool, SSH key and known hosts) and the status volume, owned by postgres.
prepare_state() {
    [ "$(id -u)" = 0 ] || return 0
    mkdir -p "$OT_BACKUP_STATE/parts" "$OT_BACKUP_STATE/spool" "$OT_BACKUP_STATE/ssh"
    if [ -d "$OT_BACKUP_STATUS" ]; then
        chown postgres:postgres "$OT_BACKUP_STATUS"
    fi
    # The key from the package folder (mode 600 of the installer) as a copy postgres can read.
    if [ -f /run/ot-backup-ssh/id ]; then
        cp /run/ot-backup-ssh/id "$OT_BACKUP_STATE/ssh/id"
    fi
    touch "$OT_BACKUP_STATE/ssh/known_hosts"
    chown -R postgres:postgres "$OT_BACKUP_STATE"
    chmod 700 "$OT_BACKUP_STATE/ssh"
    if [ -f "$OT_BACKUP_STATE/ssh/id" ]; then
        chmod 600 "$OT_BACKUP_STATE/ssh/id"
    fi
}

# rclone remotes from the environment: "storage" is the document storage (SeaweedFS), "target" the encrypted copy
# on the backup target (rclone crypt with the backup key).
rclone_env() {
    # All remotes come from the environment; an empty file avoids the notice about a missing configuration.
    export RCLONE_CONFIG="$OT_BACKUP_STATE/rclone.conf"
    [ -f "$RCLONE_CONFIG" ] || : > "$RCLONE_CONFIG" 2>/dev/null || true
    export RCLONE_CONFIG_STORAGE_TYPE=s3
    export RCLONE_CONFIG_STORAGE_PROVIDER=Other
    export RCLONE_CONFIG_STORAGE_ENDPOINT="${DOCUMENT_STORAGE_ENDPOINT:-http://storage:8333}"
    export RCLONE_CONFIG_STORAGE_ACCESS_KEY_ID="${S3_ACCESS_KEY:-}"
    export RCLONE_CONFIG_STORAGE_SECRET_ACCESS_KEY="${S3_SECRET_KEY:-}"
    export RCLONE_CONFIG_STORAGE_FORCE_PATH_STYLE=true
    base=$(target_base)
    case "$BACKUP_TARGET" in
        s3)
            export RCLONE_CONFIG_RAW_TYPE=s3
            export RCLONE_CONFIG_RAW_PROVIDER=Other
            export RCLONE_CONFIG_RAW_ENDPOINT="https://$BACKUP_S3_ENDPOINT"
            export RCLONE_CONFIG_RAW_REGION="${BACKUP_S3_REGION:-us-east-1}"
            export RCLONE_CONFIG_RAW_ACCESS_KEY_ID="$BACKUP_S3_KEY"
            export RCLONE_CONFIG_RAW_SECRET_ACCESS_KEY="$BACKUP_S3_SECRET"
            if [ "${BACKUP_S3_URI_STYLE:-path}" = path ]; then
                export RCLONE_CONFIG_RAW_FORCE_PATH_STYLE=true
            else
                export RCLONE_CONFIG_RAW_FORCE_PATH_STYLE=false
            fi
            if [ "${BACKUP_S3_VERIFY_TLS:-true}" = false ]; then
                export RCLONE_NO_CHECK_CERTIFICATE=true
            fi
            raw="raw:$BACKUP_S3_BUCKET$base/documents"
            ;;
        sftp)
            export RCLONE_CONFIG_RAW_TYPE=sftp
            export RCLONE_CONFIG_RAW_HOST="$BACKUP_SFTP_HOST"
            export RCLONE_CONFIG_RAW_PORT="${BACKUP_SFTP_PORT:-22}"
            export RCLONE_CONFIG_RAW_USER="$BACKUP_SFTP_USER"
            export RCLONE_CONFIG_RAW_KEY_FILE="$OT_BACKUP_STATE/ssh/id"
            export RCLONE_CONFIG_RAW_KNOWN_HOSTS_FILE="$OT_BACKUP_STATE/ssh/known_hosts"
            raw="raw:$base/documents"
            ;;
        share)
            export RCLONE_CONFIG_RAW_TYPE=local
            raw="raw:$base/documents"
            ;;
        *) return 0 ;;
    esac
    export RCLONE_CONFIG_TARGET_TYPE=crypt
    export RCLONE_CONFIG_TARGET_REMOTE="$raw"
    RCLONE_CONFIG_TARGET_PASSWORD=$(rclone obscure "$BACKUP_KEY")
    export RCLONE_CONFIG_TARGET_PASSWORD
    export RCLONE_CONFIG_TARGET_FILENAME_ENCRYPTION=standard
    export RCLONE_CONFIG_TARGET_DIRECTORY_NAME_ENCRYPTION=false
}

# The job schedule (decision 252). Times in OT_TIMEZONE (TZ of the container).
render_crontab() {
    echo "# Generated by ot-entrypoint from .env (requirement 082)."
    echo "*/10 * * * * ot-backup status"
    if [ "$BACKUP_TARGET" = none ]; then
        return 0
    fi
    echo "${BACKUP_SCHEDULE_FULL:-0 2 * * 0} ot-backup full"
    echo "${BACKUP_SCHEDULE_DIFF:-0 2 * * 1-6} ot-backup diff"
    echo "${BACKUP_SCHEDULE_DOCUMENTS:-*/5 * * * *} ot-backup documents"
    echo "${BACKUP_SCHEDULE_CLEANUP:-30 3 * * *} ot-backup cleanup"
    echo "${BACKUP_SCHEDULE_CHECK:-15 * * * *} ot-backup check"
    # The first Sunday of the month (phase 14, Q13); supercronic understands "#" (n-th weekday of the month).
    echo "${BACKUP_SCHEDULE_RESTORE_TEST:-0 4 * * 0#1} ot-backup restore-test"
}

# Refuses the placeholder values of the development stack (decision 251).
require_no_placeholder() {
    lower=$(printf '%s' "$2" | tr '[:upper:]' '[:lower:]')
    case "$lower" in
        *change-me* | *dev_only*) fail_config "$1 still has a placeholder value." ;;
    esac
}
