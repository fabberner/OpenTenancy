#!/bin/sh
# Install test of the self-hosting package (requirement 081): builds the images locally, runs setup.sh without
# questions in a temporary folder (TLS mode caddy on https://localhost with Caddy's own certificate authority,
# Mailpit as SMTP server) and checks the result:
#   - only Caddy publishes ports, .env has mode 600 and no placeholder, /auth/admin is 403 for public clients behind
#     a reverse proxy, and X-Forwarded-For of clients counts only from that proxy;
#   - /device-setup with the root certificate and the iOS profile in mode lan, 404 otherwise (requirement 119);
#   - a backend restart creates no second organization or invitation;
#   - the first administrator registers, verifies the email and accepts the invitation (Playwright).
# Needs Docker, ports 80 and 443, and frontend/node_modules (npm ci). Run from the repository root:
#   infra/self-hosting/test/install-test.sh          (KEEP=1 keeps the stack, SKIP_BUILD=1 reuses the images)
# MODE=external tests the mode behind another reverse proxy instead: HTTP on port 18080 with the X-Forwarded headers
# of that proxy, without HSTS and without the browser check. MODE=lan tests the local network mode: HTTPS on port
# 18443 with Caddy's own certificate, the port in every URL, without HSTS, with the browser check.
set -eu

repo=$(cd "$(dirname "$0")/../../.." && pwd)
# The release workflow tests its candidates: OT_TEST_IMAGES, OT_TEST_VERSION (the -rc tag) and the version the
# backend reports, OT_TEST_EXPECTED_VERSION; it sets SKIP_BUILD=1.
images=${OT_TEST_IMAGES:-ot-install-test/opentenancy}
version=${OT_TEST_VERSION:-0.0.0-install-test}
expected_version=${OT_TEST_EXPECTED_VERSION:-$version}
export OT_PROJECT=ot-install-test
mode=${MODE:-caddy}
# base: where the test reaches the installation; public: the address in links, tokens and redirects.
case "$mode" in
    external)
        base=http://localhost:18080
        public=https://localhost
        ;;
    lan)
        # An IP address, as in a home network: browsers send no server name (SNI) for it.
        host=127.0.0.1
        base=https://$host:18443
        public=$base
        ;;
    *)
        base=https://localhost
        public=$base
        ;;
esac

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
    if [ "${KEEP:-0}" = 1 ]; then
        printf '\nKept the stack in %s (project %s).\n' "$work" "$OT_PROJECT"
    else
        compose down -v --remove-orphans > /dev/null 2>&1 || true
        rm -rf "$work"
    fi
}
trap cleanup EXIT

cat > "$work/answers" <<EOF
OT_IMAGES='$images'
OT_HOST='${host:-localhost}'
OT_TLS_MODE='$mode'
OT_HTTPS_PORT='18443'
OT_HTTP_PORT='18080'
OT_COMPOSE_EXTRA='test/mailpit.yml'
SMTP_HOST='mail'
SMTP_PORT='1025'
SMTP_USERNAME=''
SMTP_STARTTLS='false'
SMTP_FROM='noreply@example.com'
APP_SETUP_ORGANIZATION_NAME='Hausverwaltung Installationstest'
APP_SETUP_ADMIN_EMAIL='chef@example.com'
APP_SETUP_ADMIN_LANGUAGE='de'
# Backups are tested by test/backup-test.sh.
BACKUP_TARGET='none'
OT_ASSUME_YES='yes'
EOF

say "setup.sh --answers"
output=$("$work/setup.sh" --answers "$work/answers" < /dev/null) || {
    printf '%s\n' "$output"
    compose logs --no-color --tail 80 >&2 || true
    fail "setup.sh"
}
printf '%s\n' "$output"
link=$(printf '%s\n' "$output" | grep -o "$public/invitation?token=[A-Za-z0-9_-]*" | head -1)
[ -n "$link" ] || fail "setup.sh showed no invitation link"

say "Files and ports"
permissions=$(stat -c %a "$work/.env" 2>/dev/null || stat -f %Lp "$work/.env")
[ "$permissions" = 600 ] || fail ".env has mode $permissions"
if grep -qiE 'change-me|dev_only' "$work/.env"; then
    fail ".env contains a placeholder"
fi
published=$(docker ps --filter "label=com.docker.compose.project=$OT_PROJECT" --format '{{.Label "com.docker.compose.service"}} {{.Ports}}' \
    | grep -- '->' | awk '{ print $1 }' | sort -u | tr '\n' ' ')
[ "$published" = "caddy mail " ] || fail "services with published ports: $published"
if [ "$mode" != external ] && docker ps --filter "label=com.docker.compose.project=$OT_PROJECT" \
    --filter "label=com.docker.compose.service=caddy" --format '{{.Ports}}' | grep -qF '[::]'; then
    fail "Caddy is published on IPv6, where the client address is lost"
