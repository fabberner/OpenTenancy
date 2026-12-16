#!/bin/sh
# Test of changed-areas.sh (requirement 106): which CI areas a set of changed files switches on.
set -eu

script=$(dirname "$0")/changed-areas.sh
failures=0

check() {
    # check "description" "expected area=value ..." files...
    description=$1
    expected=$2
    shift 2
    actual=$(printf '%s\n' "$@" | "$script" --files | tr '\n' ' ')
    for pair in $expected; do
        case " $actual" in
            *" $pair "*) ;;
            *)
                printf 'FAILED: %s: expected %s, got %s\n' "$description" "$pair" "$actual" >&2
                failures=$((failures + 1))
                ;;
        esac
    done
    printf 'ok: %s\n' "$description"
}

check "docs only run nothing" "backend=false frontend=false desktop=false mobile=false infra=false app=false code=false" \
    docs/roadmap.md README.md
check "frontend only" "frontend=true backend=false app=true code=true desktop=false" \
    frontend/src/app/app.ts
check "the OpenAPI specification is frontend too" "backend=true frontend=true" backend/openapi.yaml
check "What's new is frontend" "frontend=true backend=false" frontend/public/help-content/de/whats-new.md
check "desktop only" "desktop=true code=true app=false backend=false mobile=false" desktop/src/main.ts
check "mobile only, without iOS" "mobile=true ios=false code=true app=false desktop=false" mobile/src/start.ts
check "the iOS app" "mobile=true ios=true code=true app=false" mobile/ios/App/App/SceneDelegate.swift
check "infra is part of the app" "infra=true app=true code=true backend=false" infra/self-hosting/update.sh
check "a workflow runs everything" "backend=true frontend=true desktop=true mobile=true ios=true infra=true" \
    .github/workflows/ci.yml docs/roadmap.md
check "an unknown file runs everything" "backend=true desktop=true" .nvmrc
[ "$("$script" --all | grep -c '=true$')" = 8 ] || {
    echo "FAILED: --all" >&2
    failures=$((failures + 1))
}

[ "$failures" = 0 ] || exit 1
echo "changed-areas: all checks passed"
