import { ChangeDetectionStrategy, Component, inject, resource, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective } from '@jsverse/transloco';

import {
  Api,
  LeaseResponse,
  RentIncreaseResponse,
  createRentIncrease,
  listPriceIndexValues,
} from '../../api';
import { formatMoney } from '../../core/format';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { maxDecimals, validationMessage } from '../../core/forms/validation-messages';

/**
 * Prepare a rent increase (requirement 010): index leases from a month of the price index, standard leases to
 * the comparative rent with justification. The backend computes and enforces the maximum.
 */
@Component({
  selector: 'ot-rent-increase-dialog',
  imports: [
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
    <ng-container *transloco="let t; currentLang as lang">
      <h2 mat-dialog-title>{{ t('rentIncreases.create.' + kind) }}</h2>
      <form [formGroup]="form" (ngSubmit)="save()">
        <mat-dialog-content class="content">
          <p class="hint">{{ t('rentIncreases.create.hint' + kind) }}</p>
          @if (kind === 'INDEX') {
            <mat-form-field>
              <mat-label>{{ t('rentIncreases.fields.indexNewMonth') }}</mat-label>
              <mat-select formControlName="indexNewMonth" data-testid="increase-index-month">
                @if (indexValues.hasValue()) {
                  @for (v of indexValues.value(); track v.month) {
                    <mat-option [value]="v.month" [attr.data-testid]="'increase-index-' + v.month">
                      {{ v.month.slice(0, 7) }} · {{ v.value }}
                    </mat-option>
                  }
                }
              </mat-select>
              @if (message('indexNewMonth'); as m) {
                <mat-error>{{ t(m.key, m.params) }}</mat-error>
              }
            </mat-form-field>
          }
          <mat-form-field>
            <mat-label>{{ t('rentIncreases.fields.newBaseRent') }}</mat-label>
            <input
              matInput
              type="number"
              step="0.01"
              formControlName="newBaseRent"
              data-testid="increase-new-rent"
            />
            <span matTextSuffix>€</span>
            <mat-hint>
              {{
                t('rentIncreases.currentBaseRent', { amount: formatMoney(currentBaseRent, lang) })
              }}
            </mat-hint>
            @if (message('newBaseRent'); as m) {
              <mat-error data-testid="increase-new-rent-error">{{ t(m.key, m.params) }}</mat-error>
            }
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('rentIncreases.fields.justification') }}</mat-label>
            <textarea
              matInput
              rows="3"
              formControlName="justification"
              data-testid="increase-justification"
            ></textarea>
            @if (message('justification'); as m) {
              <mat-error>{{ t(m.key, m.params) }}</mat-error>
            }
          </mat-form-field>
        </mat-dialog-content>
        <mat-dialog-actions align="end">
          <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
          <button
            matButton="filled"
            type="submit"
            data-testid="increase-save"
            [disabled]="saving()"
          >
            {{ t('common.save') }}
          </button>
        </mat-dialog-actions>
      </form>
    </ng-container>
  `,
})
export class RentIncreaseDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly dialogRef =
    inject<MatDialogRef<RentIncreaseDialog, RentIncreaseResponse | 'reload'>>(MatDialogRef);
  protected readonly lease = inject<LeaseResponse>(MAT_DIALOG_DATA);

  protected readonly kind: 'INDEX' | 'COMPARATIVE_RENT' =
    this.lease.rentType === 'INDEX' ? 'INDEX' : 'COMPARATIVE_RENT';
  protected readonly currentBaseRent =
    this.lease.rentTerms.find((t) => t.current)?.components.find((c) => c.type === 'BASE_RENT')
      ?.amount ?? 0;
  protected readonly formatMoney = formatMoney;
  protected readonly saving = signal(false);
  protected readonly indexValues = resource({
    params: () => (this.kind === 'INDEX' ? {} : undefined),
    loader: () => this.api.invoke(listPriceIndexValues),
  });
  protected readonly form = new FormGroup({
    indexNewMonth: new FormControl<string | null>(
      null,
      this.kind === 'INDEX' ? Validators.required : [],
    ),
    newBaseRent: new FormControl<number | null>(null, [
      Validators.required,
      Validators.min(0.01),
      maxDecimals(2),
    ]),
    justification: new FormControl('', {
      nonNullable: true,
      validators:
        this.kind === 'COMPARATIVE_RENT'
          ? [Validators.required, Validators.maxLength(2000)]
          : [Validators.maxLength(2000)],
    }),
  });

  protected message(field: 'indexNewMonth' | 'newBaseRent' | 'justification') {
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
      const saved = await this.api.invoke(createRentIncrease, {
        leaseId: this.lease.id,
        body: {
          kind: this.kind,
          newBaseRent: v.newBaseRent!,
          ...(v.justification.trim() ? { justification: v.justification.trim() } : {}),
          ...(v.indexNewMonth ? { indexNewMonth: v.indexNewMonth } : {}),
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
