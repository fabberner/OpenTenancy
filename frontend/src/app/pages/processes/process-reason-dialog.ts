import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { FormControl, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { TranslocoDirective } from '@jsverse/transloco';

export interface ProcessReasonDialogData {
  readonly titleKey: string;
  readonly subject: string;
}

/** Asks for the reason to skip a step or cancel a process (decisions 186, 187). */
@Component({
  selector: 'ot-process-reason-dialog',
  imports: [
    ReactiveFormsModule,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: '../leases/lease-dialogs.scss',
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ t(data.titleKey) }}</h2>
      <mat-dialog-content class="content">
        <p>{{ data.subject }}</p>
        <mat-form-field>
          <mat-label>{{ t('processes.reason') }}</mat-label>
          <textarea
            matInput
            rows="3"
            [formControl]="reason"
            data-testid="process-reason"
          ></textarea>
        </mat-form-field>
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
        <button
          matButton="filled"
          type="button"
          data-testid="process-reason-save"
          [disabled]="reason.invalid"
          (click)="dialogRef.close(reason.value.trim())"
        >
          {{ t('processes.confirm') }}
        </button>
      </mat-dialog-actions>
    </ng-container>
  `,
})
export class ProcessReasonDialog {
  protected readonly dialogRef = inject<MatDialogRef<ProcessReasonDialog, string>>(MatDialogRef);
  protected readonly data = inject<ProcessReasonDialogData>(MAT_DIALOG_DATA);
  protected readonly reason = new FormControl('', {
    nonNullable: true,
    validators: [Validators.required, Validators.pattern(/\S/), Validators.maxLength(2000)],
  });
}
