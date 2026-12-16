import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { FormControl, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { TranslocoDirective } from '@jsverse/transloco';

import { exportPassword } from '../../core/forms/export-password';
import { validationMessage } from '../../core/forms/validation-messages';

/** Asks for the password of a protected export before its import (requirement 206); closes with the password. */
@Component({
  selector: 'ot-export-password-dialog',
  imports: [
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    ReactiveFormsModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ t('transfer.passwordTitle') }}</h2>
      <form (submit)="$event.preventDefault(); submit()">
        <mat-dialog-content>
          <p>{{ t('transfer.passwordMessage') }}</p>
          <mat-form-field>
            <mat-label>{{ t('transfer.password') }}</mat-label>
            <input
              matInput
              type="password"
              autocomplete="off"
              data-testid="export-password"
              [formControl]="password"
            />
            @if (validationMessage(password.errors); as message) {
              <mat-error>{{ t(message.key, message.params) }}</mat-error>
            }
          </mat-form-field>
        </mat-dialog-content>
        <mat-dialog-actions align="end">
          <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
          <button matButton="filled" type="submit" data-testid="export-password-ok">
            {{ t('transfer.import') }}
          </button>
        </mat-dialog-actions>
      </form>
    </ng-container>
  `,
})
export class ExportPasswordDialog {
  private readonly dialogRef = inject<MatDialogRef<ExportPasswordDialog, string>>(MatDialogRef);
  protected readonly validationMessage = validationMessage;
  protected readonly password = new FormControl('', {
    nonNullable: true,
    validators: [Validators.required, exportPassword],
  });

  protected submit(): void {
    if (this.password.invalid) {
      this.password.markAsTouched();
      return;
    }
    this.dialogRef.close(this.password.value);
  }
}