fi
# Each service reaches only the services it needs.
if compose exec -T frontend wget -q -T 3 -O /dev/null http://storage:8333/healthz 2>/dev/null; then
    fail "the frontend reaches the document storage"
fi
if compose exec -T caddy nc -z -w 3 db 5432 2>/dev/null; then
    fail "Caddy reaches the database"
fi
[ "$(compose exec -T backup jq -r .target /backup-status/status.json)" = none ] || fail "backup status without target"
# Requirement 188 (ADR-061): the backend migrates as ot_owner without superuser rights and has no superuser password.
[ "$(compose exec -T db psql -X -q -t -A -U ot -d opentenancy \
    -c "select pg_get_userbyid(relowner) || ',' || (select rolsuper::text from pg_roles where rolname = 'ot_owner')
        from pg_class where relname = 'property'")" = "ot_owner,false" ] || fail "the schema does not belong to ot_owner"
superuser_password=$(sed -n "s/^POSTGRES_PASSWORD='\(.*\)'$/\1/p" "$work/.env")
if compose exec -T backend env | grep -qF "$superuser_password"; then
    fail "the backend has the superuser password"
fi
if compose exec -T backend test -e /run/ot-setup/first-admin-link; then
    fail "the link file was not removed"
fi
if compose logs backend 2>&1 | grep -q 'token='; then
    fail "the invitation link is in the backend log"
fi

say "Routing and the Keycloak administration"
# In mode external the requests come as from the reverse proxy in front.
fetch() {
    curl -sk -H 'X-Forwarded-Proto: https' "$@"
}
fetch -f "$base/config.json" | grep -q "\"oidcAuthority\":\"$public/auth/realms/opentenancy\"" \
    || fail "config.json"
issuer=$(fetch -f "$base/auth/realms/opentenancy/.well-known/openid-configuration" \
    | sed 's/.*"issuer":"\([^"]*\)".*/\1/')
[ "$issuer" = "$public/auth/realms/opentenancy" ] || fail "issuer $issuer"
if [ "$mode" = external ]; then
    status=$(fetch -o /dev/null -w '%{http_code}' -H 'X-Forwarded-For: 203.0.113.7' "$base/auth/admin/")
    [ "$status" = 403 ] || fail "/auth/admin from a public address gave $status"
    status=$(fetch -o /dev/null -w '%{http_code}' -H 'X-Forwarded-For: 203.0.113.7' \
        "$base/auth/realms/master/.well-known/openid-configuration")
    [ "$status" = 403 ] || fail "the master realm from a public address gave $status"
    # Requirement 188 (ADR-059): an address the client puts in front itself does not count; the proxy appends the
    # real one.
    status=$(fetch -o /dev/null -w '%{http_code}' -H 'X-Forwarded-For: 10.0.0.1, 203.0.113.7' "$base/auth/admin/")
    [ "$status" = 403 ] || fail "/auth/admin with a forged private address gave $status"
    # Finding 5.2 of the open-source audit: the HTTP port is reachable only from this machine.
    compose port caddy 80 | grep -qx '127.0.0.1:18080' || fail "the HTTP port is not bound to 127.0.0.1"
else
    # Finding 5.2 of the open-source audit: without a reverse proxy in front, X-Forwarded-For of a client is ignored;
    # this local client stays a client of the local network.
    status=$(fetch -o /dev/null -w '%{http_code}' -H 'X-Forwarded-For: 203.0.113.7' "$base/auth/admin/")
    [ "$status" != 403 ] || fail "a client set its own address with X-Forwarded-For"
fi
# Path parameters would pass the rule for the administration, because Keycloak ignores them.
for path in '/auth/admin;x=1/master/console/' '/auth/admin%3Bx=1/master/console/' '/auth;x=1/admin/' \
    '/auth/realms/master;x=1/.well-known/openid-configuration'; do
    status=$(fetch --path-as-is -o /dev/null -w '%{http_code}' "$base$path")
    [ "$status" = 400 ] || fail "$path gave $status"
done
# Decision 543: setup switches on the brute-force protection of the master realm.
# shellcheck disable=SC2016 # expanded inside the container
compose exec -T keycloak sh -c '/opt/keycloak/bin/kcadm.sh config credentials --server http://localhost:8080/auth \
    --realm master --user admin --password "$KC_BOOTSTRAP_ADMIN_PASSWORD" > /dev/null \
    && /opt/keycloak/bin/kcadm.sh get realms/master --fields bruteForceProtected' 2>/dev/null \
    | grep -q '"bruteForceProtected" : true' || fail "the master realm has no brute-force protection"
