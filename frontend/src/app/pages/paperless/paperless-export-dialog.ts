import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  resource,
  signal,
} from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective } from '@jsverse/transloco';
import { debounceTime, startWith } from 'rxjs';

import {
  Api,
  PaperlessExportResponse,
  createPaperlessBulkExport,
  createPaperlessExport,
  previewPaperlessBulkExport,
  previewPaperlessExport,
} from '../../api';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';
import { PropertyOptions } from '../../core/list/property-options';
import { problemOf } from '../../core/forms/problem';
import { DOCUMENT_CATEGORIES, DocumentCategory } from '../documents/document-files';
import { Notice } from '../../core/layout/notice';

/** Problems the dialog names; others are shown as a general error. */
const KNOWN_PROBLEMS = new Set(['PAPERLESS_NOT_CONNECTED', 'PAPERLESS_CONNECTION']);

/** Some documents (from a list or a document), or a bulk export with filters (administrators). */
export type PaperlessExportDialogData =
  { readonly documentIds: readonly number[] } | { readonly bulk: true };

/**
 * Confirms sending documents to Paperless-ngx (requirement 169, decisions 449–452): how many are sent, which are
 * skipped and why, and a warning when documents with personal data of tenants are among them – sending is allowed
 * anyway. Closes with the export that was started.
 */
