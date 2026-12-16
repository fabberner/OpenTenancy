import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { RouterLink } from '@angular/router';
import { TranslocoDirective } from '@jsverse/transloco';

import { InstallHint } from './install-hint';

export interface InstallHintData {
  /** Link to the help chapter of the reader's area. */
  readonly helpLink: string;
}

/** The steps of "Add to Home Screen" on iPhone and iPad (requirement 117, decision 346). */
@Component({
  selector: 'ot-install-hint-dialog',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [MatButtonModule, MatDialogModule, MatIconModule, RouterLink, TranslocoDirective],
  styles: `
    ol {
      margin: 0;
      padding-left: 20px;
    }
    li {
      margin-bottom: var(--ot-space-2);
    }
    a {
      color: var(--mat-sys-primary);
    }
    mat-icon {
      vertical-align: middle;
      font-size: 20px;
      width: 20px;
      height: 20px;
    }
  `,
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ t('pwa.install.title') }}</h2>
      <mat-dialog-content>
        <p>{{ t('pwa.install.intro') }}</p>
        <ol data-testid="install-hint-steps">
          <li>
            {{ t('pwa.install.stepShare') }}
            <mat-icon aria-hidden="true">ios_share</mat-icon>
          </li>
          <li>{{ t('pwa.install.stepAdd') }}</li>
          <li>{{ t('pwa.install.stepConfirm') }}</li>
        </ol>
        <p>
          <a [routerLink]="data.helpLink" mat-dialog-close>{{ t('pwa.install.help') }}</a>
        </p>
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button matButton type="button" mat-dialog-close>{{ t('pwa.install.later') }}</button>
        <button
          matButton="filled"
          type="button"
          mat-dialog-close
          data-testid="install-hint-done"
          (click)="hint.dismiss()"
        >
          {{ t('pwa.install.done') }}
        </button>
      </mat-dialog-actions>
    </ng-container>
  `,
})
export class InstallHintDialog {
  protected readonly data = inject<InstallHintData>(MAT_DIALOG_DATA);
  protected readonly hint = inject(InstallHint);
}
