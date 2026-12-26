# Shared functions of setup.sh and update.sh (requirement 081). POSIX sh: runs with dash, bash and the BusyBox
# shell of Synology DSM. Sourced, not executed.
# shellcheck shell=sh

# The Compose project; the install test uses its own.
OT_PROJECT=${OT_PROJECT:-opentenancy}
OT_MIN_MEMORY_MB=4096
OT_GOOD_MEMORY_MB=8192
OT_MIN_DISK_MB=10240
OT_LINK_FILE=/run/ot-setup/first-admin-link

# Synology DSM puts docker in /usr/local/bin, which is not in the path of non-interactive SSH sessions.
if ! command -v docker > /dev/null 2>&1 && [ -x /usr/local/bin/docker ]; then
    PATH="$PATH:/usr/local/bin"
    export PATH
fi

say() {
    printf '%s\n' "$*"
}

warn() {
    printf 'WARNING: %s\n' "$*" >&2
}

die() {
    printf 'ERROR: %s\n' "$*" >&2
    exit 1
}

# True when the script may ask questions (no answers file and a terminal).
interactive() {
    [ -z "${OT_ANSWERS:-}" ] && [ -t 0 ]
}

# ask VARIABLE "Question" [default]: keeps a value that is set already (answers file), else asks.
ask() {
    eval "current=\${$1:-}"
    # shellcheck disable=SC2154 # set by eval
    if [ -n "$current" ]; then
        return 0
    fi
    if ! interactive; then
        if [ -n "${3:-}" ]; then
            eval "$1=\$3"
            return 0
        fi
        die "$1 is missing in the answers file."
    fi
    if [ -n "${3:-}" ]; then
        printf '%s [%s]: ' "$2" "$3"
    else
        printf '%s: ' "$2"
    fi
    read -r answer || answer=""
    if [ -z "$answer" ]; then
        answer="${3:-}"
    fi
    eval "$1=\$answer"
}

# ask_secret VARIABLE "Question": like ask, without echo; may stay empty.
ask_secret() {
    eval "current=\${$1:-}"
    if [ -n "$current" ] || ! interactive; then
        return 0
    fi
    printf '%s: ' "$2"
    stty -echo 2>/dev/null || true
    read -r answer || answer=""
    stty echo 2>/dev/null || true
    printf '\n'
    eval "$1=\$answer"
}

# confirm "Question": yes/no, default no; without a terminal the answer is the value of OT_ASSUME_YES.
confirm() {
    if ! interactive; then
        [ "${OT_ASSUME_YES:-no}" = yes ]
        return
    fi
    printf '%s [y/N]: ' "$1"
    read -r answer || answer=""
    case "$answer" in
        y | Y | yes | j | J | ja) return 0 ;;
        *) return 1 ;;
    esac
}

# 48 hexadecimal characters (192 bits) from the kernel's random generator.
# smtp_preset PROVIDER: SMTP_HOST and SMTP_PORT of a sending service (requirement 146), unless set already.
# Providers: mailgun, mailgun-eu, brevo, mailjet, ses-eu, postmark; "other" (or empty) sets nothing.
smtp_preset() {
    case "${1:-other}" in
        mailgun) preset_host=smtp.mailgun.org ;;
        mailgun-eu) preset_host=smtp.eu.mailgun.org ;;
        brevo) preset_host=smtp-relay.brevo.com ;;
        mailjet) preset_host=in-v3.mailjet.com ;;
        ses-eu) preset_host=email-smtp.eu-central-1.amazonaws.com ;;
        postmark) preset_host=smtp.postmarkapp.com ;;
        other | "") return 0 ;;
        *) die "Unknown email provider $1 (mailgun, mailgun-eu, brevo, mailjet, ses-eu, postmark or other)." ;;
    esac
    SMTP_HOST=${SMTP_HOST:-$preset_host}
    SMTP_PORT=${SMTP_PORT:-587}
}

random_secret() {
    od -An -N24 -tx1 /dev/urandom | tr -d ' \n'
}

# Values are written in single quotes; a quote, a backslash or a line break cannot be part of them.
require_plain() {
    case "$2" in
        *"'"* | *\\* | *'
'*) die "$1 must not contain quotes, backslashes or line breaks." ;;
    esac
}

# Refuses the placeholder values of the development stack (decision 251).
require_no_placeholder() {
    lower=$(printf '%s' "$2" | tr '[:upper:]' '[:lower:]')
    case "$lower" in
        *change-me* | *dev_only*) die "$1 still has a placeholder value." ;;
    esac
}

