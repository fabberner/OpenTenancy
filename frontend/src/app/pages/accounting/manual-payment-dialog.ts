import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  inject,
  resource,
  signal,
} from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective } from '@jsverse/transloco';

import { Api, PaymentResponse, listManagedBankAccounts, recordPayment } from '../../api';
import { formatIban } from '../../core/forms/iban';
import { accountsFor } from './bank-statement-import-dialog';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { maxDecimals, validationMessage } from '../../core/forms/validation-messages';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';

export interface ManualPaymentData {
  readonly leaseId: number;
  readonly propertyId: number;
}

/** Record a payment by hand, e.g. cash (requirement 008); it is allocated like an imported one. */
@Component({
  selector: 'ot-manual-payment-dialog',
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
      <h2 mat-dialog-title>{{ t('payments.manual.title') }}</h2>
      <form [formGroup]="form" (ngSubmit)="save()">
        <mat-dialog-content class="content">
          <div class="row">
            <mat-form-field>
              <mat-label>{{ t('payments.fields.bookingDate') }}</mat-label>
              <input
                [matDatepicker]="pickerBookingdate"
                matInput
                formControlName="bookingDate"
                data-testid="payment-date"
              />
              <mat-datepicker-toggle matIconSuffix [for]="pickerBookingdate" />
              <mat-datepicker #pickerBookingdate />
              @if (message('bookingDate'); as m) {
                <mat-error>{{ t(m.key, m.params) }}</mat-error>
              }
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('payments.fields.amount') }}</mat-label>
              <input
                matInput
                type="number"
                step="0.01"
                formControlName="amount"
                data-testid="payment-amount"
              />
              <span matTextSuffix>€</span>
              @if (message('amount'); as m) {
                <mat-error>{{ t(m.key, m.params) }}</mat-error>
              }
            </mat-form-field>
          </div>
          <mat-form-field>
            <mat-label>{{ t('payments.manual.account') }}</mat-label>
            <mat-select formControlName="bankAccountId" data-testid="payment-account">
              <mat-option [value]="null">{{ t('payments.manual.noAccount') }}</mat-option>
              @for (a of accounts(); track a.id) {
                <mat-option [value]="a.id" [attr.data-testid]="'payment-account-' + a.id">
                  {{ a.name }} · {{ formatIban(a.iban) }}
                </mat-option>
              }
            </mat-select>
            <mat-hint>{{ t('payments.manual.accountHint') }}</mat-hint>
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('payments.fields.purpose') }}</mat-label>
            <input matInput formControlName="purpose" data-testid="payment-purpose" />
          </mat-form-field>
          <p class="hint">{{ t('payments.manual.hint') }}</p>
        </mat-dialog-content>
        <mat-dialog-actions align="end">
          <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
          <button matButton="filled" type="submit" data-testid="payment-save" [disabled]="saving()">
            {{ t('common.save') }}
          </button>
        </mat-dialog-actions>
      </form>
    </ng-container>
  `,
})
export class ManualPaymentDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly dialogRef =
    inject<MatDialogRef<ManualPaymentDialog, PaymentResponse | 'reload'>>(MatDialogRef);
  private readonly data = inject<ManualPaymentData>(MAT_DIALOG_DATA);
  /** Requirement 115: the accounts of the lease's property and those for all properties. */
  private readonly allAccounts = resource({
    loader: () => this.api.invoke(listManagedBankAccounts),
  });
  protected readonly accounts = computed(() =>
    accountsFor(this.allAccounts.hasValue() ? this.allAccounts.value() : [], this.data.propertyId),
  );
  protected readonly formatIban = formatIban;

  protected readonly saving = signal(false);
  protected readonly form = new FormGroup({
    bookingDate: new FormControl(new Date().toISOString().slice(0, 10), {
      nonNullable: true,
      validators: Validators.required,
    }),
    amount: new FormControl<number | null>(null, [
      Validators.required,
      Validators.min(0.01),
      maxDecimals(2),
    ]),
    purpose: new FormControl('', { nonNullable: true, validators: Validators.maxLength(1000) }),
    bankAccountId: new FormControl<number | null>(null),
  });

  constructor() {
    // The only account of the property is preselected.
    effect(() => {
      const accounts = this.accounts();
      if (accounts.length === 1 && this.form.controls.bankAccountId.pristine) {
        this.form.controls.bankAccountId.setValue(accounts[0].id);
      }
    });
  }

  protected message(field: 'bookingDate' | 'amount') {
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
      const saved = await this.api.invoke(recordPayment, {
        leaseId: this.data.leaseId,
        body: {
          bookingDate: v.bookingDate,
          amount: v.amount!,
          ...(v.purpose.trim() ? { purpose: v.purpose.trim() } : {}),
          ...(v.bankAccountId ? { bankAccountId: v.bankAccountId } : {}),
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
