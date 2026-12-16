import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import {
  Api,
  ContactImportCheck,
  ContactImportColumns,
  ContactImportResult,
  ContactImportRow,
  checkContactImport,
  importContacts,
  readContactImportColumns,
} from '../../api';
import { saveFile } from '../../core/files/save-file';
import { problemOf } from '../../core/forms/problem';
import { Notice } from '../../core/layout/notice';

/** The fields of an import in the order of the mapping step (backend: ImportField). */
export const IMPORT_FIELDS = [
  'KIND',
  'SALUTATION',
  'ACADEMIC_TITLE',
  'FIRST_NAME',
  'LAST_NAME',
  'COMPANY_NAME',
  'EMAIL',
  'PHONE_LANDLINE',
  'PHONE_MOBILE',
  'STREET',
  'HOUSE_NUMBER',
  'ZIP_CODE',
  'CITY',
  'COUNTRY',
  'DATE_OF_BIRTH',
  'NATIONALITY',
  'DESCRIPTION',
  'SERVICE_PROVIDER',
  'TRADE',
  'CORRESPONDENCE_LANGUAGE',
] as const;
export type ImportField = (typeof IMPORT_FIELDS)[number];

type Step = 'upload' | 'mapping' | 'preview' | 'result';

/** Field of a row error (as in the contact form) → the import field it comes from. */
const ERROR_FIELDS: Record<string, ImportField> = {
  kind: 'KIND',
  salutation: 'SALUTATION',
  academicTitle: 'ACADEMIC_TITLE',
  firstName: 'FIRST_NAME',
  lastName: 'LAST_NAME',
  name: 'LAST_NAME',
  companyName: 'COMPANY_NAME',
  email: 'EMAIL',
  phoneLandline: 'PHONE_LANDLINE',
  phoneMobile: 'PHONE_MOBILE',
  'address.street': 'STREET',
  'address.houseNumber': 'HOUSE_NUMBER',
  'address.zipCode': 'ZIP_CODE',
  'address.city': 'CITY',
  'address.countryCode': 'COUNTRY',
  'personalDetails.dateOfBirth': 'DATE_OF_BIRTH',
  nationality: 'NATIONALITY',
  'personalDetails.nationality': 'NATIONALITY',
  description: 'DESCRIPTION',
  serviceProvider: 'SERVICE_PROVIDER',
  trade: 'TRADE',
  correspondenceLanguage: 'CORRESPONDENCE_LANGUAGE',
};

/** Error codes with an own text; others are shown as "invalid value". */
const KNOWN_CODES = new Set([
  'Email',
  'PhoneNumber',
  'PersonName',
  'HouseNumber',
  'ValidZipCode',
  'Date',
  'Unknown',
  'NotBlank',
  'Size',
  'RequiredNameForKind',
  'PlausibleBirthDate',
  'Past',
]);

/**
 * Import of contacts from CSV or Excel (requirement 045): choose a file, map its columns, check the rows (valid,
 * invalid with reasons, possible duplicates) and import. Closes with `true` if contacts were created.
 */
