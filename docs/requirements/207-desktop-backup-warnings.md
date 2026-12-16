# Feature: Warnings about failed backups in the desktop app

- **Status:** Approved (2026-12-14); done

## Goal
- **Today:** the desktop app (requirement 100) backs up on quit. If that fails, nobody is told: the error is dropped, and the app only warns once the last backup is 7 days old – never, if no backup ever worked. "Back up now" and a restore that fail look as if they had worked.
- **Afterwards:** every failed backup is shown with its date and the reason.

## Decision
| No. | Decision |
|---|---|
| 587 | A failed backup on quit is stored and shown at the next start, because a question while quitting could hold up the shutdown of the computer. One started by hand is shown as soon as the application is back. The warning offers to back up right away. |

## Rules
- **Reasons:** folder not reachable, not enough space, no right to write, stored password unreadable, app ended in the middle, unexpected error. The details are not shown.
- **Ended in the middle:** the failure is stored before the backup starts and removed when it worked, so switching off the computer is noticed too.
- **Next try:** after a failure the app backs up on the next quit, even if the last backup that worked is less than a day old.
- **No backup since the setup:** also warned about at start.
- **Setup:** a folder the app cannot write to is refused; a missing folder is created. Another folder starts without a last backup.
- **Missing drive:** a backup never creates the folder, so it does not end up on the disk of this computer.
- **Failed restore:** shown at once; the current data are back in their place.
- **Unfinished file:** removed when a backup fails.

## Implementation
`desktop/src/backup-status.ts` (reasons, when a backup is due, which warning), `main.ts` (`stopAndBackUp`, `backUp`, `warnAboutBackup`), page `static/backup.html`; the state is `backup.failure` in the settings of the app.

## Tests
`desktop/test/backup-status.spec.ts`, `backup.spec.ts`, `local.spec.ts` (restore) and `desktop/e2e/local.spec.ts` (folder without the right to write: by hand, on quit, and working again).
