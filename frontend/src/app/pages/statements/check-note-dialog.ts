import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { FormControl, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { TranslocoDirective } from '@jsverse/transloco';

/** Accepting an error of the completeness check needs a note (requirement 148). */
export interface CheckNoteData {
  readonly accept: true;
}

/**
 * Marks a plausibility warning as checked with an optional note (requirement 076), or accepts an error of the
 * completeness check with a required note (requirement 148); closes with the note.
 */
@Component({
  selector: 'ot-check-note-dialog',
  imports: [
    ReactiveFormsModule,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; read: 'statements.plausibility'">
      <h2 mat-dialog-title>
        {{ accept ? t('acceptTitle') : t('markTitle') }}
      </h2>
      <mat-dialog-content>
        <p class="hint">{{ accept ? t('acceptHint') : t('markHint') }}</p>
        <mat-form-field class="full">
          <mat-label>{{ t('note') }}</mat-label>
          <textarea
            matInput
            rows="3"
            maxlength="1000"
            [formControl]="note"
            data-testid="check-note"
          ></textarea>
        </mat-form-field>
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button matButton type="button" mat-dialog-close>{{ t('cancel') }}</button>
        <button
          matButton="filled"
          type="button"
          [mat-dialog-close]="{ note: note.value }"
          [disabled]="accept && !note.value.trim()"
          data-testid="check-note-save"
        >
          {{ accept ? t('accept') : t('mark') }}
        </button>
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .full {
      width: min(420px, 100%);
    }
  `,
})
export class CheckNoteDialog {
  protected readonly accept =
    inject<CheckNoteData | null>(MAT_DIALOG_DATA, { optional: true })?.accept === true;
  protected readonly note = new FormControl('', {
    nonNullable: true,
    validators: Validators.maxLength(1000),
  });
}
