#!/bin/sh
# A restore point by hand (requirement 084), e.g. before an update in Container Manager on a NAS without a shell
# for scripts: run it once in the DSM task scheduler, then change the version. Prints the time of the point, which
# backup/restore.sh --time accepts.
set -eu

cd "$(dirname "$0")/.."
# shellcheck source-path=SCRIPTDIR/..
. ./lib.sh

[ -f .env ] || die ".env is missing; this is not an installation folder."
name="manual-$(date -u +%Y%m%dT%H%M%SZ)"
if time=$(compose exec -T backup ot-backup restore-point "$name"); then
    printf '%s\trestore-point\t%s\t-\t%s\n' "$(date -u +%Y-%m-%dT%H:%M:%SZ)" "$name" "$time" >> update-history.log
    say "Restore point $name: $time"
    say "To go back to it: backup/restore.sh --time \"$time\""
else
    die "The restore point failed; see docker compose logs backup."
fi
