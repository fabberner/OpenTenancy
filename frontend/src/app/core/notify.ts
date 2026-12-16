import { Injectable, inject } from '@angular/core';
import { MatSnackBar, MatSnackBarRef, TextOnlySnackBar } from '@angular/material/snack-bar';

/** How long a short message stays (requirement 190, decision 555). */
export const NOTIFY_DURATION = {
  confirm: 4000,
  error: 8000,
  action: 10000,
} as const;

/**
 * Short messages at the bottom of the screen (requirement 190, decision 555): one place for their durations instead of
 * a value per page. Texts are passed translated. Confirmations stay 4 s; errors, warnings and partial successes 8 s;
 * messages with an action (e.g. "Reload") 10 s.
 */
@Injectable({ providedIn: 'root' })
export class Notify {
  private readonly snackBar = inject(MatSnackBar);

  /** Something worked: "Saved", "Copied", "3 letters written". */
  confirm(text: string): MatSnackBarRef<TextOnlySnackBar> {
    return this.snackBar.open(text, undefined, { duration: NOTIFY_DURATION.confirm });
  }

  /** Something failed or worked only in part; the text says what to do. */
  error(text: string): MatSnackBarRef<TextOnlySnackBar> {
    return this.snackBar.open(text, undefined, { duration: NOTIFY_DURATION.error });
  }

  /** A message with a button, e.g. "Reload"; subscribe to `onAction()` of the result. */
  withAction(text: string, action: string): MatSnackBarRef<TextOnlySnackBar> {
    return this.snackBar.open(text, action, { duration: NOTIFY_DURATION.action });
  }
}
