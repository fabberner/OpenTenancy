import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective } from '@jsverse/transloco';

import { Api, StatementRunResponse, createStatementRun } from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { validationMessage } from '../../core/forms/validation-messages';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';

export interface StatementRunDialogData {
  readonly properties: readonly { id: number; name: string }[];
}

/** Start a run for a property and period; the previous calendar year by default (decision 42). */
@Component({
  selector: 'ot-statement-run-dialog',
  imports: [
    DATE_PICKER,
    ReactiveFormsModule,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: '../leases/lease-dialogs.scss',
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ t('statements.createTitle') }}</h2>
      <form [formGroup]="form" (ngSubmit)="save()">
        <mat-dialog-content class="content">
          <mat-form-field>
            <mat-label>{{ t('statements.fields.property') }}</mat-label>
            <mat-select formControlName="propertyId" data-testid="run-property">
              @for (p of data.properties; track p.id) {
                <mat-option [value]="p.id">{{ p.name }}</mat-option>
              }
            </mat-select>
            @if (message('propertyId'); as m) {
              <mat-error>{{ t(m.key, m.params) }}</mat-error>
            }
          </mat-form-field>
          <div class="row">
            <mat-form-field>
              <mat-label>{{ t('statements.fields.periodFrom') }}</mat-label>
              <input
                [matDatepicker]="pickerPeriodfrom"
                matInput
                formControlName="periodFrom"
                data-testid="run-from"
              />
              <mat-datepicker-toggle matIconSuffix [for]="pickerPeriodfrom" />
              <mat-datepicker #pickerPeriodfrom />
              @if (message('periodFrom'); as m) {
                <mat-error>{{ t(m.key, m.params) }}</mat-error>
              }
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('statements.fields.periodTo') }}</mat-label>
              <input
                [matDatepicker]="pickerPeriodto"
                matInput
                formControlName="periodTo"
                data-testid="run-to"
              />
              <mat-datepicker-toggle matIconSuffix [for]="pickerPeriodto" />
              <mat-datepicker #pickerPeriodto />
              @if (message('periodTo'); as m) {
                <mat-error data-testid="run-to-error">{{ t(m.key, m.params) }}</mat-error>
              }
            </mat-form-field>
          </div>
          <p class="hint">{{ t('statements.periodHint') }}</p>
        </mat-dialog-content>
        <mat-dialog-actions align="end">
          <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
          <button matButton="filled" type="submit" data-testid="run-save" [disabled]="saving()">
            {{ t('statements.start') }}
          </button>
        </mat-dialog-actions>
      </form>
    </ng-container>
  `,
})
export class StatementRunDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly dialogRef =
    inject<MatDialogRef<StatementRunDialog, StatementRunResponse>>(MatDialogRef);
  protected readonly data = inject<StatementRunDialogData>(MAT_DIALOG_DATA);

  private readonly lastYear = new Date().getFullYear() - 1;
  protected readonly saving = signal(false);
  protected readonly form = new FormGroup({
    propertyId: new FormControl<number | null>(
      this.data.properties.length === 1 ? this.data.properties[0].id : null,
      Validators.required,
    ),
    periodFrom: new FormControl(`${this.lastYear}-01-01`, {
      nonNullable: true,
      validators: Validators.required,
    }),
    periodTo: new FormControl(`${this.lastYear}-12-31`, {
      nonNullable: true,
      validators: Validators.required,
    }),
  });

  protected message(field: 'propertyId' | 'periodFrom' | 'periodTo') {
    return validationMessage(this.form.controls[field].errors);
  }

  protected async save(): Promise<void> {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    this.saving.set(true);
    try {
      const run = await this.api.invoke(createStatementRun, {
        body: { propertyId: v.propertyId!, periodFrom: v.periodFrom, periodTo: v.periodTo },
      });
      this.dialogRef.close(run);
    } catch (error) {
      this.feedback.failed(error, this.form, () => this.dialogRef.close());
    } finally {
      this.saving.set(false);
    }
  }
}