status=$(fetch -o /dev/null -w '%{http_code}' "$base/auth/admin/")
[ "$status" != 403 ] || fail "/auth/admin from the local network gave 403"
fetch -f "$base/api/v1/system/version" | grep -q "\"$expected_version\"" || fail "version"
# Requirement 086: the login page uses the theme of the application, with its own stylesheet and no external resource.
login_page=$(fetch -f -G --data-urlencode "redirect_uri=$public/" -d client_id=ot-frontend -d response_type=code \
    -d scope=openid -d code_challenge=E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM -d code_challenge_method=S256 \
    "$base/auth/realms/opentenancy/protocol/openid-connect/auth") || fail "login page"
stylesheet=$(printf '%s' "$login_page" | grep -o '/auth/resources/[^"]*/login/opentenancy/css/opentenancy.css' \
    | head -1)
[ -n "$stylesheet" ] || fail "the login theme is not active"
fetch -f -o /dev/null "$base$stylesheet" || fail "the stylesheet of the login theme"
if printf '%s' "$login_page" | grep -Eq '(src|href)="https?://[^"]*(fonts|cdn)'; then
    fail "the login page loads external resources"
fi
if [ "$mode" = caddy ]; then
    curl -sIk "$base/" | grep -qi 'strict-transport-security' || fail "no HSTS header"
elif curl -sIk "$base/" | grep -qi 'strict-transport-security'; then
    fail "HSTS with a certificate that is not publicly trusted"
fi

say "Device setup (requirement 119)"
if [ "$mode" = lan ]; then
    fingerprint=$(curl -skf "$base/device-setup/opentenancy-root.crt" | openssl x509 -noout -fingerprint -sha256 \
        | cut -d= -f2) || fail "root certificate of /device-setup"
    [ -n "$fingerprint" ] || fail "no root certificate"
    curl -skf "$base/device-setup" | grep -q "$fingerprint" || fail "the page shows another fingerprint"
    curl -skf "$base/device-setup" | grep -q "ios-airdrop" || fail "the page lacks the AirDrop fallback for iPhones"
    printf '%s\n' "$output" | grep -q "$public/device-setup" || fail "setup.sh did not name the page"
    printf '%s\n' "$output" | grep -q "$fingerprint" || fail "setup.sh did not print the fingerprint"
    curl -skI "$base/device-setup/opentenancy.mobileconfig" | grep -qi 'content-type: application/x-apple-aspen-config' \
        || fail "type of the iOS profile"
    curl -skf -o "$work/opentenancy.mobileconfig" "$base/device-setup/opentenancy.mobileconfig" || fail "iOS profile"
    # The profile holds exactly the root certificate, as a root payload (decision 349: unsigned).
    python3 - "$work/opentenancy.mobileconfig" "$fingerprint" <<'PY' || fail "structure of the iOS profile"
import hashlib, plistlib, sys
with open(sys.argv[1], 'rb') as f:
    profile = plistlib.load(f)
assert profile['PayloadType'] == 'Configuration', profile['PayloadType']
payloads = profile['PayloadContent']
assert len(payloads) == 1, len(payloads)
root = payloads[0]
assert root['PayloadType'] == 'com.apple.security.root', root['PayloadType']
digest = hashlib.sha256(root['PayloadContent']).hexdigest().upper()
assert ':'.join(digest[i:i + 2] for i in range(0, 64, 2)) == sys.argv[2], 'another certificate'
PY
    # Only the page's own files: no way from /device-setup/ into Caddy's configuration.
    for path in /device-setup/../Caddyfile /device-setup/%2e%2e/Caddyfile /device-setup/..%2fCaddyfile; do
        if curl -sk --path-as-is "$base$path" | grep -q 'reverse_proxy'; then
            fail "$path serves the Caddy configuration"
        fi
    done
    status=$(curl -sk -o /dev/null -w '%{http_code}' "$base/device-setup/index.html")
    [ "$status" = 404 ] || fail "/device-setup/index.html gave $status"
else
    status=$(fetch -o /dev/null -w '%{http_code}' "$base/device-setup")
    [ "$status" = 404 ] || fail "/device-setup in mode $mode gave $status"
fi

say "Restart creates nothing twice"
compose restart backend > /dev/null
compose up -d --wait backend > /dev/null
counts=$(compose exec -T db psql -U ot -d opentenancy -tAc \
    "select (select count(*) from organization) || ' ' || (select count(*) from invitation)")
[ "$counts" = "1 1" ] || fail "organizations and invitations after the restart: $counts"
"$work/setup.sh" < /dev/null > /dev/null || fail "setup.sh (check and start)"
[ "$(grep -c '^POSTGRES_PASSWORD=' "$work/.env")" = 1 ] || fail ".env changed"

if [ "$mode" = external ]; then
    say "Install test passed (mode external)"
    exit 0
fi

say "First administrator in the browser"
(cd "$repo/frontend" && OT_BASE_URL="$public" OT_INVITATION_LINK="$link" MAILPIT_URL=http://localhost:18025 \
    npx playwright test -c playwright-self-hosting.config.ts) || fail "Playwright"

say "Install test passed"
