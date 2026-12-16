import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective } from '@jsverse/transloco';

import { Api, DepositResponse, LeaseResponse, saveDeposit } from '../../api';
import { ibanValidator } from '../../core/forms/iban';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { maxDecimals, validationMessage } from '../../core/forms/validation-messages';
import { DEPOSIT_TYPES } from './lease-form-dialog';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';
import { FieldInfo } from '../../core/forms/field-info';

export interface DepositData {
  readonly leaseId: number;
  readonly deposit?: DepositResponse;
}

type DepositType = DepositResponse['type'];

/** Record or change the deposit of a lease (requirement 006). */
@Component({
  selector: 'ot-deposit-dialog',
  imports: [
    FieldInfo,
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
  styleUrl: './lease-dialogs.scss',
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ t('leases.deposit') }}</h2>
      <form [formGroup]="form" (ngSubmit)="save()">
        <mat-dialog-content class="content">
          <div class="row">
            <mat-form-field>
              <mat-label>{{ t('leases.fields.depositType') }}</mat-label>
              <mat-select formControlName="type" data-testid="deposit-type">
                @for (d of types; track d) {
                  <mat-option [value]="d">{{ t('leases.depositTypes.' + d) }}</mat-option>
                }
              </mat-select>
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('leases.fields.amount') }}</mat-label>
              <input
                matInput
                type="number"
                step="0.01"
                formControlName="amount"
                data-testid="deposit-amount"
              />
              <span matTextSuffix>€</span>
              @if (message('amount'); as m) {
                <mat-error>{{ t(m.key, m.params) }}</mat-error>
              }
            </mat-form-field>
            @if (money()) {
              <mat-form-field>
                <mat-label>{{ t('leases.fields.instalments') }}</mat-label>
                <mat-select formControlName="instalments" data-testid="deposit-instalments">
                  @for (n of [1, 2, 3]; track n) {
                    <mat-option [value]="n">{{ n }}</mat-option>
                  }
                </mat-select>
                <mat-hint>{{ t('leases.instalmentsHint') }}</mat-hint>
                <ot-field-info
                  matSuffix
                  [text]="t('leases.instalmentsInfo')"
                  [label]="t('fieldInfo.label', { field: t('leases.fields.instalments') })"
                />
              </mat-form-field>
            }
          </div>
          <div class="row">
            <mat-form-field>
              <mat-label>{{ t('leases.fields.institute') }}</mat-label>
              <input matInput formControlName="institute" />
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('leases.fields.accountIban') }}</mat-label>
              <input matInput formControlName="accountIban" />
              @if (message('accountIban'); as m) {
                <mat-error>{{ t(m.key, m.params) }}</mat-error>
              }
            </mat-form-field>
          </div>
          <div class="row">
            <mat-form-field>
              <mat-label>{{ t('leases.fields.receivedDate') }}</mat-label>
              <input [matDatepicker]="pickerReceiveddate" matInput formControlName="receivedDate" />
              <mat-datepicker-toggle matIconSuffix [for]="pickerReceiveddate" />
              <mat-datepicker #pickerReceiveddate />
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('leases.fields.returnedDate') }}</mat-label>
              <input [matDatepicker]="pickerReturneddate" matInput formControlName="returnedDate" />
              <mat-datepicker-toggle matIconSuffix [for]="pickerReturneddate" />
              <mat-datepicker #pickerReturneddate />
              @if (message('returnedDate'); as m) {
                <mat-error>{{ t(m.key, m.params) }}</mat-error>
              }
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('leases.fields.returnedAmount') }}</mat-label>
              <input matInput type="number" step="0.01" formControlName="returnedAmount" />
              <span matTextSuffix>€</span>
            </mat-form-field>
          </div>
        </mat-dialog-content>
        <mat-dialog-actions align="end">
          <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
          <button matButton="filled" type="submit" data-testid="deposit-save" [disabled]="saving()">
            {{ t('common.save') }}
          </button>
        </mat-dialog-actions>
      </form>
    </ng-container>
  `,
})
export class DepositDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly dialogRef =
    inject<MatDialogRef<DepositDialog, LeaseResponse | 'reload'>>(MatDialogRef);
  protected readonly data = inject<DepositData>(MAT_DIALOG_DATA);

  protected readonly types = DEPOSIT_TYPES;
  protected readonly saving = signal(false);
  protected readonly form = new FormGroup({
    type: new FormControl<DepositType>(this.data.deposit?.type ?? 'CASH', { nonNullable: true }),
    amount: new FormControl<number | null>(this.data.deposit?.amount ?? null, [
      Validators.required,
      Validators.min(0.01),
      maxDecimals(2),
    ]),
    institute: new FormControl(this.data.deposit?.institute ?? '', {
      nonNullable: true,
      validators: Validators.maxLength(200),
    }),
    accountIban: new FormControl(this.data.deposit?.accountIban ?? '', {
      nonNullable: true,
      validators: ibanValidator,
    }),
    receivedDate: new FormControl(this.data.deposit?.receivedDate ?? '', { nonNullable: true }),
    returnedDate: new FormControl(this.data.deposit?.returnedDate ?? '', { nonNullable: true }),
    returnedAmount: new FormControl<number | null>(this.data.deposit?.returnedAmount ?? null, [
      Validators.min(0),
      maxDecimals(2),
    ]),
    instalments: new FormControl<number>(this.data.deposit?.instalments ?? 1, {
      nonNullable: true,
    }),
  });
  private readonly type = toSignal(this.form.controls.type.valueChanges, {
    initialValue: this.form.controls.type.value,
  });
  /** Requirement 072: only money is paid in instalments; guarantees and sureties are documents. */
  protected readonly money = computed(
    () => this.type() === 'CASH' || this.type() === 'SAVINGS_ACCOUNT',
  );

  protected message(field: 'amount' | 'accountIban' | 'returnedDate') {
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
      const saved = await this.api.invoke(saveDeposit, {
        id: this.data.leaseId,
        body: {
          type: v.type,
          amount: v.amount!,
          ...(v.institute.trim() ? { institute: v.institute.trim() } : {}),
          ...(v.accountIban.trim() ? { accountIban: v.accountIban.trim() } : {}),
          ...(v.receivedDate ? { receivedDate: v.receivedDate } : {}),
          ...(v.returnedDate ? { returnedDate: v.returnedDate } : {}),
          ...(v.returnedAmount === null ? {} : { returnedAmount: v.returnedAmount }),
          instalments: this.money() ? v.instalments : 1,
          ...(this.data.deposit ? { version: this.data.deposit.version } : {}),
        },
      });
      this.feedback.saved();
      this.dialogRef.close(saved);
    } catch (error) {
      this.feedback.failed(error, this.form, () => this.dialogRef.close('reload'));
    } finally {
      this.saving.set(false);
    }
  }
}
