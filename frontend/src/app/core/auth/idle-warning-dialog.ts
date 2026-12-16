import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';

import type { IdleService } from './idle.service';

/**
 * The warning a minute before the automatic logout (requirement 113). The countdown is visible every second, but
 * announced to screen readers only when the dialog opens and at 10 seconds.
 */
@Component({
  selector: 'ot-idle-warning-dialog',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [MatDialogModule, MatButtonModule, MatIconModule, TranslocoDirective],
  host: { role: 'alertdialog' },
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ t('idle.title') }}</h2>
      <mat-dialog-content>
        <p data-testid="idle-countdown" aria-hidden="true">
          {{ t('idle.countdown', { time: time() }) }}
        </p>
        <p class="ot-visually-hidden" aria-live="assertive" data-testid="idle-announcement">
          {{ announcement() === 'start' ? t('idle.announceStart') : t('idle.announceEnd') }}
        </p>
        <p>{{ t('idle.unsaved') }}</p>
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button matButton type="button" data-testid="idle-logout" (click)="idle.logout()">
          {{ t('idle.logout') }}
        </button>
        <button matButton="filled" type="button" data-testid="idle-stay" (click)="idle.stay()">
          {{ t('idle.stay') }}
        </button>
      </mat-dialog-actions>
    </ng-container>
  `,
})
export class IdleWarningDialog {
  protected readonly idle = inject<IdleService>(MAT_DIALOG_DATA);

  /** m:ss until the logout. */
  protected readonly time = computed(() => {
    const seconds = this.idle.remaining();
    return `${Math.floor(seconds / 60)}:${String(seconds % 60).padStart(2, '0')}`;
  });

  /** Changes only twice, so screen readers do not read every second. */
  protected readonly announcement = computed(() => (this.idle.remaining() > 10 ? 'start' : 'end'));
}
