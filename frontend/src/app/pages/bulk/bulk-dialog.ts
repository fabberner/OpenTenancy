import {
  ChangeDetectionStrategy,
  Component,
  OnInit,
  computed,
  inject,
  signal,
} from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective } from '@jsverse/transloco';

import {
  Api,
  BulkRunItemResponse,
  BulkRunResponse,
  listBulkRunItems,
  previewBulkRun,
  startBulkRun,
} from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { Notice } from '../../core/layout/notice';
import { HelpLink } from '../../help/help-link';
import { validationMessage } from '../../core/forms/validation-messages';
import { BULK_FIELDS, BulkField, BulkKind, bulkCode, bulkDetails } from './bulk';

export interface BulkDialogData {
  readonly kind: BulkKind;
  /** Leases, rent increases, properties or statement runs; empty for the default selection of the kind. */
  readonly selection: readonly number[];
  /** Fixed parameters, e.g. the property of a comparative increase. */
  readonly parameters?: Readonly<Record<string, string>>;
  /** Choices for the property field. */
  readonly properties?: readonly { id: number; name: string }[];
}

/** Items shown in the preview; the run page lists all. */
const PREVIEW_ITEMS = 100;

/**
 * A bulk run (requirement 026): parameters, then the preview per item, then start. The run continues in the
 * background; the dialog returns the started run.
 */