@Component({
  selector: 'ot-contact-import-dialog',
  imports: [
    Notice,
    FormsModule,
    MatButtonModule,
    MatCheckboxModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatProgressBarModule,
    MatSelectModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ t('contacts.import.title') }}</h2>
      <mat-dialog-content class="content">
        @if (busy()) {
          <mat-progress-bar mode="indeterminate" />
        }
        @if (error(); as key) {
          <ot-notice tone="error" role="alert" data-testid="import-error">{{ t(key) }}</ot-notice>
        }
        @switch (step()) {
          @case ('upload') {
            <p class="hint">{{ t('contacts.import.uploadHint') }}</p>
            <input
              type="file"
              accept=".csv,.txt,.xlsx,text/csv,application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
              data-testid="import-file"
              (change)="choose($event)"
            />
          }
          @case ('mapping') {
            <p class="hint">
              {{ t('contacts.import.mappingHint', { rows: columns()?.rowCount }) }}
            </p>
            <div class="mapping">
              @for (field of fields; track field) {
                <mat-form-field subscriptSizing="dynamic">
                  <mat-label>{{ t('contacts.import.fields.' + field) }}</mat-label>
                  <mat-select
                    [ngModel]="mapping()[field] ?? null"
                    (ngModelChange)="map(field, $event)"
                    [attr.data-testid]="'import-map-' + field"
                  >
                    <mat-option [value]="null">{{ t('contacts.import.notImported') }}</mat-option>
                    @for (header of columns()?.headers ?? []; track $index) {
                      <mat-option [value]="$index">{{ header || '#' + ($index + 1) }}</mat-option>
                    }
                  </mat-select>
                </mat-form-field>
              }
            </div>
            @if (!hasNameColumn()) {
              <ot-notice tone="error" data-testid="import-name-required">
                {{ t('contacts.import.nameRequired') }}
              </ot-notice>
            }
          }
          @case ('preview') {
            @if (check(); as c) {
              <p data-testid="import-summary">
                {{
                  t('contacts.import.summary', {
                    valid: c.valid,
                    invalid: c.invalid,
                    duplicates: c.duplicates,
                  })
                }}
              </p>
              <table class="rows" data-testid="import-rows">
                <thead>
                  <tr>
                    <th>{{ t('contacts.import.row') }}</th>
                    <th>{{ t('contacts.fields.name') }}</th>
                    <th>{{ t('contacts.import.status') }}</th>
                  </tr>
                </thead>
                <tbody>
                  @for (row of c.rows; track row.row) {
                    <tr
                      [class]="'status-' + row.status"
                      [attr.data-testid]="'import-row-' + row.row"
                    >
                      <td>{{ row.row }}</td>
                      <td>{{ row.name }}</td>
                      <td>
                        @switch (row.status) {
                          @case ('VALID') {
                            {{ t('contacts.import.statuses.VALID') }}
                          }
                          @case ('INVALID') {
                            {{ t('contacts.import.statuses.INVALID') }}:
                            {{ errorText(row) }}
                          }
                          @case ('DUPLICATE') {
                            <mat-checkbox
                              [checked]="duplicates().has(row.row)"
                              (change)="toggleDuplicate(row.row, $event.checked)"
                              [attr.data-testid]="'import-duplicate-' + row.row"
                            >
                              {{
                                row.duplicateRow
                                  ? t('contacts.import.duplicateRow', { row: row.duplicateRow })
                                  : t('contacts.import.duplicateContact', {
                                      name: row.duplicateName,
                                    })
                              }}
                            </mat-checkbox>
                          }
                        }
                      </td>
                    </tr>
                  }
                </tbody>
              </table>
            }
          }
          @case ('result') {
            @if (result(); as r) {
              <p data-testid="import-result">
                {{
                  t('contacts.import.result', {
                    created: r.created,
                    skipped: r.skipped,
                    invalid: r.invalid,
                  })
                }}
              </p>
            }
          }
        }
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        @if (step() === 'preview' && (check()?.invalid ?? 0) > 0) {
          <button
            matButton
            type="button"
            data-testid="import-download-invalid"
            (click)="downloadInvalid()"
          >
            <mat-icon>download</mat-icon>
            {{ t('contacts.import.downloadInvalid') }}
          </button>
        }
        @if (step() === 'result') {
          <button matButton="filled" type="button" data-testid="import-close" (click)="close()">
            {{ t('contacts.import.close') }}
          </button>
        } @else {
          <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
        }
        @if (step() === 'mapping') {
          <button
            matButton="filled"
            type="button"
            data-testid="import-check"
            [disabled]="!hasNameColumn() || busy()"
            (click)="runCheck()"
          >
            {{ t('contacts.import.check') }}
          </button>
        }
        @if (step() === 'preview') {
          <button
            matButton="filled"
            type="button"
            data-testid="import-run"
            [disabled]="importCount() === 0 || busy()"
            (click)="runImport()"
          >
            {{ t('contacts.import.run', { count: importCount() }) }}
          </button>
        }
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .content {
      min-width: min(40rem, 80vw);
    }
    .mapping {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(14rem, 1fr));
      gap: var(--ot-space-3) var(--ot-space-4);
    }
    .rows {
      width: 100%;
      border-collapse: collapse;
    }
    .rows th,
    .rows td {
      text-align: start;
      padding: var(--ot-space-1) var(--ot-space-2);
      border-bottom: 1px solid var(--mat-sys-outline-variant);
      vertical-align: top;
    }
    .status-INVALID td {
      color: var(--mat-sys-error);
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class ContactImportDialog {
  private readonly api = inject(Api);
  private readonly ref = inject<MatDialogRef<ContactImportDialog, boolean>>(MatDialogRef);
  private readonly transloco = inject(TranslocoService);

  protected readonly fields = IMPORT_FIELDS;
  protected readonly step = signal<Step>('upload');
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly columns = signal<ContactImportColumns | null>(null);
  protected readonly mapping = signal<Partial<Record<ImportField, number>>>({});
  protected readonly check = signal<ContactImportCheck | null>(null);
  protected readonly duplicates = signal<ReadonlySet<number>>(new Set());
  protected readonly result = signal<ContactImportResult | null>(null);
  private file: File | null = null;

  protected readonly hasNameColumn = computed(
    () => this.mapping().LAST_NAME !== undefined || this.mapping().COMPANY_NAME !== undefined,
  );
  protected readonly importCount = computed(
    () => (this.check()?.valid ?? 0) + this.duplicates().size,
  );

  protected async choose(event: Event): Promise<void> {
    const file = (event.target as HTMLInputElement).files?.[0];
    if (!file) {
      return;
    }
    this.file = file;
    const columns = await this.run(() =>
      this.api.invoke(readContactImportColumns, { body: { file } }),
    );
    if (columns) {
      this.columns.set(columns);
      this.mapping.set({ ...(columns.proposal as Partial<Record<ImportField, number>>) });
      this.step.set('mapping');
    }
  }

  protected map(field: ImportField, column: number | null): void {
    this.mapping.update((mapping) => {
      const next = { ...mapping };
      if (column === null) {
        delete next[field];
      } else {
        next[field] = column;
      }
      return next;
    });
  }

  protected async runCheck(): Promise<void> {
    const check = await this.run(() =>
      this.api.invoke(checkContactImport, {
        body: { file: this.file!, mapping: this.mappingParam() },
      }),
    );
    if (check) {
      this.check.set(check);
      this.duplicates.set(new Set());
      this.step.set('preview');
    }
  }

  protected toggleDuplicate(row: number, chosen: boolean): void {
    const next = new Set(this.duplicates());
    if (chosen) {
      next.add(row);
    } else {
      next.delete(row);
    }
    this.duplicates.set(next);
  }

  protected async runImport(): Promise<void> {
    const result = await this.run(() =>
      this.api.invoke(importContacts, {
        body: {
          file: this.file!,
          mapping: this.mappingParam(),
          importDuplicates: [...this.duplicates()],
        },
      }),
    );
    if (result) {
      this.result.set(result);
      this.step.set('result');
    }
  }

  protected close(): void {
    this.ref.close((this.result()?.created ?? 0) > 0);
  }

  /** The reasons of an invalid row, e.g. "Email: not a valid email address". */
  protected errorText(row: ContactImportRow): string {
    return (row.errors ?? [])
      .map((e) => {
        const field = ERROR_FIELDS[e.field ?? ''];
        const label = field ? this.transloco.translate(`contacts.import.fields.${field}`) : e.field;
        const code = KNOWN_CODES.has(e.code ?? '') ? e.code : 'other';
        return `${label}: ${this.transloco.translate(`contacts.import.codes.${code}`)}`;
      })
      .join('; ');
  }

  /** The invalid rows with their original values and the reasons, to correct and import again. */
  protected downloadInvalid(): void {
    const headers = this.columns()?.headers ?? [];
    const quote = (value: string) => `"${value.replaceAll('"', '""')}"`;
    const lines = [
      [...headers, this.transloco.translate('contacts.import.reason')].map(quote).join(';'),
      ...(this.check()?.rows ?? [])
        .filter((row) => row.status === 'INVALID')
        .map((row) => [...(row.values ?? []), this.errorText(row)].map(quote).join(';')),
    ];
    saveFile(new Blob(['﻿' + lines.join('\r\n')], { type: 'text/csv' }), 'contacts-invalid.csv');
  }

  private mappingParam(): string[] {
    return Object.entries(this.mapping()).map(([field, column]) => `${field}:${column}`);
  }

  private async run<T>(call: () => Promise<T>): Promise<T | null> {
    this.busy.set(true);
    this.error.set(null);
    try {
      return await call();
    } catch (error) {
      const code = problemOf(error)?.errors?.[0]?.code;
      this.error.set(
        code && ['TooManyRows', 'EmptyFile', 'UnreadableFile', 'FileTooLarge'].includes(code)
          ? `contacts.import.errors.${code}`
          : 'common.errors.saveFailed',
      );
      return null;
    } finally {
      this.busy.set(false);
    }
  }
}
