import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialog, MatDialogModule } from '@angular/material/dialog';
import { TranslocoDirective } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';

export interface ConfirmDialogData {
  readonly titleKey: string;
  readonly messageKey: string;
  readonly messageParams?: Record<string, unknown>;
  readonly confirmKey: string;
  /** Label of the other button; "Cancel" by default. */
  readonly cancelKey?: string;
  /** A second sentence below the message, e.g. what else the deletion does (requirement 216). */
  readonly extraKey?: string;
  readonly extraParams?: Record<string, unknown>;
}

/** Asks the user to confirm an action that cannot be undone, e.g. deleting. */
@Component({
  selector: 'ot-confirm-dialog',
  imports: [MatDialogModule, MatButtonModule, TranslocoDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ t(data.titleKey) }}</h2>
      <mat-dialog-content>
        {{ t(data.messageKey, data.messageParams) }}
        @if (data.extraKey) {
          <p class="extra" data-testid="confirm-extra">{{ t(data.extraKey, data.extraParams) }}</p>
        }
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button matButton type="button" [mat-dialog-close]="false" data-testid="confirm-cancel">
          {{ t(data.cancelKey ?? 'common.cancel') }}
        </button>
        <button matButton="filled" type="button" [mat-dialog-close]="true" data-testid="confirm-ok">
          {{ t(data.confirmKey) }}
        </button>
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .extra {
      margin-block: var(--ot-space-2) 0;
    }
  `,
})
export class ConfirmDialog {
  protected readonly data = inject<ConfirmDialogData>(MAT_DIALOG_DATA);
}

/** Opens the confirmation dialog; resolves to true only if the user confirmed. */
export async function confirm(dialog: MatDialog, data: ConfirmDialogData): Promise<boolean> {
  const ref = dialog.open<ConfirmDialog, ConfirmDialogData, boolean>(ConfirmDialog, { data });
  return (await firstValueFrom(ref.afterClosed())) === true;
}