@Component({
  selector: 'ot-bulk-dialog',
  imports: [
    ReactiveFormsModule,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    MatProgressBarModule,
    MatSelectModule,
    HelpLink,
    Notice,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: '../leases/lease-dialogs.scss',
  styles: `
    .items {
      max-height: 50vh;
      overflow: auto;
      margin: 0;
      padding: 0;
      list-style: none;
    }
    .items li {
      padding: 0.375rem 0;
      border-bottom: 1px solid var(--mat-sys-outline-variant);
    }
    .skipped {
      color: var(--mat-sys-on-surface-variant);
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
    }
  `,
  template: `
    <ng-container *transloco="let t; currentLang as lang">
      <h2 mat-dialog-title>{{ t('bulk.kinds.' + data.kind) }}</h2>
      <mat-dialog-content class="content">
        @if (!run()) {
          <p class="hint">{{ t('bulk.hints.' + data.kind) }}</p>
          <form [formGroup]="form" class="content" (ngSubmit)="preview()">
            <ng-container formGroupName="parameters">
              @for (field of fields; track field) {
                <mat-form-field>
                  <mat-label>{{ t('bulk.fields.' + field) }}</mat-label>
                  @switch (field) {
                    @case ('propertyId') {
                      <mat-select [formControlName]="field" [attr.data-testid]="'bulk-' + field">
                        @for (p of data.properties ?? []; track p.id) {
                          <mat-option [value]="'' + p.id">{{ p.name }}</mat-option>
                        }
                      </mat-select>
                    }
                    @case ('channel') {
                      <mat-select [formControlName]="field" data-testid="bulk-channel">
                        <mat-option value="POST">{{ t('bulk.channels.POST') }}</mat-option>
                        <mat-option value="EMAIL">{{ t('bulk.channels.EMAIL') }}</mat-option>
                      </mat-select>
                    }
                    @case ('justification') {
                      <textarea
                        matInput
                        rows="2"
                        [formControlName]="field"
                        data-testid="bulk-justification"
                      ></textarea>
                    }
                    @default {
                      <input
                        matInput
                        [type]="numeric(field) ? 'number' : 'date'"
                        [formControlName]="field"
                        [attr.data-testid]="'bulk-' + field"
                      />
                    }
                  }
                  @if (message(field); as m) {
                    <mat-error>{{ t(m.key, m.params) }}</mat-error>
                  }
                </mat-form-field>
              }
            </ng-container>
          </form>
        } @else {
          @let r = run()!;
          <p data-testid="bulk-preview-summary">
            {{ t('bulk.preview', { ready: r.counts.pending, skipped: r.counts.skipped }) }}
          </p>
          @if (foreignLaw(); as count) {
            <ot-notice tone="warning" icon="gavel" data-testid="bulk-foreign-law"
              >{{ t('bulk.foreignLaw', { count }) }}
              <ot-help-link chapter="jurisdictions" anchor="framework" />
            </ot-notice>
          }
          <ul class="items" data-testid="bulk-preview-items">
            @for (item of items(); track item.id) {
              <li [class.skipped]="item.status !== 'PENDING'">
                <div>{{ item.label }}</div>
                <div class="hint">
                  @if (item.status === 'PENDING') {
                    {{ bulkDetails(item, t, lang) }}
                  } @else {
                    {{ t('bulk.statuses.SKIPPED') }}: {{ bulkCode(item.resultCode ?? '', t) }}
                  }
                </div>
              </li>
            }
          </ul>
          @if (r.counts.total > items().length) {
            <p class="hint">{{ t('bulk.more', { count: r.counts.total - items().length }) }}</p>
          }
        }
        @if (busy()) {
          <mat-progress-bar mode="indeterminate" />
        }
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
        @if (!run()) {
          <button
            matButton="filled"
            type="button"
            data-testid="bulk-preview"
            [disabled]="busy()"
            (click)="preview()"
          >
            {{ t('bulk.showPreview') }}
          </button>
        } @else {
          <button
            matButton="filled"
            type="button"
            data-testid="bulk-start"
            [disabled]="busy() || !run()!.counts.pending"
            (click)="start()"
          >
            {{ t('bulk.start', { count: run()!.counts.pending }) }}
          </button>
        }
      </mat-dialog-actions>
    </ng-container>
  `,
})
export class BulkDialog implements OnInit {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly dialogRef = inject<MatDialogRef<BulkDialog, BulkRunResponse>>(MatDialogRef);
  protected readonly data = inject<BulkDialogData>(MAT_DIALOG_DATA);

  protected readonly fields = BULK_FIELDS[this.data.kind];
  protected readonly run = signal<BulkRunResponse | undefined>(undefined);
  protected readonly items = signal<readonly BulkRunItemResponse[]>([]);
  protected readonly busy = signal(false);
  /** Items of properties outside Germany whose letters refer to German law (decision 202, requirement 217). */
  protected readonly foreignLaw = computed(
    () => this.items().filter((i) => i.status === 'PENDING' && i.details['jurisdiction']).length,
  );
  protected readonly bulkCode = bulkCode;
  protected readonly bulkDetails = bulkDetails;

  protected readonly form = new FormGroup({
    parameters: new FormGroup(
      Object.fromEntries(
        this.fields.map((field) => [
          field,
          new FormControl(defaultValue(field, this.data), { nonNullable: true }),
        ]),
      ),
    ),
  });

  ngOnInit(): void {
    if (!this.fields.length) {
      void this.preview();
    }
  }

  protected numeric(field: BulkField): boolean {
    return field === 'perSquareMeter' || field === 'percentage';
  }

  protected message(field: BulkField) {
    return validationMessage(this.form.controls.parameters.controls[field].errors);
  }

  protected async preview(): Promise<void> {
    const entered = Object.entries(this.form.controls.parameters.getRawValue())
      .map(([key, value]) => [key, String(value ?? '').trim()])
      .filter(([, value]) => value !== '');
    this.busy.set(true);
    try {
      const run = await this.api.invoke(previewBulkRun, {
        body: {
          kind: this.data.kind,
          parameters: { ...this.data.parameters, ...Object.fromEntries(entered) },
          selection: [...this.data.selection],
        },
      });
      const items = await this.api.invoke(listBulkRunItems, { id: run.id, size: PREVIEW_ITEMS });
      this.items.set(items.items);
      this.run.set(run);
    } catch (error) {
      this.feedback.failed(error, this.form, () => this.dialogRef.close());
    } finally {
      this.busy.set(false);
    }
  }

  protected async start(): Promise<void> {
    const run = this.run();
    if (!run) {
      return;
    }
    this.busy.set(true);
    try {
      this.dialogRef.close(
        await this.api.invoke(startBulkRun, { id: run.id, body: { version: run.version } }),
      );
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.dialogRef.close());
    } finally {
      this.busy.set(false);
    }
  }
}

function defaultValue(field: BulkField, data: BulkDialogData): string {
  const today = new Date();
  const iso = (d: Date) =>
    `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
  switch (field) {
    case 'receivedDate':
    case 'sentDate':
      return iso(today);
    case 'periodFrom':
      return `${today.getFullYear() - 1}-01-01`;
    case 'periodTo':
      return `${today.getFullYear() - 1}-12-31`;
    case 'channel':
      return 'POST';
    case 'propertyId':
      return data.properties?.length === 1 ? String(data.properties[0].id) : '';
    default:
      return '';
  }
}
