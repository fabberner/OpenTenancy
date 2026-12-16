#!/bin/sh
# Which areas a change touches (requirement 106, decision 324), for the job conditions of ci.yml. Prints
# "area=true|false" lines for $GITHUB_OUTPUT:
#   backend   backend/
#   frontend  frontend/, backend/openapi.yaml (the generated API client)
#   desktop   desktop/
#   mobile    mobile/ (apps for Android and iOS, requirement 120)
#   ios       mobile/ios/ (the iOS build on macOS, ten times the minutes; requirement 129)
#   infra     infra/ (development stack, self-hosting package, images)
#   app       backend, frontend or infra: images, end-to-end tests
#   code      anything but docs: compile, licenses
# Workflows and other shared files (.github/, root build files) count as every area. Usage:
#   changed-areas.sh BASE HEAD     the files changed between two commits (pull requests)
#   changed-areas.sh --all         everything (push to main, schedule, manual run)
#   changed-areas.sh --files       the file names from standard input (tests)
set -eu

all() {
    for area in backend frontend desktop mobile ios infra app code; do
        echo "$area=true"
    done
}

case "${1:-}" in
    --all)
        all
        exit 0
        ;;
    --files) files=$(cat) ;;
    *) files=$(git diff --name-only "$1...$2") ;;
esac

backend=false frontend=false desktop=false mobile=false ios=false infra=false
for file in $files; do
    case "$file" in
        backend/openapi.yaml) backend=true frontend=true ;;
        backend/*) backend=true ;;
        frontend/*) frontend=true ;;
        desktop/*) desktop=true ;;
        mobile/ios/*) mobile=true ios=true ;;
        mobile/*) mobile=true ;;
        infra/*) infra=true ;;
        # Documentation: only the docs workflow checks it.
        docs/* | *.md | LICENSE | NOTICE | .gitleaks.toml) : ;;
        *)
            # Workflows, scripts and anything unknown: run everything.
            all
            exit 0
            ;;
    esac
done
app=false
if [ "$backend" = true ] || [ "$frontend" = true ] || [ "$infra" = true ]; then
    app=true
fi
code=false
if [ "$app" = true ] || [ "$desktop" = true ] || [ "$mobile" = true ]; then
    code=true
fi
printf 'backend=%s\nfrontend=%s\ndesktop=%s\nmobile=%s\nios=%s\ninfra=%s\napp=%s\ncode=%s\n' \
    "$backend" "$frontend" "$desktop" "$mobile" "$ios" "$infra" "$app" "$code"