# set_env FILE NAME VALUE: replaces or adds NAME='VALUE' and keeps the file mode 600.
set_env() {
    require_plain "$2" "$3"
    tmp="$1.tmp.$$"
    (
        umask 077
        if [ -f "$1" ]; then
            grep -v "^$2=" "$1" > "$tmp" || true
        else
            : > "$tmp"
        fi
        printf "%s='%s'\n" "$2" "$3" >> "$tmp"
    )
    mv "$tmp" "$1"
    chmod 600 "$1"
}

# remove_env FILE NAME
remove_env() {
    [ -f "$1" ] || return 0
    tmp="$1.tmp.$$"
    (
        umask 077
        grep -v "^$2=" "$1" > "$tmp" || true
    )
    mv "$tmp" "$1"
    chmod 600 "$1"
}

# with_compose_file LIST FILE: the Compose files (separated by colons) with FILE, once.
with_compose_file() {
    case ":$1:" in
        *":$2:"*) printf '%s\n' "$1" ;;
        *) printf '%s\n' "$1:$2" ;;
    esac
}

# without_compose_file LIST FILE: the Compose files without FILE.
without_compose_file() {
    printf '%s\n' "$1" | tr ':' '\n' | grep -vxF "$2" | paste -sd ':' -
}

# The number of the group a folder belongs to (GNU or BSD stat).
group_of() {
    stat -c %g "$1" 2>/dev/null || stat -f %g "$1"
}

# same_device PATH_A PATH_B: true when both are on the same file system (GNU or BSD stat).
same_device() {
    a=$(stat -c %d "$1" 2>/dev/null || stat -f %d "$1")
    b=$(stat -c %d "$2" 2>/dev/null || stat -f %d "$2")
    [ "$a" = "$b" ]
}

# The S3 identity of the document storage, from the keys in .env.
write_storage_config() {
    mkdir -p storage
    chmod 700 storage
    tmp=storage/s3.json.new
    cat > "$tmp" <<EOF
{
  "identities": [
    {
      "name": "opentenancy",
      "credentials": [{"accessKey": "$S3_ACCESS_KEY", "secretKey": "$S3_SECRET_KEY"}],
      "actions": ["Admin", "Read", "Write", "List", "Tagging"]
    }
  ]
}
EOF
    # The storage container reads the file; the folder keeps other users of the machine out.
    chmod 644 "$tmp"
    mv "$tmp" storage/s3.json
}

# A sortable key of a calendar version YYYY.MM.N[-alpha.N] (decision 250); empty for anything else. A release
# sorts after its alpha versions.
version_key() {
    printf '%s\n' "$1" | awk -F'[.-]' '
        /^[0-9]+\.[0-9]+\.[0-9]+(-alpha\.[0-9]+)?$/ {
            stage = ($4 == "alpha") ? sprintf("a%06d", $5) : "z000000"
            printf "%06d%02d%06d%s\n", $1, $2, $3, stage
        }'
}

# version_newer NEW OLD: true when NEW is a later calendar version than OLD.
version_newer() {
    new_key=$(version_key "$1")
    old_key=$(version_key "$2")
    [ -n "$new_key" ] && [ -n "$old_key" ] && awk -v a="$new_key" -v b="$old_key" 'BEGIN { exit !(a > b) }'
}

