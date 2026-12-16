import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective } from '@jsverse/transloco';

import { Api, ClientResponse, createDatevClient, updateDatevClient } from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { validationMessage } from '../../core/forms/validation-messages';

export interface DatevClientDialogData {
  readonly client?: ClientResponse;
  readonly properties: readonly { id: number; name: string }[];
}

/** Create or change a DATEV client (requirement 024, decision 80). */
@Component({
  selector: 'ot-datev-client-dialog',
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
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ t(data.client ? 'datev.client.edit' : 'datev.client.add') }}</h2>
      <form [formGroup]="form" (ngSubmit)="save()">
        <mat-dialog-content class="content">
          <mat-form-field>
            <mat-label>{{ t('datev.client.name') }}</mat-label>
            <input matInput formControlName="name" data-testid="datev-client-name" />
          </mat-form-field>
          <div class="row">
            <mat-form-field>
              <mat-label>{{ t('datev.client.consultantNumber') }}</mat-label>
              <input
                matInput
                type="number"
                formControlName="consultantNumber"
                data-testid="datev-consultant"
              />
              @if (validationMessage(form.controls.consultantNumber.errors); as m) {
                <mat-error>{{ t(m.key, m.params) }}</mat-error>
              }
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('datev.client.clientNumber') }}</mat-label>
              <input
                matInput
                type="number"
                formControlName="clientNumber"
                data-testid="datev-client-number"
              />
              @if (validationMessage(form.controls.clientNumber.errors); as m) {
                <mat-error>{{ t(m.key, m.params) }}</mat-error>
              }
            </mat-form-field>
          </div>
          <div class="row">
            <mat-form-field>
              <mat-label>{{ t('datev.client.chartOfAccounts') }}</mat-label>
              <mat-select formControlName="chartOfAccounts" data-testid="datev-chart">
                <mat-option value="SKR03">SKR 03</mat-option>
                <mat-option value="SKR04">SKR 04</mat-option>
              </mat-select>
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('datev.client.accountLength') }}</mat-label>
              <input matInput type="number" min="4" max="8" formControlName="accountLength" />
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('datev.client.fiscalYearStart') }}</mat-label>
              <mat-select formControlName="fiscalYearStartMonth">
                @for (m of months; track m) {
                  <mat-option [value]="m">{{ m }}</mat-option>
                }
              </mat-select>
            </mat-form-field>
          </div>
          <div class="row">
            <mat-form-field>
              <mat-label>{{ t('datev.client.debtorRangeStart') }}</mat-label>
              <input matInput type="number" formControlName="debtorRangeStart" />
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('datev.client.creditorRangeStart') }}</mat-label>
              <input matInput type="number" formControlName="creditorRangeStart" />
            </mat-form-field>
          </div>
          <mat-form-field>
            <mat-label>{{ t('datev.client.properties') }}</mat-label>
            <mat-select
              formControlName="propertyIds"
              multiple
              data-testid="datev-client-properties"
            >
              @for (p of data.properties; track p.id) {
                <mat-option [value]="p.id">{{ p.name }}</mat-option>
              }
            </mat-select>
            <mat-hint>{{ t('datev.client.propertiesHint') }}</mat-hint>
          </mat-form-field>
        </mat-dialog-content>
        <mat-dialog-actions align="end">
          <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
          <button
            matButton="filled"
            type="submit"
            data-testid="datev-client-save"
            [disabled]="form.invalid || saving()"
          >
            {{ t('common.save') }}
          </button>
        </mat-dialog-actions>
      </form>
    </ng-container>
  `,
  styles: `
    .content {
      display: flex;
      flex-direction: column;
      min-width: min(36rem, 80vw);
    }
    .row {
      display: flex;
      flex-wrap: wrap;
      gap: var(--ot-space-3);
    }
    .row mat-form-field {
      flex: 1 1 10rem;
    }
  `,
})
export class DatevClientDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly ref = inject<MatDialogRef<DatevClientDialog, boolean>>(MatDialogRef);
  protected readonly data = inject<DatevClientDialogData>(MAT_DIALOG_DATA);

  protected readonly months = Array.from({ length: 12 }, (_, i) => i + 1);
  protected readonly saving = signal(false);
  protected readonly validationMessage = validationMessage;
  private readonly client = this.data.client;
  protected readonly form = new FormGroup({
    name: new FormControl(this.client?.name ?? '', {
      nonNullable: true,
      validators: [Validators.required, Validators.maxLength(100)],
    }),
    consultantNumber: new FormControl<number | null>(this.client?.consultantNumber ?? null, [
      Validators.required,
      Validators.min(1001),
      Validators.max(9999999),
    ]),
    clientNumber: new FormControl<number | null>(this.client?.clientNumber ?? null, [
      Validators.required,
      Validators.min(1),
      Validators.max(99999),
    ]),
    chartOfAccounts: new FormControl(this.client?.chartOfAccounts ?? 'SKR04', {
      nonNullable: true,
    }),
    accountLength: new FormControl(this.client?.accountLength ?? 4, { nonNullable: true }),
    fiscalYearStartMonth: new FormControl(this.client?.fiscalYearStartMonth ?? 1, {
      nonNullable: true,
    }),
    debtorRangeStart: new FormControl(this.client?.debtorRangeStart ?? 10000, {
      nonNullable: true,
    }),
    creditorRangeStart: new FormControl(this.client?.creditorRangeStart ?? 70000, {
      nonNullable: true,
    }),
    propertyIds: new FormControl<number[]>([...(this.client?.propertyIds ?? [])], {
      nonNullable: true,
    }),
  });

  protected async save(): Promise<void> {
    const value = this.form.getRawValue();
    const body = {
      ...value,
      name: value.name.trim(),
      consultantNumber: value.consultantNumber!,
      clientNumber: value.clientNumber!,
    };
    this.saving.set(true);
    try {
      if (this.client) {
        await this.api.invoke(updateDatevClient, {
          id: this.client.id,
          body: { ...body, version: this.client.version },
        });
      } else {
        await this.api.invoke(createDatevClient, { body });
      }
      this.feedback.saved();
      this.ref.close(true);
    } catch (error) {
      this.feedback.failed(error, this.form, () => this.ref.close(true));
    } finally {
      this.saving.set(false);
    }
  }
}
