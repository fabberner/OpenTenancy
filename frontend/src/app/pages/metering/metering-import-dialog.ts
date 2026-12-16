import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective } from '@jsverse/transloco';

import {
  Api,
  MeteringFilePreview,
  MeteringResultResponse,
  MeteringServiceResponse,
  importMeteringFile,
  previewMeteringFile,
} from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';

export interface MeteringImportDialogData {
  readonly service: MeteringServiceResponse;
}

/** The columns a consumption file needs; the benchmark is optional. */
const COLUMNS = [
  'billingUnit',
  'residentialUnit',
  'month',
  'service',
  'amount',
  'unit',
  'benchmark',
] as const;
type Column = (typeof COLUMNS)[number];

/**
 * Imports a consumption file of a metering company (requirement 183, decision 522): choose the file, name its
 * columns once (they are saved for the next file), import; skipped rows are listed.
 */
@Component({
  selector: 'ot-metering-import-dialog',
  imports: [
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatSelectModule,
    ReactiveFormsModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styles: `
    .content {
      display: flex;
      flex-direction: column;
      min-width: min(36rem, 80vw);
    }
    .columns {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(12rem, 1fr));
      gap: 0 var(--ot-space-3);
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
    }
    .scroll {
      overflow-x: auto;
      margin-bottom: var(--ot-space-3);
    }
    table {
      border-collapse: collapse;
      font: var(--mat-sys-body-small);
    }
    th,
    td {
      padding: 2px 10px 2px 0;
      text-align: left;
      white-space: nowrap;
    }
    .problems {
      color: var(--mat-sys-error);
      font: var(--mat-sys-body-small);
    }
  `,
  template: `
    <ng-container *transloco="let t; read: 'metering.import'">
      <h2 mat-dialog-title>{{ t('title', { name: data.service.name }) }}</h2>
      <mat-dialog-content class="content">
        <p class="hint">{{ t('hint') }}</p>
        <div>
          <input
            #fileInput
            type="file"
            hidden
            accept=".csv,.xlsx,text/csv"
            data-testid="metering-file"
            (change)="choose(fileInput)"
          />
          <button matButton="outlined" type="button" (click)="fileInput.click()">
            <mat-icon>upload_file</mat-icon>{{ t('choose') }}
          </button>
          @if (file(); as f) {
            <span class="hint" data-testid="metering-file-name">{{ f.name }}</span>
          }
        </div>
        @if (preview(); as p) {
          <div class="scroll" data-testid="metering-preview">
            <table>
              <tr>
                @for (h of p.headers; track $index) {
                  <th>{{ h }}</th>
                }
              </tr>
              @for (row of p.rows; track $index) {
                <tr>
                  @for (cell of row; track $index) {
                    <td>{{ cell }}</td>
                  }
                </tr>
              }
            </table>
          </div>
          <form [formGroup]="form" class="columns">
            @for (column of columns; track column) {
              <mat-form-field>
                <mat-label>{{ t('columns.' + column) }}</mat-label>
                <mat-select
                  [formControlName]="column"
                  [attr.data-testid]="'metering-column-' + column"
                >
                  @if (column === 'benchmark') {
                    <mat-option value="">{{ t('none') }}</mat-option>
                  }
                  @for (h of p.headers; track $index) {
                    <mat-option [value]="h">{{ h }}</mat-option>
                  }
                </mat-select>
              </mat-form-field>
            }
          </form>
        }
        @if (result(); as r) {
          <p data-testid="metering-import-result">
            {{
              t('result', {
                values: r.values,
                residential: r.residentialUnits,
                unmapped: r.unmapped,
              })
            }}
          </p>
          @if (r.problems.length) {
            <p class="problems" data-testid="metering-import-problems">
              @for (problem of r.problems; track problem.row) {
                {{ t('problems.' + problem.code, { row: problem.row }) }}
              }
            </p>
          }
        }
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button matButton type="button" [mat-dialog-close]="!!result()">
          {{ t(result() ? 'close' : 'cancel') }}
        </button>
        @if (!result()) {
          <button
            matButton="filled"
            type="button"
            data-testid="metering-import-start"
            [disabled]="busy() || !preview()"
            (click)="start()"
          >
            {{ t('start') }}
          </button>
        }
      </mat-dialog-actions>
    </ng-container>
  `,
})
export class MeteringImportDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly dialogRef = inject<MatDialogRef<MeteringImportDialog, boolean>>(MatDialogRef);
  protected readonly data = inject<MeteringImportDialogData>(MAT_DIALOG_DATA);

  protected readonly columns = COLUMNS;
  protected readonly file = signal<File | null>(null);
  protected readonly preview = signal<MeteringFilePreview | null>(null);
  protected readonly result = signal<MeteringResultResponse | null>(null);
  protected readonly busy = signal(false);

  protected readonly form = new FormGroup(
    Object.fromEntries(
      COLUMNS.map((c) => [
        c,
        new FormControl('', {
          nonNullable: true,
          validators: c === 'benchmark' ? [] : [Validators.required],
        }),
      ]),
    ) as Record<Column, FormControl<string>>,
  );

  protected async choose(input: HTMLInputElement): Promise<void> {
    const file = input.files?.[0];
    input.value = '';
    if (!file) {
      return;
    }
    this.file.set(file);
    this.result.set(null);
    this.busy.set(true);
    try {
      const preview = await this.api.invoke(previewMeteringFile, {
        id: this.data.service.id,
        body: { file },
      });
      this.preview.set(preview);
      // The saved columns of this company, where the file has them.
      const profile = preview.profile ?? this.data.service.fileProfile;
      for (const column of COLUMNS) {
        const saved = profile?.[column];
        if (saved && preview.headers.some((h) => h.trim().toLowerCase() === saved.toLowerCase())) {
          this.form.controls[column].setValue(
            preview.headers.find((h) => h.trim().toLowerCase() === saved.toLowerCase())!,
          );
        }
      }
    } catch (error) {
      this.feedback.failed(error, undefined, () => undefined);
    } finally {
      this.busy.set(false);
    }
  }

  protected async start(): Promise<void> {
    const file = this.file();
    if (!file || this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    this.busy.set(true);
    try {
      this.result.set(
        await this.api.invoke(importMeteringFile, {
          id: this.data.service.id,
          billingUnit: v.billingUnit,
          residentialUnit: v.residentialUnit,
          month: v.month,
          service: v.service,
          amount: v.amount,
          unit: v.unit,
          ...(v.benchmark ? { benchmark: v.benchmark } : {}),
          body: { file },
        }),
      );
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.dialogRef.close(true));
    } finally {
      this.busy.set(false);
    }
  }
}