# merge_env ENV EXAMPLE [SKIP]: adds the settings of a new package version that .env does not have yet, with the default
# of .env.example, or a new secret for a placeholder; prints the names it added. SKIP lists names (separated by
# spaces) that are never added, e.g. the setup variables, which only the first installation needs.
merge_env() {
    grep -E "^[A-Z][A-Z0-9_]*=" "$2" | while IFS= read -r line; do
        name=${line%%=*}
        case " ${3:-} " in
            *" $name "*) continue ;;
        esac
        if ! grep -q "^$name=" "$1"; then
            merged=${line#*=}
            merged=${merged#\'}
            merged=${merged%\'}
            case "$merged" in
                *change-me*) merged=$(random_secret) ;;
            esac
            set_env "$1" "$name" "$merged"
            printf '%s\n' "$name"
        fi
    done
}

compose() {
    docker compose --project-name "$OT_PROJECT" "$@"
}

# The SHA-256 fingerprint of Caddy's own root certificate (TLS mode lan, requirement 119) as AA:BB:..., computed in
# the Caddy container (busybox: base64, sha256sum), so the machine needs no openssl. Empty if there is none yet.
root_fingerprint() {
    compose exec -T caddy sh -c \
        "sed '/-----/d' /data/caddy/pki/authorities/local/root.crt | base64 -d | sha256sum" 2>/dev/null \
        | cut -d' ' -f1 | tr '[:lower:]' '[:upper:]' | sed 's/../&:/g; s/:$//'
}

# Machine check (Q10): Docker and Compose v2, CPU architecture, memory, disk space.
check_machine() {
    command -v docker > /dev/null 2>&1 || die "Docker is not installed (https://docs.docker.com/engine/install/)."
    docker info > /dev/null 2>&1 \
        || die "Docker does not answer. Start it, or run this script as root or as a member of the group docker."
    version=$(docker compose version --short 2>/dev/null) \
        || die "Docker Compose v2 (docker compose) is missing."
    major=$(printf '%s' "$version" | sed 's/^v//' | cut -d. -f1)
    minor=$(printf '%s' "$version" | sed 's/^v//' | cut -d. -f2)
    if [ "$major" -lt 2 ] || { [ "$major" -eq 2 ] && [ "$minor" -lt 20 ]; }; then
        die "Docker Compose $version is too old; version 2.20 or newer is needed."
    fi
    arch=$(docker info --format '{{.Architecture}}' 2>/dev/null || uname -m)
    case "$arch" in
        x86_64 | amd64 | aarch64 | arm64) ;;
        *) die "The CPU architecture $arch is not supported (x86_64 or arm64 only)." ;;
    esac
    memory_mb=$(($(docker info --format '{{.MemTotal}}') / 1048576))
    if [ "$memory_mb" -lt "$OT_MIN_MEMORY_MB" ]; then
        die "The machine has $memory_mb MB of memory; at least 4 GB are needed (8 GB recommended)."
    elif [ "$memory_mb" -lt "$OT_GOOD_MEMORY_MB" ]; then
        warn "The machine has $memory_mb MB of memory; 8 GB are recommended."
    fi
    disk_mb=$(df -Pk . | awk 'NR == 2 { print int($4 / 1024) }')
    if [ "$disk_mb" -lt "$OT_MIN_DISK_MB" ]; then
        die "Only $disk_mb MB of disk space are free here; at least 10 GB are needed."
    fi
    say "Machine: Docker Compose $version, $arch, $memory_mb MB memory, $disk_mb MB free disk space."
}

# Whether Docker hides the address of the clients: Docker Desktop and rootless Docker hand every connection on from a
# private address, so the rule "only from private networks" (Keycloak administration) lets everybody in.
client_addresses_hidden() {
    docker info --format '{{.OperatingSystem}} {{.SecurityOptions}}' 2>/dev/null | grep -qiE 'docker desktop|rootless'
}

# True when something listens on the TCP port of this machine (best effort: ss, netstat or nothing).
port_in_use() {
    if command -v ss > /dev/null 2>&1; then
        ss -ltnH 2>/dev/null | awk '{ print $4 }' | grep -q "[:.]$1\$"
    elif command -v netstat > /dev/null 2>&1; then
        netstat -ltn 2>/dev/null | awk '{ print $4 }' | grep -q "[:.]$1\$"
    else
        return 1
    fi
}

# The IPv4 address the hostname resolves to, or nothing.
resolve_host() {
    if command -v getent > /dev/null 2>&1; then
        getent hosts "$1" | awk 'NR == 1 { print $1 }'
    elif command -v nslookup > /dev/null 2>&1; then
        nslookup "$1" 2>/dev/null | awk '/^Address/ && !/#/ { print $NF; exit }'
    fi
}

# wait_for_link TRIES: the invitation link the backend writes on the first start (requirement 081); checks every
# 2 seconds, fails after TRIES checks.
wait_for_link() {
    tries=0
    while [ "$tries" -lt "$1" ]; do
        link=$(compose exec -T backend cat "$OT_LINK_FILE" 2>/dev/null || true)
        if [ -n "$link" ]; then
            compose exec -T backend rm -f "$OT_LINK_FILE" > /dev/null 2>&1 || true
            printf '%s\n' "$link"
            return 0
        fi
        tries=$((tries + 1))
        sleep 2
    done
    return 1
}

# Brute-force protection of the master realm (requirement 188, decision 543): the realm of the Keycloak administration
# is not part of the realm import, and Keycloak creates it without protection.
master_realm_protection() {
    # shellcheck disable=SC2016 # expanded inside the container
    if ! compose exec -T keycloak sh -c '/opt/keycloak/bin/kcadm.sh config credentials --server http://localhost:8080/auth \
        --realm master --user admin --password "$KC_BOOTSTRAP_ADMIN_PASSWORD" > /dev/null \
        && /opt/keycloak/bin/kcadm.sh update realms/master -s bruteForceProtected=true -s permanentLockout=false \
        -s failureFactor=10 -s maxFailureWaitSeconds=900 -s waitIncrementSeconds=60' > /dev/null 2>&1; then
        warn "The brute-force protection of the Keycloak administration could not be switched on."
    fi
}
