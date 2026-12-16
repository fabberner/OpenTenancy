import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MAT_DIALOG_DATA, MatDialogModule } from '@angular/material/dialog';
import { TranslocoDirective } from '@jsverse/transloco';

export interface ContactExportData {
  /** Number of contacts of the filtered list. */
  readonly count: number;
  /** The user may export sensitive personal data (date of birth, nationality). */
  readonly mayIncludeSensitive: boolean;
}

export interface ContactExportChoice {
  readonly format: 'CSV' | 'XLSX';
  readonly sensitive: boolean;
}

/** Format and sensitive data of an export of the filtered contact list (requirement 045, decision 135). */
@Component({
  selector: 'ot-contact-export-dialog',
  imports: [
    FormsModule,
    MatButtonModule,
    MatButtonToggleModule,
    MatCheckboxModule,
    MatDialogModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ t('contacts.export.title') }}</h2>
      <mat-dialog-content class="content">
        <p>{{ t('contacts.export.hint', { count: data.count }) }}</p>
        <mat-button-toggle-group [(ngModel)]="choice.format" data-testid="export-format">
          <mat-button-toggle value="CSV" data-testid="export-format-CSV">CSV</mat-button-toggle>
          <mat-button-toggle value="XLSX" data-testid="export-format-XLSX">Excel</mat-button-toggle>
        </mat-button-toggle-group>
        @if (data.mayIncludeSensitive) {
          <mat-checkbox [(ngModel)]="choice.sensitive" data-testid="export-sensitive">
            {{ t('contacts.export.sensitive') }}
          </mat-checkbox>
        }
        <p class="hint">{{ t('contacts.export.privacy') }}</p>
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
        <button
          matButton="filled"
          type="button"
          data-testid="export-run"
          [mat-dialog-close]="choice"
        >
          {{ t('contacts.export.run') }}
        </button>
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .content {
      display: flex;
      flex-direction: column;
      gap: var(--ot-space-4);
      align-items: flex-start;
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class ContactExportDialog {
  protected readonly data = inject<ContactExportData>(MAT_DIALOG_DATA);
  protected readonly choice: { format: 'CSV' | 'XLSX'; sensitive: boolean } = {
    format: 'CSV',
    sensitive: false,
  };
}
