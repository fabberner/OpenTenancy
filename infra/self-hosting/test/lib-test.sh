#!/bin/sh
# Checks of lib.sh without Docker (requirement 081): a stub "docker" reports the machine. CI runs it with the
# script checks:  infra/self-hosting/test/lib-test.sh
set -eu

here=$(cd "$(dirname "$0")" && pwd)
stubs=$(mktemp -d)
trap 'rm -rf "$stubs"' EXIT

# docker STUB_MEMORY_MB STUB_ARCH STUB_COMPOSE
cat > "$stubs/docker" <<'STUB'
#!/bin/sh
case "$*" in
    "info --format {{.MemTotal}}") echo $((STUB_MEMORY_MB * 1048576)) ;;
    "info --format {{.Architecture}}") echo "$STUB_ARCH" ;;
    info) ;;
    "compose version --short") echo "$STUB_COMPOSE" ;;
    *) exit 1 ;;
esac
STUB
chmod 755 "$stubs/docker"

failures=0
# expect OK|FAIL "description" MEMORY ARCH COMPOSE [text the output must contain]
expect() {
    output=$(cd "$here/.." && PATH="$stubs:$PATH" STUB_MEMORY_MB=$3 STUB_ARCH=$4 STUB_COMPOSE=$5 \
        sh -c '. ./lib.sh && check_machine' 2>&1) && result=OK || result=FAIL
    if [ "$result" != "$1" ] || { [ -n "${6:-}" ] && ! printf '%s' "$output" | grep -q "$6"; }; then
        printf 'not ok: %s (%s): %s\n' "$2" "$result" "$output"
        failures=$((failures + 1))
    else
        printf 'ok: %s\n' "$2"
    fi
}

expect FAIL "less than 4 GB memory is refused" 2048 aarch64 2.29.1 "at least 4 GB"
expect OK "4 GB memory gives a warning" 4096 x86_64 2.29.1 "8 GB are recommended"
expect OK "8 GB memory" 8192 x86_64 2.29.1 "8192 MB memory"
expect FAIL "unsupported architecture" 8192 armv7l 2.29.1 "not supported"
expect FAIL "old Compose" 8192 x86_64 2.12.0 "too old"
expect OK "Compose v5" 8192 arm64 5.7.0

value=$(cd "$here/.." && sh -c '. ./lib.sh && random_secret')
if printf '%s' "$value" | grep -Eq '^[0-9a-f]{48}$'; then
    echo "ok: secrets have 48 hexadecimal characters"
else
    echo "not ok: secret $value"
    failures=$((failures + 1))
fi
if (cd "$here/.." && sh -c ". ./lib.sh && require_no_placeholder X ot_app_dev_only" > /dev/null 2>&1); then
    echo "not ok: placeholder accepted"
    failures=$((failures + 1))
else
    echo "ok: placeholders are refused"
fi

# Requirement 146: provider presets fill in host and port, but keep values from the answers file.
preset=$(cd "$here/.." && sh -c '. ./lib.sh && smtp_preset mailgun-eu && echo "$SMTP_HOST:$SMTP_PORT"')
if [ "$preset" = "smtp.eu.mailgun.org:587" ]; then
    echo "ok: provider preset"
else
    echo "not ok: provider preset $preset"
    failures=$((failures + 1))
fi
kept=$(cd "$here/.." && SMTP_HOST=mail.example.com SMTP_PORT=465 \
    sh -c '. ./lib.sh && smtp_preset ses-eu && echo "$SMTP_HOST:$SMTP_PORT"')
if [ "$kept" = "mail.example.com:465" ]; then
    echo "ok: preset keeps configured values"
else
    echo "not ok: preset replaced $kept"
    failures=$((failures + 1))
fi
if (cd "$here/.." && sh -c '. ./lib.sh && smtp_preset gmail' > /dev/null 2>&1); then
    echo "not ok: unknown provider accepted"
    failures=$((failures + 1))
else
    echo "ok: unknown providers are refused"
fi

# An update adds new settings with their defaults, but never the setup variables, and reports only what it added.
env_dir=$(mktemp -d)
printf "%s\n" "OT_VERSION='1'" "SMTP_HOST='mail.example.org'" > "$env_dir/.env"
printf "%s\n" "OT_VERSION='2'" "SMTP_HOST='smtp.example.org'" "APP_OCR_URL='http://ocr:8090'" \
    "APP_SETUP_ORGANIZATION_NAME='Hausverwaltung Beispiel'" "APP_SETUP_ADMIN_EMAIL='chef@example.com'" \
    "DB_PASSWORD='change-me'" > "$env_dir/.env.example"
added=$(cd "$here/.." && sh -c '. ./lib.sh && merge_env "$1/.env" "$1/.env.example" \
    "APP_SETUP_ORGANIZATION_NAME APP_SETUP_ADMIN_EMAIL"' sh "$env_dir")
if [ "$(printf '%s' "$added" | tr '\n' ' ')" = "APP_OCR_URL DB_PASSWORD" ] \
    && grep -q "^APP_OCR_URL='http://ocr:8090'$" "$env_dir/.env" \
    && grep -q "^SMTP_HOST='mail.example.org'$" "$env_dir/.env" \
    && grep -Eq "^DB_PASSWORD='[0-9a-f]{48}'$" "$env_dir/.env" \
    && ! grep -q "^APP_SETUP_" "$env_dir/.env"; then
    echo "ok: updates add new settings but not the setup variables"
else
    echo "not ok: merged settings: $added"
    cat "$env_dir/.env"
    failures=$((failures + 1))
fi
rm -rf "$env_dir"

# Requirement 206: the Compose file of the export folder is added once and taken out again.
lists=$(cd "$here/.." && sh -c '. ./lib.sh
    with_compose_file compose.yml:ports-lan.yml export-folder.yml
    with_compose_file compose.yml:export-folder.yml:own.yml export-folder.yml
    without_compose_file compose.yml:export-folder.yml:own.yml export-folder.yml
    without_compose_file compose.yml:ports-lan.yml export-folder.yml' | tr '\n' ' ')
if [ "$lists" = "compose.yml:ports-lan.yml:export-folder.yml compose.yml:export-folder.yml:own.yml compose.yml:own.yml compose.yml:ports-lan.yml " ]; then
    echo "ok: Compose file of the export folder"
else
    echo "not ok: Compose files $lists"
    failures=$((failures + 1))
fi
# shellcheck disable=SC2012 # the group number of one known folder
if [ "$(cd "$here/.." && sh -c '. ./lib.sh && group_of .')" = "$(ls -dn "$here/.." | awk '{ print $4 }')" ]; then
    echo "ok: group of a folder"
else
    echo "not ok: group of a folder"
    failures=$((failures + 1))
fi

[ "$failures" -eq 0 ]
