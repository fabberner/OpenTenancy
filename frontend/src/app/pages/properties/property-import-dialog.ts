import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  OnInit,
  signal,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import {
  Api,
  PropertyImportCheck,
  PropertyImportColumns,
  PropertyImportResult,
  PropertyImportRow,
  checkPropertyImport,
  downloadPropertyImportTemplate,
  importProperties,
  readPropertyImportColumns,
} from '../../api';
import { saveFile } from '../../core/files/save-file';
import { problemOf } from '../../core/forms/problem';
import { Notice } from '../../core/layout/notice';

/** The columns of the import by what they describe (backend: PropertyImportField). */
export const PROPERTY_IMPORT_GROUPS = {
  property: [
    'PROPERTY_NAME',
    'STREET',
    'HOUSE_NUMBER',
    'ZIP_CODE',
    'CITY',
    'COUNTRY',
    'PROPERTY_DESCRIPTION',
  ],
  building: [
    'BUILDING_NAME',
    'BUILDING_STREET',
    'BUILDING_HOUSE_NUMBER',
    'BUILDING_ZIP_CODE',
    'BUILDING_CITY',
    'YEAR_OF_CONSTRUCTION',
    'HISTORIC_PRESERVATION',
    'RESIDENTIAL_AREA',
    'COMMERCIAL_AREA',
    'BUILDING_FLOORS',
  ],
  unit: [
    'UNIT_NAME',
    'UNIT_TYPE',
    'FLOOR',
    'AREA',
    'HEATED_AREA',
    'ROOMS',
    'BATHROOMS',
    'BALCONIES',
    'UNIT_FLOORS',
    'GARDEN',
    'KITCHEN_ROOM',
    'BUILT_IN_KITCHEN',
    'YEAR_OF_LAST_RENOVATION',
    'SUBSIDIZED_HOUSING',
    'SUBSIDY_BINDING_UNTIL',
    'UNIT_DESCRIPTION',
  ],
} as const;
export type PropertyImportField =
  (typeof PROPERTY_IMPORT_GROUPS)[keyof typeof PROPERTY_IMPORT_GROUPS][number];
const REQUIRED: readonly PropertyImportField[] = ['PROPERTY_NAME', 'UNIT_NAME', 'UNIT_TYPE'];

type Step = 'upload' | 'mapping' | 'preview' | 'result';

/** Error codes with an own text; others are shown as "invalid value". */
const KNOWN_CODES = new Set([
  'NotBlank',
  'NotNull',
  'Size',
  'Number',
  'YesNo',
  'Date',
  'Unknown',
  'ValidZipCode',
  'HouseNumber',
  'HalfSteps',
  'AreaRequiredForType',
  'PlausibleYear',
  'DecimalMin',
  'DecimalMax',
  'Min',
  'Max',
  'PropertyDiffers',
  'DuplicateUnit',
  'PropertyArchived',
  'SubsidyBindingDate',
]);

/**
 * Import of properties, buildings and units from CSV or Excel (requirement 096): template, file, mapping of its
 * columns, check (new, existing, invalid with reasons) and import. Closes with `true` if anything was created.
 */
