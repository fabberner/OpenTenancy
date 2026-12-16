# Pure functions of the backup jobs (requirement 082), without Docker, PostgreSQL or a target; tested by
# infra/images/postgres/test/lib-test.sh. POSIX sh, sourced.
# shellcheck shell=sh

# The name of a folder for deleted documents: the time of the copy run in UTC, minutes, e.g. 2026-12-03T1435Z.
# Names sort like times.
deleted_folder_name() {
    date -u -d "@$1" +%Y-%m-%dT%H%MZ
}

# deleted_folders_since STAMP < folder list: the folders a restore to STAMP needs. A folder D holds the files
# deleted between the copy run before D and D; such a file existed at STAMP when D >= STAMP.
deleted_folders_since() {
    awk -v stamp="$1" '{ sub(/\/$/, "") } $0 != "" && $0 >= stamp'
}

# deleted_folders_before CUTOFF < folder list: the folders older than the retention, which the clean-up removes.
deleted_folders_before() {
    awk -v stamp="$1" '{ sub(/\/$/, "") } $0 != "" && $0 < stamp'
}

# Days a deleted document stays in the copy: the full backups kept plus the week of the oldest one (decision 252:
# at most five weeks with 4 full backups).
deleted_retention_days() {
    echo $((($1 + 1) * 7))
}

# same_device PATH_A PATH_B: true when both are on the same file system (a share on the data disk is refused).
same_device() {
    [ "$(stat -c %d "$1")" = "$(stat -c %d "$2")" ]
}

# within_range RESTORED LIVE: the row count of the restore test is plausible next to the live database: not more
# than 10 % (plus 5 rows) above and not less than half (minus 5 rows) of it.
within_range() {
    [ "$1" -le $(($2 + $2 / 10 + 5)) ] && [ "$1" -ge $(($2 / 2 - 5)) ]
}

# json_string VALUE: a JSON string literal (quotes, backslashes and control characters escaped).
json_string() {
    printf '%s' "$1" | awk 'BEGIN { ORS = "" } {
        gsub(/\\/, "\\\\"); gsub(/"/, "\\\""); gsub(/\t/, "\\t"); gsub(/\r/, "")
        if (NR > 1) printf "\\n"
        printf "%s", $0
    } END { }' | { printf '"'; cat; printf '"'; }
}

# key_problem OUTPUT: true when pgBackRest failed because the repository key does not match.
key_problem() {
    printf '%s' "$1" | grep -Eqi 'crypto|cipher|decrypt|unable to read .*backup\.info|file.*not.*expected format'
}
