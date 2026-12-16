#!/bin/sh
# Checks of ot-backup-lib.sh (requirement 082): the folders of deleted documents for a restore and the clean-up,
# the retention, the share-on-data-disk check and the range of the restore test. Needs GNU date (runs in CI and in
# the postgres image):  infra/images/postgres/test/lib-test.sh
set -eu

here=$(cd "$(dirname "$0")" && pwd)
# shellcheck source=images/postgres/bin/ot-backup-lib.sh
. "$here/../bin/ot-backup-lib.sh"

failures=0
check() {
    if [ "$2" = "$3" ]; then
        printf 'ok: %s\n' "$1"
    else
        printf 'not ok: %s: expected [%s], got [%s]\n' "$1" "$3" "$2"
        failures=$((failures + 1))
    fi
}

folders='2026-11-20T0300Z/
2026-12-03T1430Z/
2026-12-03T1435Z/
2026-12-03T1440Z/
2027-01-10T0000Z/'

# A restore to 14:35 needs the folders from the run at 14:35 on: a document deleted at 14:33 was moved at 14:35.
check "restore to a folder time" "$(printf '%s\n' "$folders" | deleted_folders_since 2026-12-03T1435Z | tr '\n' ' ')" \
    "2026-12-03T1435Z 2026-12-03T1440Z 2027-01-10T0000Z "
check "restore between two runs" "$(printf '%s\n' "$folders" | deleted_folders_since 2026-12-03T1432Z | tr '\n' ' ')" \
    "2026-12-03T1435Z 2026-12-03T1440Z 2027-01-10T0000Z "
check "restore after the last run" "$(printf '%s\n' "$folders" | deleted_folders_since 2027-02-01T0000Z | tr '\n' ' ')" ""
check "clean-up before the cutoff" "$(printf '%s\n' "$folders" | deleted_folders_before 2026-12-03T1435Z | tr '\n' ' ')" \
    "2026-11-20T0300Z 2026-12-03T1430Z "

check "folder name in UTC" "$(deleted_folder_name 1796308500)" "2026-12-03T1435Z"
check "retention of 4 full backups is five weeks" "$(deleted_retention_days 4)" "35"
check "retention of 2 full backups" "$(deleted_retention_days 2)" "21"

same_device "$here" "$here/.." && result=same || result=different
check "a folder and its parent share the device" "$result" same
if [ -d /proc/1 ] && ! same_device /proc "$here"; then
    check "/proc is another file system" different different
fi

range() {
    within_range "$1" "$2" && echo yes || echo no
}
check "equal counts" "$(range 100 100)" yes
check "restored slightly older" "$(range 95 100)" yes
check "restored has far fewer rows" "$(range 40 100)" no
check "restored has more rows than live" "$(range 120 100)" no
check "small tables" "$(range 0 3)" yes

check "json string" "$(json_string 'a "quoted" \ value
next')" '"a \"quoted\" \\ value\nnext"'

key_problem "ERROR: [095]: unable to load info file '/pgbackrest/backup/ot/backup.info' or '...copy': CryptoError: cipher header invalid" \
    && result=yes || result=no
check "wrong key is recognized" "$result" yes
key_problem "ERROR: [039]: HTTP request failed with 503" && result=yes || result=no
check "unreachable target is not a key problem" "$result" no

[ "$failures" -eq 0 ]
