import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  OnInit,
  signal,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import {
  Api,
  WorkbookResultResponse,
  checkPropertyWorkbook,
  downloadPropertyWorkbookTemplate,
  importPropertyWorkbook,
} from '../../api';
import { saveFile } from '../../core/files/save-file';
import { Notice } from '../../core/layout/notice';

/** A workbook dropped onto the application (requirement 157) starts with its file. */
export interface PropertyWorkbookData {
  readonly file?: File;
}

type Step = 'upload' | 'preview' | 'result';
const SHEETS = ['OWNERS', 'TENANTS', 'LEASES', 'METERS', 'ACCOUNTS'] as const;

/**
 * A whole property from one workbook (requirement 156): the empty template, the check (what will be created, the rows
 * with problems) and the import. Rows with problems are left out; the user can fix them and import the file again –
 * existing properties, units and contacts are reused.
 */
@Component({
  selector: 'ot-property-workbook-dialog',
  imports: [
    Notice,
    MatButtonModule,
    MatDialogModule,
    MatIconModule,
    MatProgressBarModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; read: 'properties.workbook'">
      <h2 mat-dialog-title>{{ t('title') }}</h2>
      <mat-dialog-content class="content">
        @if (busy()) {
          <mat-progress-bar mode="indeterminate" />
        }
        @if (error(); as key) {
          <ot-notice tone="error" role="alert" data-testid="workbook-error">{{ t(key) }}</ot-notice>
        }
        @switch (step()) {
          @case ('upload') {
            <p class="hint">{{ t('hint') }}</p>
            <p>
              <button matButton type="button" data-testid="workbook-template" (click)="template()">
                <mat-icon>download</mat-icon>{{ t('template') }}
              </button>
            </p>
            <input
              type="file"
              accept=".xlsx,application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
              data-testid="workbook-file"
              (change)="choose($event)"
            />
          }
          @case ('preview') {
            @if (outcome(); as o) {
              <p data-testid="workbook-summary">{{ t('willCreate') }}</p>
              <ul class="counts">
                <li>{{ t('counts.units', { properties: o.properties, units: o.units }) }}</li>
                @for (sheet of sheets; track sheet) {
                  <li>{{ t('counts.' + sheet, { count: o.created[sheet] ?? 0 }) }}</li>
                }
              </ul>
              <!-- Requirement 222 (decision 640): the existing contacts the import uses, by sheet and row. -->
              @if (o.reused.length > 0) {
                <h3>{{ t('reused', { count: o.reused.length }) }}</h3>
                <ul class="reused" data-testid="workbook-reused">
                  @for (r of o.reused; track $index) {
                    <li>
                      {{
                        t('reusedLine', { sheet: t('sheets.' + r.sheet), row: r.row, name: r.name })
                      }}
                    </li>
                  }
                </ul>
              }
              @if (o.problems.length > 0) {
                <h3>{{ t('problems', { count: o.problems.length }) }}</h3>
                <ul class="problems" data-testid="workbook-problems">
                  @for (p of o.problems; track $index) {
                    <li>
                      {{ t('sheets.' + p.sheet) }}, {{ t('row', { row: p.row }) }}
                      @if (p.column) {
                        · {{ p.column }}
                      }
                      · {{ problem(p.code) }}
                    </li>
                  }
                </ul>
              }
            }
          }
          @case ('result') {
            <p data-testid="workbook-result">{{ t('done', { count: total() }) }}</p>
          }
        }
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        @if (step() === 'result') {
          <button matButton="filled" type="button" data-testid="workbook-close" (click)="close()">
            {{ t('close') }}
          </button>
        } @else {
          <button matButton type="button" mat-dialog-close>{{ t('cancel') }}</button>
        }
        @if (step() === 'preview') {
          <button
            matButton="filled"
            type="button"
            data-testid="workbook-run"
            [disabled]="busy()"
            (click)="runImport()"
          >
            {{ t('run') }}
          </button>
        }
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .content {
      min-width: min(40rem, 80vw);
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
    }
    .reused {
      max-height: 14rem;
      overflow: auto;
    }
    .problems {
      color: var(--mat-sys-error);
      max-height: 14rem;
      overflow: auto;
    }
  `,
})
export class PropertyWorkbookDialog implements OnInit {
  private readonly api = inject(Api);
  private readonly ref = inject<MatDialogRef<PropertyWorkbookDialog, boolean>>(MatDialogRef);
  private readonly transloco = inject(TranslocoService);
  private readonly data = inject<PropertyWorkbookData | null>(MAT_DIALOG_DATA, { optional: true });

  protected readonly sheets = SHEETS;
  protected readonly step = signal<Step>('upload');
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly outcome = signal<WorkbookResultResponse | null>(null);
  protected readonly total = computed(() => {
    const o = this.outcome();
    return o ? o.units + Object.values(o.created).reduce((sum, n) => sum + n, 0) : 0;
  });
  private file: File | null = null;

  ngOnInit(): void {
    if (this.data?.file) {
      void this.checkFile(this.data.file);
    }
  }

  protected async template(): Promise<void> {
    const language = this.transloco.getActiveLang() === 'de' ? 'de' : 'en';
    const content = await this.run(() =>
      this.api.invoke(downloadPropertyWorkbookTemplate, { language }),
    );
    if (content) {
      saveFile(content, language === 'de' ? 'Vorlage-Liegenschaft.xlsx' : 'property-workbook.xlsx');
    }
  }

  protected async choose(event: Event): Promise<void> {
    const file = (event.target as HTMLInputElement).files?.[0];
    if (file) {
      await this.checkFile(file);
    }
  }

  protected async runImport(): Promise<void> {
    const outcome = await this.run(() =>
      this.api.invoke(importPropertyWorkbook, { body: { file: this.file! } }),
    );
    if (outcome) {
      this.outcome.set(outcome);
      this.step.set('result');
    }
  }

  protected close(): void {
    this.ref.close(this.total() > 0);
  }

  /** The text of a problem code, or the code itself. */
  protected problem(code: string): string {
    const key = `properties.workbook.codes.${code}`;
    const text = this.transloco.translate(key);
    return text === key ? code : text;
  }

  private async checkFile(file: File): Promise<void> {
    this.file = file;
    const outcome = await this.run(() =>
      this.api.invoke(checkPropertyWorkbook, { body: { file } }),
    );
    if (outcome) {
      this.outcome.set(outcome);
      this.step.set('preview');
    }
  }

  private async run<T>(action: () => Promise<T>): Promise<T | null> {
    this.busy.set(true);
    this.error.set(null);
    try {
      return await action();
    } catch {
      this.error.set('failed');
      return null;
    } finally {
      this.busy.set(false);
    }
  }
}
