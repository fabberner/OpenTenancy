import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective } from '@jsverse/transloco';

import { Api, OwnerStatementResponse, createOwnerStatement } from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { MonthField, MonthPicker } from '../../core/forms/month-picker';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';

export interface OwnerStatementDialogData {
  readonly properties: readonly { id: number; name: string }[];
}

export type PeriodKind = 'MONTH' | 'QUARTER' | 'YEAR';

/** First and last day of the period starting with the month `start` (YYYY-MM). */
export function periodOf(start: string, kind: PeriodKind): { from: string; to: string } {
  const [year, month] = start.split('-').map(Number);
  const months = kind === 'MONTH' ? 1 : kind === 'QUARTER' ? 3 : 12;
  const end = new Date(Date.UTC(year, month - 1 + months, 0));
  return {
    from: `${start}-01`,
    to: end.toISOString().slice(0, 10),
  };
}

/** Create an owner statement for a property and a month, quarter or year (requirement 023, decision 75). */
@Component({
  selector: 'ot-owner-statement-dialog',
  imports: [
    DATE_PICKER,
    MonthField,
    MonthPicker,
    ReactiveFormsModule,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ t('ownerStatements.add') }}</h2>
      <form [formGroup]="form" (ngSubmit)="save()">
        <mat-dialog-content class="content">
          <mat-form-field>
            <mat-label>{{ t('ownerStatements.fields.property') }}</mat-label>
            <mat-select formControlName="propertyId" data-testid="owner-statement-property">
              @for (p of data.properties; track p.id) {
                <mat-option [value]="p.id">{{ p.name }}</mat-option>
              }
            </mat-select>
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('ownerStatements.fields.periodKind') }}</mat-label>
            <mat-select formControlName="kind" data-testid="owner-statement-kind">
              @for (k of kinds; track k) {
                <mat-option [value]="k">{{ t('ownerStatements.periodKinds.' + k) }}</mat-option>
              }
            </mat-select>
          </mat-form-field>
          <mat-form-field otMonthField>
            <mat-label>{{ t('ownerStatements.fields.startMonth') }}</mat-label>
            <input
              [matDatepicker]="pickerStart"
              matInput
              formControlName="start"
              data-testid="owner-statement-start"
            />
            <mat-datepicker-toggle matIconSuffix [for]="pickerStart" />
            <mat-datepicker #pickerStart otMonthPicker />
          </mat-form-field>
        </mat-dialog-content>
        <mat-dialog-actions align="end">
          <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
          <button
            matButton="filled"
            type="submit"
            data-testid="owner-statement-save"
            [disabled]="form.invalid || saving()"
          >
            {{ t('ownerStatements.create') }}
          </button>
        </mat-dialog-actions>
      </form>
    </ng-container>
  `,
  styles: `
    .content {
      display: flex;
      flex-direction: column;
      min-width: min(28rem, 80vw);
    }
  `,
})
export class OwnerStatementDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly ref =
    inject<MatDialogRef<OwnerStatementDialog, OwnerStatementResponse | undefined>>(MatDialogRef);
  protected readonly data = inject<OwnerStatementDialogData>(MAT_DIALOG_DATA);

  protected readonly kinds: readonly PeriodKind[] = ['MONTH', 'QUARTER', 'YEAR'];
  protected readonly saving = signal(false);
  protected readonly form = new FormGroup({
    propertyId: new FormControl<number | null>(
      this.data.properties.length === 1 ? this.data.properties[0].id : null,
      Validators.required,
    ),
    kind: new FormControl<PeriodKind>('QUARTER', { nonNullable: true }),
    start: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
  });

  protected async save(): Promise<void> {
    const value = this.form.getRawValue();
    const period = periodOf(value.start, value.kind);
    this.saving.set(true);
    try {
      const created = await this.api.invoke(createOwnerStatement, {
        body: { propertyId: value.propertyId!, periodFrom: period.from, periodTo: period.to },
      });
      this.ref.close(created);
    } catch (error) {
      this.feedback.failed(error, this.form, () => this.ref.close());
    } finally {
      this.saving.set(false);
    }
  }
}
