import { ChangeDetectionStrategy, Component, inject, resource, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import {
  Api,
  CsvMappingRequest,
  CsvPreviewResponse,
  ManagedBankAccountResponse,
  createManagedBankAccount,
  listProperties,
  previewCsvStatement,
  updateManagedBankAccount,
} from '../../api';
import { ibanValidator } from '../../core/forms/iban';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { bic, notBlank, validationMessage } from '../../core/forms/validation-messages';
import { formatDate, formatMoney } from '../../core/format';
import { Notice } from '../../core/layout/notice';

/** Column names of the CSV export of German savings banks ("CSV-CAMT V2"), a common format. */
const SAVINGS_BANK_PRESET: CsvMappingRequest = {
  delimiter: ';',
  encoding: 'ISO-8859-1',
  dateFormat: 'dd.MM.yy',
  decimalSeparator: ',',
  bookingDateColumn: 'Buchungstag',
  valueDateColumn: 'Valutadatum',
  amountColumn: 'Betrag',
  counterpartyNameColumn: 'Beguenstigter/Zahlungspflichtiger',
  counterpartyIbanColumn: 'Kontonummer/IBAN',
  purposeColumn: 'Verwendungszweck',
};

type MappingField = keyof CsvMappingRequest;
const COLUMN_FIELDS: readonly MappingField[] = [
  'bookingDateColumn',
  'valueDateColumn',
  'amountColumn',
  'counterpartyNameColumn',
  'counterpartyIbanColumn',
  'purposeColumn',
  'referenceColumn',
];

/** Record or change a bank account of the organization with its CSV mapping (requirement 008). */
@Component({
  selector: 'ot-managed-bank-account-dialog',
  imports: [
    ReactiveFormsModule,
    MatButtonModule,
    MatCheckboxModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    Notice,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: '../leases/lease-dialogs.scss',
  styles: `
    .preview-actions {
      align-items: center;
      margin: var(--ot-space-2) 0;
    }
    .preview-table {
      overflow-x: auto;
      /* In the column of the dialog content a scroll container would otherwise shrink to nothing. */
      flex-shrink: 0;
    }
    .row-error {
      display: block;
      color: var(--mat-sys-error);
      font: var(--mat-sys-body-small);
    }
    .number {
      text-align: end;
      white-space: nowrap;
    }
  `,
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>
        {{ t(data ? 'payments.account.editTitle' : 'payments.account.createTitle') }}
      </h2>
      <form [formGroup]="form" (ngSubmit)="save()">
        <mat-dialog-content class="content">
          <div class="row">
            <mat-form-field>
              <mat-label>{{ t('payments.account.name') }}</mat-label>
              <input matInput formControlName="name" data-testid="account-name" />
              @if (message('name'); as m) {
                <mat-error>{{ t(m.key, m.params) }}</mat-error>
              }
            </mat-form-field>
            <mat-form-field>
              <mat-label>IBAN</mat-label>
              <input matInput formControlName="iban" data-testid="account-iban" />
              @if (message('iban'); as m) {
                <mat-error data-testid="account-iban-error">{{ t(m.key, m.params) }}</mat-error>
              }
            </mat-form-field>
            <mat-form-field>
              <mat-label>BIC</mat-label>
              <input matInput formControlName="bic" data-testid="account-bic" />
              @if (message('bic'); as m) {
                <mat-error>{{ t(m.key, m.params) }}</mat-error>
              }
            </mat-form-field>
          </div>
          <mat-form-field>
            <mat-label>{{ t('payments.account.properties') }}</mat-label>
            <mat-select formControlName="propertyIds" multiple>
              @if (properties.hasValue()) {
                @for (p of properties.value().items; track p.id) {
                  <mat-option [value]="p.id">{{ p.name }}</mat-option>
                }
              }
            </mat-select>
          </mat-form-field>
          <mat-checkbox formControlName="csv" data-testid="account-csv">
            {{ t('payments.account.csv') }}
          </mat-checkbox>
          @if (form.controls.csv.value) {
            <div class="row">
              <button matButton type="button" (click)="preset()" data-testid="account-csv-preset">
                {{ t('payments.account.savingsBankPreset') }}
              </button>
            </div>
            <div class="row" [formGroup]="form.controls.mapping">
              <mat-form-field>
                <mat-label>{{ t('payments.account.delimiter') }}</mat-label>
                <input matInput formControlName="delimiter" maxlength="1" />
              </mat-form-field>
              <mat-form-field>
                <mat-label>{{ t('payments.account.encoding') }}</mat-label>
                <mat-select formControlName="encoding">
                  @for (e of encodings; track e) {
                    <mat-option [value]="e">{{ e }}</mat-option>
                  }
                </mat-select>
              </mat-form-field>
              <mat-form-field>
                <mat-label>{{ t('payments.account.dateFormat') }}</mat-label>
                <input matInput formControlName="dateFormat" />
              </mat-form-field>
              <mat-form-field>
                <mat-label>{{ t('payments.account.decimalSeparator') }}</mat-label>
                <mat-select formControlName="decimalSeparator">
                  <mat-option value=",">,</mat-option>
                  <mat-option value=".">.</mat-option>
                </mat-select>
              </mat-form-field>
            </div>
            <p class="hint">{{ t('payments.account.columnsHint') }}</p>
            <div class="row" [formGroup]="form.controls.mapping">
              @for (field of columnFields; track field) {
                <mat-form-field>
                  <mat-label>{{ t('payments.account.columns.' + field) }}</mat-label>
                  <input
                    matInput
                    [formControlName]="field"
                    [attr.data-testid]="'account-' + field"
                  />
                </mat-form-field>
              }
            </div>
            <!-- Requirement 214, L19: test the mapping with a file; nothing is imported or kept. -->
            <div class="row preview-actions">
              <input
                #previewInput
                hidden
                type="file"
                accept=".csv,text/csv"
                data-testid="account-preview-file"
                (change)="choosePreviewFile(previewInput)"
              />
              <button
                matButton="outlined"
                type="button"
                (click)="previewInput.click()"
                data-testid="account-preview"
              >
                <mat-icon>attach_file</mat-icon>
                {{ t('payments.account.preview.test') }}
              </button>
              @if (previewFile()) {
                <button
                  matButton
                  type="button"
                  (click)="runPreview()"
                  [disabled]="previewing()"
                  data-testid="account-preview-again"
                >
                  <mat-icon>refresh</mat-icon>
                  {{ t('payments.account.preview.again') }}
                </button>
              }
            </div>
            @if (preview(); as p) {
              @if (p.error) {
                <ot-notice tone="error" role="alert" data-testid="account-preview-error">{{
                  t('payments.account.preview.errors.' + p.error)
                }}</ot-notice>
              }
              @if (p.missingColumns.length > 0) {
                <ot-notice tone="warning" role="status" data-testid="account-preview-missing">
                  {{
                    t('payments.account.preview.missing', {
                      missing: p.missingColumns.join(', '),
                      found: p.columns.join(', '),
                    })
                  }}
                </ot-notice>
              }
              @if (p.rows.length > 0) {
                <div class="preview-table">
                  <table class="ot-table" data-testid="account-preview-rows">
                    <thead>
                      <tr>
                        <th>{{ t('payments.account.columns.bookingDateColumn') }}</th>
                        <th class="number">{{ t('payments.account.columns.amountColumn') }}</th>
                        <th>{{ t('payments.account.columns.counterpartyNameColumn') }}</th>
                        <th>{{ t('payments.account.columns.counterpartyIbanColumn') }}</th>
                        <th>{{ t('payments.account.columns.purposeColumn') }}</th>
                      </tr>
                    </thead>
                    <tbody>
                      @for (r of p.rows; track r.line) {
                        <tr>
                          <td>
                            {{ date(r.bookingDate) }}
                            @if (r.error) {
                              <span class="row-error">
                                {{
                                  t('payments.account.preview.errors.' + r.error, { line: r.line })
                                }}
                              </span>
                            }
                          </td>
                          <td class="number">
                            @if (r.amount !== undefined && r.amount !== null) {
                              {{ r.direction === 'OUT' ? '−' : '+' }}{{ money(r.amount) }}
                            }
                          </td>
                          <td>{{ r.counterpartyName ?? '' }}</td>
                          <td>{{ r.counterpartyIban ?? '' }}</td>
                          <td>{{ r.purpose ?? '' }}</td>
                        </tr>
                      }
                    </tbody>
                  </table>
                </div>
              } @else if (!p.error && p.missingColumns.length === 0) {
                <p class="hint" data-testid="account-preview-empty">
                  {{ t('payments.account.preview.noRows') }}
                </p>
              }
            }
          }
        </mat-dialog-content>
        <mat-dialog-actions align="end">
          <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
          <button matButton="filled" type="submit" data-testid="account-save" [disabled]="saving()">
            {{ t('common.save') }}
          </button>
        </mat-dialog-actions>
      </form>
    </ng-container>
  `,
})
export class ManagedBankAccountDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly dialogRef =
    inject<MatDialogRef<ManagedBankAccountDialog, ManagedBankAccountResponse | 'reload'>>(
      MatDialogRef,
    );
  protected readonly data = inject<ManagedBankAccountResponse | undefined>(MAT_DIALOG_DATA);

  protected readonly encodings = ['UTF-8', 'ISO-8859-1', 'windows-1252'];
  protected readonly columnFields = COLUMN_FIELDS;
  protected readonly saving = signal(false);
  private readonly transloco = inject(TranslocoService);
  /** The test file stays in the dialog only; it is neither imported nor kept after closing. */
  protected readonly previewFile = signal<File | null>(null);
  protected readonly preview = signal<CsvPreviewResponse | null>(null);
  protected readonly previewing = signal(false);
  protected readonly properties = resource({
    loader: () => this.api.invoke(listProperties, { size: 100, sort: 'name' }),
  });

  private readonly mapping = this.data?.csvMapping;
  protected readonly form = new FormGroup({
    name: new FormControl(this.data?.name ?? '', {
      nonNullable: true,
      validators: [Validators.required, notBlank, Validators.maxLength(100)],
    }),
    iban: new FormControl(this.data?.iban ?? '', {
      nonNullable: true,
      validators: [Validators.required, ibanValidator],
    }),
    bic: new FormControl(this.data?.bic ?? '', { nonNullable: true, validators: [bic] }),
    propertyIds: new FormControl<number[]>([...(this.data?.propertyIds ?? [])], {
      nonNullable: true,
    }),
    csv: new FormControl(!!this.mapping, { nonNullable: true }),
    mapping: new FormGroup({
      delimiter: new FormControl(this.mapping?.delimiter ?? ';', { nonNullable: true }),
      encoding: new FormControl(this.mapping?.encoding ?? 'UTF-8', { nonNullable: true }),
      dateFormat: new FormControl(this.mapping?.dateFormat ?? 'dd.MM.yyyy', { nonNullable: true }),
      decimalSeparator: new FormControl(this.mapping?.decimalSeparator ?? ',', {
        nonNullable: true,
      }),
      bookingDateColumn: new FormControl(this.mapping?.bookingDateColumn ?? '', {
        nonNullable: true,
      }),
      valueDateColumn: new FormControl(this.mapping?.valueDateColumn ?? '', { nonNullable: true }),
      amountColumn: new FormControl(this.mapping?.amountColumn ?? '', { nonNullable: true }),
      counterpartyNameColumn: new FormControl(this.mapping?.counterpartyNameColumn ?? '', {
        nonNullable: true,
      }),
      counterpartyIbanColumn: new FormControl(this.mapping?.counterpartyIbanColumn ?? '', {
        nonNullable: true,
      }),
      purposeColumn: new FormControl(this.mapping?.purposeColumn ?? '', { nonNullable: true }),
      referenceColumn: new FormControl(this.mapping?.referenceColumn ?? '', { nonNullable: true }),
    }),
  });

  protected message(field: 'name' | 'iban' | 'bic') {
    return validationMessage(this.form.controls[field].errors);
  }

  protected preset(): void {
    this.form.controls.mapping.patchValue({ ...SAVINGS_BANK_PRESET, referenceColumn: '' });
  }

  protected choosePreviewFile(input: HTMLInputElement): void {
    this.previewFile.set(input.files?.[0] ?? null);
    // The same file can be chosen again after a change of the mapping.
    input.value = '';
    void this.runPreview();
  }

  /** Reads the first rows of the test file with the mapping as it is in the form (requirement 214, L19). */
  protected async runPreview(): Promise<void> {
    const file = this.previewFile();
    if (!file) {
      return;
    }
    this.previewing.set(true);
    try {
      this.preview.set(
        await this.api.invoke(previewCsvStatement, {
          body: { file, mapping: this.mappingValue() },
        }),
      );
    } catch (error) {
      this.preview.set(null);
      this.feedback.failed(error, this.form.controls.mapping, () => undefined);
    } finally {
      this.previewing.set(false);
    }
  }

  protected date(value: string | null | undefined): string {
    return value ? formatDate(value, this.transloco.getActiveLang()) : '';
  }

  protected money(value: number): string {
    return formatMoney(value, this.transloco.getActiveLang());
  }

  private mappingValue(): CsvMappingRequest {
    return Object.fromEntries(
      Object.entries(this.form.controls.mapping.getRawValue()).filter(
        ([, value]) => value.trim() !== '',
      ),
    ) as unknown as CsvMappingRequest;
  }

  protected async save(): Promise<void> {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    const mapping = this.mappingValue();
    const body = {
      name: v.name.trim(),
      iban: v.iban.trim(),
      ...(v.bic.trim() ? { bic: v.bic.trim().toUpperCase() } : {}),
      propertyIds: v.propertyIds,
      ...(v.csv ? { csvMapping: mapping } : {}),
    };
    this.saving.set(true);
    try {
      const saved = this.data
        ? await this.api.invoke(updateManagedBankAccount, {
            id: this.data.id,
            body: { ...body, version: this.data.version },
          })
        : await this.api.invoke(createManagedBankAccount, { body });
      this.feedback.saved();
      this.dialogRef.close(saved);
    } catch (error) {
      this.feedback.failed(error, this.form, () => this.dialogRef.close('reload'));
    } finally {
      this.saving.set(false);
    }
  }
}
