import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { FormControl, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { TranslocoDirective } from '@jsverse/transloco';

import { TaskResponse } from '../../api';
import { today } from './tasks';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';

/** Asks for the date of a maintenance before the task is completed (decision 54). */
@Component({
  selector: 'ot-task-complete-dialog',
  imports: [
    DATE_PICKER,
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
      <h2 mat-dialog-title>{{ t('tasks.maintenance.title') }}</h2>
      <mat-dialog-content class="content">
        <p>{{ task.componentName ?? task.subject }}</p>
        <mat-form-field>
          <mat-label>{{ t('tasks.maintenance.date') }}</mat-label>
          <input
            [matDatepicker]="pickerMaintenanceDate"
            matInput
            [formControl]="date"
            data-testid="maintenance-date"
          />
          <mat-datepicker-toggle matIconSuffix [for]="pickerMaintenanceDate" />
          <mat-datepicker #pickerMaintenanceDate />
        </mat-form-field>
        <p class="hint">{{ t('tasks.maintenance.hint') }}</p>
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
        <button
          matButton="filled"
          type="button"
          data-testid="maintenance-save"
          [disabled]="date.invalid"
          (click)="dialogRef.close(date.value)"
        >
          {{ t('tasks.complete') }}
        </button>
      </mat-dialog-actions>
    </ng-container>
  `,
})
export class TaskCompleteDialog {
  protected readonly dialogRef = inject<MatDialogRef<TaskCompleteDialog, string>>(MatDialogRef);
  protected readonly task = inject<TaskResponse>(MAT_DIALOG_DATA);
  protected readonly date = new FormControl(today(), {
    nonNullable: true,
    validators: Validators.required,
  });
}