@Component({
  selector: 'ot-property-import-dialog',
  imports: [
    Notice,
    FormsModule,
    MatButtonModule,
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
      <h2 mat-dialog-title>{{ t('properties.import.title') }}</h2>
      <mat-dialog-content class="content">
        @if (busy()) {
          <mat-progress-bar mode="indeterminate" />
        }
        @if (error(); as key) {
          <ot-notice tone="error" role="alert" data-testid="property-import-error">{{
            t(key)
          }}</ot-notice>
        }
        @switch (step()) {
          @case ('upload') {
            <p class="hint">{{ t('properties.import.uploadHint') }}</p>
            <p class="templates">
              <button
                matButton
                type="button"
                data-testid="property-import-template-xlsx"
                (click)="template('XLSX')"
              >
                <mat-icon>download</mat-icon>
                {{ t('properties.import.templateExcel') }}
              </button>
              <button
                matButton
                type="button"
                data-testid="property-import-template-csv"
                (click)="template('CSV')"
              >
                <mat-icon>download</mat-icon>
                {{ t('properties.import.templateCsv') }}
              </button>
            </p>
            <input
              type="file"
              accept=".csv,.txt,.xlsx,text/csv,application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
              data-testid="property-import-file"
              (change)="choose($event)"
            />
          }
          @case ('mapping') {
            <p class="hint">
              {{ t('properties.import.mappingHint', { rows: columns()?.rowCount }) }}
            </p>
            @for (group of groups; track group.key) {
              <h3>{{ t('properties.import.groups.' + group.key) }}</h3>
              <div class="mapping">
                @for (field of group.fields; track field) {
                  <mat-form-field subscriptSizing="dynamic">
                    <mat-label
                      >{{ t('properties.import.fields.' + field)
                      }}{{ required(field) ? ' *' : '' }}</mat-label
                    >
                    <mat-select
                      [ngModel]="mapping()[field] ?? null"
                      (ngModelChange)="map(field, $event)"
                      [attr.data-testid]="'property-import-map-' + field"
                    >
                      <mat-option [value]="null">{{
                        t('properties.import.notImported')
                      }}</mat-option>
                      @for (header of columns()?.headers ?? []; track $index) {
                        <mat-option [value]="$index">{{ header || '#' + ($index + 1) }}</mat-option>
                      }
                    </mat-select>
                  </mat-form-field>
                }
              </div>
            }
            @if (!complete()) {
              <ot-notice tone="error" data-testid="property-import-required">
                {{ t('properties.import.required') }}
              </ot-notice>
            }
          }
          @case ('preview') {
            @if (check(); as c) {
              <p data-testid="property-import-summary">
                {{
                  t('properties.import.summary', {
                    properties: c.newProperties,
                    buildings: c.newBuildings,
                    units: c.newUnits,
                    existing: c.existing,
                    invalid: c.invalid,
                  })
                }}
              </p>
              <table class="rows" data-testid="property-import-rows">
                <thead>
                  <tr>
                    <th>{{ t('properties.import.row') }}</th>
                    <th>{{ t('properties.import.groups.property') }}</th>
                    <th>{{ t('properties.import.groups.building') }}</th>
                    <th>{{ t('properties.import.groups.unit') }}</th>
                    <th>{{ t('properties.import.status') }}</th>
                  </tr>
                </thead>
                <tbody>
                  @for (row of c.rows; track row.row) {
                    <tr
                      [class]="'status-' + row.status"
                      [attr.data-testid]="'property-import-row-' + row.row"
                    >
                      <td>{{ row.row }}</td>
                      <td>
                        {{ row.property }}
                        @if (row.newProperty) {
                          <span class="new">{{ t('properties.import.new') }}</span>
                        }
                        @if (row.archived) {
                          <span class="hint">{{ t('properties.import.archived') }}</span>
                        }
                      </td>
                      <td>
                        {{ row.building }}
                        @if (row.newBuilding && row.status === 'NEW') {
                          <span class="new">{{ t('properties.import.new') }}</span>
                        }
                      </td>
                      <td>{{ row.unit }}</td>
                      <td>{{ statusText(row) }}</td>
                    </tr>
                  }
                </tbody>
              </table>
            }
          }
          @case ('result') {
            @if (result(); as r) {
              <p data-testid="property-import-result">
                {{
                  t('properties.import.result', {
                    properties: r.properties,
                    buildings: r.buildings,
                    units: r.units,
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
            data-testid="property-import-download-invalid"
            (click)="downloadInvalid()"
          >
            <mat-icon>download</mat-icon>
            {{ t('properties.import.downloadInvalid') }}
          </button>
        }
        @if (step() === 'result') {
          <button
            matButton="filled"
            type="button"
            data-testid="property-import-close"
            (click)="close()"
          >
            {{ t('properties.import.close') }}
          </button>
        } @else {
          <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
        }
        @if (step() === 'mapping') {
          <button
            matButton="filled"
            type="button"
            data-testid="property-import-check"
            [disabled]="!complete() || busy()"
            (click)="runCheck()"
          >
            {{ t('properties.import.check') }}
          </button>
        }
        @if (step() === 'preview') {
          <button
            matButton="filled"
            type="button"
            data-testid="property-import-run"
            [disabled]="(check()?.newUnits ?? 0) === 0 || busy()"
            (click)="runImport()"
          >
            {{ t('properties.import.run', { count: check()?.newUnits ?? 0 }) }}
          </button>
        }
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .content {
      min-width: min(44rem, 80vw);
    }
    h3 {
      margin: var(--ot-space-4) 0 var(--ot-space-2);
      font: var(--mat-sys-title-small);
    }
    .templates {
      display: flex;
      flex-wrap: wrap;
      gap: var(--ot-space-2);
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
    .status-EXISTING td {
      color: var(--mat-sys-on-surface-variant);
    }
    .new {
      margin-left: var(--ot-space-1);
      padding: 0 0.4rem;
      border-radius: 0.75rem;
      background: var(--mat-sys-secondary-container);
      color: var(--mat-sys-on-secondary-container);
      font: var(--mat-sys-label-small);
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class PropertyImportDialog implements OnInit {
  private readonly api = inject(Api);
  private readonly data = inject<{ readonly file?: File } | null>(MAT_DIALOG_DATA, {
    optional: true,
  });
  private readonly ref = inject<MatDialogRef<PropertyImportDialog, boolean>>(MatDialogRef);
  private readonly transloco = inject(TranslocoService);

  protected readonly groups = Object.entries(PROPERTY_IMPORT_GROUPS).map(([key, fields]) => ({
    key,
    fields: fields as readonly PropertyImportField[],
  }));
  protected readonly step = signal<Step>('upload');
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly columns = signal<PropertyImportColumns | null>(null);
  protected readonly mapping = signal<Partial<Record<PropertyImportField, number>>>({});
  protected readonly check = signal<PropertyImportCheck | null>(null);
  protected readonly result = signal<PropertyImportResult | null>(null);
  private file: File | null = null;

  protected readonly complete = computed(() =>
    REQUIRED.every((field) => this.mapping()[field] !== undefined),
  );

  protected required(field: PropertyImportField): boolean {
    return REQUIRED.includes(field);
  }

  protected async template(format: 'XLSX' | 'CSV'): Promise<void> {
    const language = this.transloco.getActiveLang() === 'de' ? 'de' : 'en';
    const content = await this.run(() =>
      this.api.invoke(downloadPropertyImportTemplate, { format, language }),
    );
    if (content) {
      const base = language === 'de' ? 'Vorlage-Liegenschaften' : 'property-template';
      saveFile(content, `${base}.${format === 'CSV' ? 'csv' : 'xlsx'}`);
    }
  }

  ngOnInit(): void {
    // A table dropped onto the application (requirement 157) starts with its file.
    if (this.data?.file) {
      void this.read(this.data.file);
    }
  }

  protected async choose(event: Event): Promise<void> {
    const file = (event.target as HTMLInputElement).files?.[0];
    if (file) {
      await this.read(file);
    }
  }

  private async read(file: File): Promise<void> {
    this.file = file;
    const columns = await this.run(() =>
      this.api.invoke(readPropertyImportColumns, { body: { file } }),
    );
    if (columns) {
      this.columns.set(columns);
      this.mapping.set({ ...(columns.proposal as Partial<Record<PropertyImportField, number>>) });
      this.step.set('mapping');
    }
  }

  protected map(field: PropertyImportField, column: number | null): void {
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
      this.api.invoke(checkPropertyImport, {
        body: { file: this.file!, mapping: this.mappingParam() },
      }),
    );
    if (check) {
      this.check.set(check);
      this.step.set('preview');
    }
  }

  protected async runImport(): Promise<void> {
    const result = await this.run(() =>
      this.api.invoke(importProperties, {
        body: { file: this.file!, mapping: this.mappingParam() },
      }),
    );
    if (result) {
      this.result.set(result);
      this.step.set('result');
    }
  }

  protected close(): void {
    this.ref.close((this.result()?.units ?? 0) > 0);
  }

  /** The status of a row, with the reasons of an invalid one. */
  protected statusText(row: PropertyImportRow): string {
    const status = this.transloco.translate(`properties.import.statuses.${row.status}`);
    return row.status === 'INVALID' ? `${status}: ${this.errorText(row)}` : status;
  }

  /** The reasons of an invalid row, e.g. "Area: required for apartments and commercial units". */
  protected errorText(row: PropertyImportRow): string {
    return row.errors
      .map((e) => {
        const label = this.transloco.translate(`properties.import.fields.${e.field}`);
        const code = KNOWN_CODES.has(e.code) ? e.code : 'other';
        return `${label}: ${this.transloco.translate(`properties.import.codes.${code}`, { row: e.row })}`;
      })
      .join('; ');
  }

  /** The invalid rows with their original values and the reasons, to correct and import again. */
  protected downloadInvalid(): void {
    const headers = this.columns()?.headers ?? [];
    const quote = (value: string) => `"${value.replaceAll('"', '""')}"`;
    const lines = [
      [...headers, this.transloco.translate('properties.import.reason')].map(quote).join(';'),
      ...(this.check()?.rows ?? [])
        .filter((row) => row.status === 'INVALID')
        .map((row) => [...(row.values ?? []), this.errorText(row)].map(quote).join(';')),
    ];
    saveFile(new Blob(['﻿' + lines.join('\r\n')], { type: 'text/csv' }), 'properties-invalid.csv');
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
          ? `properties.import.errors.${code}`
          : 'common.errors.saveFailed',
      );
      return null;
    } finally {
      this.busy.set(false);
    }
  }
}