@Component({
  selector: 'ot-paperless-export-dialog',
  imports: [
    Notice,
    DATE_PICKER,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatProgressBarModule,
    MatSelectModule,
    ReactiveFormsModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let g">
      <ng-container *transloco="let t; read: 'paperless.export'">
        <h2 mat-dialog-title>{{ bulk ? t('bulkTitle') : t('title') }}</h2>
        <mat-dialog-content class="content">
          @if (bulk) {
            <p class="hint">{{ t('bulkHint') }}</p>
            <form [formGroup]="filter" class="filters">
              <mat-form-field subscriptSizing="dynamic">
                <mat-label>{{ t('property') }}</mat-label>
                <mat-select formControlName="propertyId" data-testid="paperless-export-property">
                  <mat-option [value]="null">{{ t('allProperties') }}</mat-option>
                  @for (p of properties.options(); track p.value) {
                    <mat-option [value]="p.value">{{ p.label }}</mat-option>
                  }
                </mat-select>
              </mat-form-field>
              <mat-form-field subscriptSizing="dynamic">
                <mat-label>{{ t('category') }}</mat-label>
                <mat-select formControlName="category" data-testid="paperless-export-category">
                  <mat-option [value]="null">{{ t('allCategories') }}</mat-option>
                  @for (c of categories; track c) {
                    <mat-option [value]="c">{{ g('documents.categories.' + c) }}</mat-option>
                  }
                </mat-select>
              </mat-form-field>
              <mat-form-field subscriptSizing="dynamic">
                <mat-label>{{ t('from') }}</mat-label>
                <input matInput [matDatepicker]="fromPicker" formControlName="from" />
                <mat-datepicker-toggle matIconSuffix [for]="fromPicker" />
                <mat-datepicker #fromPicker />
              </mat-form-field>
              <mat-form-field subscriptSizing="dynamic">
                <mat-label>{{ t('to') }}</mat-label>
                <input matInput [matDatepicker]="toPicker" formControlName="to" />
                <mat-datepicker-toggle matIconSuffix [for]="toPicker" />
                <mat-datepicker #toPicker />
              </mat-form-field>
            </form>
          }
          @if (preview.isLoading()) {
            <mat-progress-bar mode="indeterminate" />
          }
          @if (preview.hasValue() && preview.value(); as p) {
            <p data-testid="paperless-export-count">
              {{ t('count', { count: p.toSend, total: p.total }) }}
            </p>
            @if (skippedReasons().length) {
              <ul class="skipped" data-testid="paperless-export-skipped">
                @for (s of skippedReasons(); track s.reason) {
                  <li>{{ t('skipped.' + s.reason, { count: s.count }) }}</li>
                }
              </ul>
            }
            @if (p.personalData > 0) {
              <ot-notice tone="warning" role="alert" data-testid="paperless-export-personal"
                ><span>{{
                  p.personalData === 1
                    ? t('personalDataOne')
                    : t('personalData', { count: p.personalData })
                }}</span>
              </ot-notice>
            }
          }
          @if (problem(); as code) {
            <ot-notice tone="error" role="alert">{{ t('problem.' + code) }}</ot-notice>
          }
        </mat-dialog-content>
        <mat-dialog-actions align="end">
          <button matButton type="button" mat-dialog-close>{{ t('cancel') }}</button>
          <button
            matButton="filled"
            type="button"
            data-testid="paperless-export-confirm"
            [disabled]="busy() || !canSend()"
            (click)="send()"
          >
            <mat-icon>send</mat-icon>{{ t('send') }}
          </button>
        </mat-dialog-actions>
      </ng-container>
    </ng-container>
  `,
  styles: `
    .content {
      display: flex;
      flex-direction: column;
      gap: var(--ot-space-2);
      min-width: min(32rem, 80vw);
    }
    .filters {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(12rem, 1fr));
      gap: var(--ot-space-2);
    }
    .hint,
    .skipped {
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
    }
  `,
})
export class PaperlessExportDialog {
  private readonly api = inject(Api);
  private readonly dialogRef =
    inject<MatDialogRef<PaperlessExportDialog, PaperlessExportResponse>>(MatDialogRef);
  private readonly data = inject<PaperlessExportDialogData>(MAT_DIALOG_DATA);
  protected readonly properties = inject(PropertyOptions);
  protected readonly categories = DOCUMENT_CATEGORIES.filter((c) => c !== 'PICTURE');
  protected readonly bulk = 'bulk' in this.data;
  protected readonly busy = signal(false);
  protected readonly problem = signal<string | null>(null);

  protected readonly filter = new FormGroup({
    propertyId: new FormControl<string | null>(null),
    category: new FormControl<DocumentCategory | null>(null),
    from: new FormControl<string | null>(null),
    to: new FormControl<string | null>(null),
  });
  private readonly filterValue = toSignal(
    this.filter.valueChanges.pipe(startWith(this.filter.value), debounceTime(200)),
    { initialValue: this.filter.value },
  );

  protected readonly preview = resource({
    params: () => (this.bulk ? { bulk: this.bulkBody() } : { ids: this.documentIds() }),
    loader: ({ params }) =>
      'bulk' in params && params.bulk
        ? this.api.invoke(previewPaperlessBulkExport, { body: params.bulk })
        : this.api.invoke(previewPaperlessExport, {
            body: { documentIds: [...(params.ids ?? [])] },
          }),
  });
  protected readonly skippedReasons = computed(() => {
    const skipped = this.preview.hasValue() ? (this.preview.value()?.skipped ?? {}) : {};
    return Object.entries(skipped)
      .filter(([, count]) => (count ?? 0) > 0)
      .map(([reason, count]) => ({ reason, count }));
  });
  protected readonly canSend = computed(
    () => this.preview.hasValue() && (this.preview.value()?.toSend ?? 0) > 0,
  );

  private documentIds(): readonly number[] {
    return 'documentIds' in this.data ? this.data.documentIds : [];
  }

  private bulkBody() {
    const v = this.filterValue();
    return {
      ...(v.propertyId ? { propertyId: Number(v.propertyId) } : {}),
      ...(v.category ? { category: v.category } : {}),
      ...(v.from ? { from: v.from } : {}),
      ...(v.to ? { to: v.to } : {}),
    };
  }

  protected async send(): Promise<void> {
    this.busy.set(true);
    this.problem.set(null);
    try {
      const started = this.bulk
        ? await this.api.invoke(createPaperlessBulkExport, { body: this.bulkBody() })
        : await this.api.invoke(createPaperlessExport, {
            body: { documentIds: [...this.documentIds()] },
          });
      this.dialogRef.close(started);
    } catch (error) {
      const code = problemOf(error)?.code;
      this.problem.set(code && KNOWN_PROBLEMS.has(code) ? code : 'PAPERLESS_ERROR');
    } finally {
      this.busy.set(false);
    }
  }
}
