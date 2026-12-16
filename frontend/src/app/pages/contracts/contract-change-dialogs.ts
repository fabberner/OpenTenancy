import { ChangeDetectionStrategy, Component, inject, resource, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective } from '@jsverse/transloco';

import { Api } from '../../api/api';
import { addServiceContractAmount } from '../../api/fn/service-contracts/add-service-contract-amount';
import { recordServiceContractNotice } from '../../api/fn/service-contracts/record-service-contract-notice';
import { suggestServiceContractEnd } from '../../api/fn/service-contracts/suggest-service-contract-end';
import type { ServiceContractResponse } from '../../api/models/service-contract-response';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { validationMessage } from '../../core/forms/validation-messages';
import { today } from '../tasks/tasks';
import { AMOUNT_PERIODS, AmountPeriod } from './service-contracts';

/** A price change: a new amount from a date (requirement 174). */
@Component({
  selector: 'ot-contract-amount-dialog',
  imports: [
    DATE_PICKER,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    ReactiveFormsModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ t('serviceContracts.addAmount') }}</h2>
      <form [formGroup]="form" (ngSubmit)="save()">
        <mat-dialog-content class="fields">
          <mat-form-field>
            <mat-label>{{ t('serviceContracts.fields.validFrom') }}</mat-label>
            <input
              matInput
              [matDatepicker]="pickerFrom"
              formControlName="validFrom"
              data-testid="amount-valid-from"
            />
            <mat-datepicker-toggle matIconSuffix [for]="pickerFrom" />
            <mat-datepicker #pickerFrom />
            @if (message('validFrom'); as m) {
              <mat-error>{{ t(m.key, m.params) }}</mat-error>
            }
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('serviceContracts.fields.amount') }}</mat-label>
            <input
              matInput
              type="number"
              min="0"
              step="0.01"
              formControlName="amount"
              data-testid="amount-value"
            />
            <span matTextSuffix>€</span>
            @if (message('amount'); as m) {
              <mat-error>{{ t(m.key, m.params) }}</mat-error>
            }
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('serviceContracts.fields.period') }}</mat-label>
            <mat-select formControlName="period" data-testid="amount-period">
              @for (p of periods; track p) {
                <mat-option [value]="p">{{ t('serviceContracts.periods.' + p) }}</mat-option>
              }
            </mat-select>
          </mat-form-field>
        </mat-dialog-content>
        <mat-dialog-actions align="end">
          <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
          <button matButton="filled" type="submit" [disabled]="saving()" data-testid="amount-save">
            {{ t('common.save') }}
          </button>
        </mat-dialog-actions>
      </form>
    </ng-container>
  `,
  styles: `
    .fields {
      display: flex;
      flex-direction: column;
    }
  `,
})
export class ContractAmountDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly dialogRef =
    inject<MatDialogRef<ContractAmountDialog, ServiceContractResponse | undefined>>(MatDialogRef);
  private readonly contract = inject<ServiceContractResponse>(MAT_DIALOG_DATA);
  protected readonly periods = AMOUNT_PERIODS;
  protected readonly saving = signal(false);

  protected readonly form = new FormGroup({
    validFrom: new FormControl(today(), { nonNullable: true, validators: Validators.required }),
    amount: new FormControl<number | null>(this.contract.currentAmount?.amount ?? null, [
      Validators.required,
      Validators.min(0),
    ]),
    period: new FormControl<AmountPeriod>(this.contract.currentAmount?.period ?? 'MONTH', {
      nonNullable: true,
    }),
  });

  protected message(field: keyof typeof this.form.controls) {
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
      const saved = await this.api.invoke(addServiceContractAmount, {
        id: this.contract.id,
        body: { validFrom: v.validFrom, amount: v.amount!, period: v.period },
      });
      this.feedback.saved();
      this.dialogRef.close(saved);
    } catch (error) {
      this.feedback.failed(error, this.form, () => this.dialogRef.close());
    } finally {
      this.saving.set(false);
    }
  }
}

/** Records the notice of a contract with its end, suggested from the terms (requirement 174). */
@Component({
  selector: 'ot-contract-notice-dialog',
  imports: [
    DATE_PICKER,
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
      <h2 mat-dialog-title>{{ t('serviceContracts.recordNotice') }}</h2>
      <form [formGroup]="form" (ngSubmit)="save()">
        <mat-dialog-content class="fields">
          <mat-form-field>
            <mat-label>{{ t('serviceContracts.fields.noticeDate') }}</mat-label>
            <input
              matInput
              [matDatepicker]="pickerNotice"
              formControlName="noticeDate"
              data-testid="notice-date"
            />
            <mat-datepicker-toggle matIconSuffix [for]="pickerNotice" />
            <mat-datepicker #pickerNotice />
            <mat-hint>{{ t('serviceContracts.noticeDateHint') }}</mat-hint>
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('serviceContracts.fields.endDate') }}</mat-label>
            <input
              matInput
              [matDatepicker]="pickerEnd"
              formControlName="endDate"
              data-testid="notice-end"
            />
            <mat-datepicker-toggle matIconSuffix [for]="pickerEnd" />
            <mat-datepicker #pickerEnd />
            @if (message('endDate'); as m) {
              <mat-error>{{ t(m.key, m.params) }}</mat-error>
            }
          </mat-form-field>
          <p class="hint" data-testid="notice-calculated">
            {{ t('serviceContracts.calculatedHint') }}
          </p>
        </mat-dialog-content>
        <mat-dialog-actions align="end">
          <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
          <button matButton="filled" type="submit" [disabled]="saving()" data-testid="notice-save">
            {{ t('serviceContracts.recordNotice') }}
          </button>
        </mat-dialog-actions>
      </form>
    </ng-container>
  `,
  styles: `
    .fields {
      display: flex;
      flex-direction: column;
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class ContractNoticeDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly dialogRef =
    inject<MatDialogRef<ContractNoticeDialog, ServiceContractResponse | undefined>>(MatDialogRef);
  private readonly contract = inject<ServiceContractResponse>(MAT_DIALOG_DATA);
  protected readonly saving = signal(false);

  protected readonly form = new FormGroup({
    noticeDate: new FormControl(today(), { nonNullable: true, validators: Validators.required }),
    endDate: new FormControl(this.contract.nextEnd ?? '', {
      nonNullable: true,
      validators: Validators.required,
    }),
  });

  private readonly noticeDate = toSignal(this.form.controls.noticeDate.valueChanges, {
    initialValue: this.form.controls.noticeDate.value,
  });
  /** The end suggested for the notice date; fills the end until the user changes it. */
  protected readonly suggestion = resource({
    params: () => (this.noticeDate() ? { noticeDate: this.noticeDate() } : undefined),
    loader: async ({ params }) => {
      const result = await this.api.invoke(suggestServiceContractEnd, {
        id: this.contract.id,
        noticeDate: params.noticeDate,
      });
      if (result.endDate && !this.form.controls.endDate.dirty) {
        this.form.controls.endDate.setValue(result.endDate);
      }
      return result;
    },
  });

  protected message(field: keyof typeof this.form.controls) {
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
      const saved = await this.api.invoke(recordServiceContractNotice, {
        id: this.contract.id,
        body: { noticeDate: v.noticeDate, endDate: v.endDate, version: this.contract.version },
      });
      this.feedback.saved();
      this.dialogRef.close(saved);
    } catch (error) {
      this.feedback.failed(error, this.form, () => this.dialogRef.close());
    } finally {
      this.saving.set(false);
    }
  }
}
