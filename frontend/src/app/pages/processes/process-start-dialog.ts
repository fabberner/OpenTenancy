import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  resource,
  signal,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import {
  Api,
  ProcessResponse,
  listProcessTemplates,
  previewProcess,
  startProcess,
} from '../../api';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { formatDate } from '../../core/format';
import { ProcessObject, templatesFor } from './processes';
import { Notice } from '../../core/layout/notice';

/** Shipped templates whose reference date has a name of its own (key `processes.referenceLabels.<code>`). */
const NAMED_REFERENCES: ReadonlySet<string> = new Set([
  'UTILITY_STATEMENT',
  'ANNUAL_INSPECTION',
  'METER_READING',
  'SHUT_OFF_VALVES',
]);

export interface ProcessStartDialogData {
  readonly object: ProcessObject;
  /** Template chosen first, e.g. from a suggestion. */
  readonly templateCode?: string;
}

/**
 * Starts a process template on an object (requirement 062): the template of the object type, the reference date
 * (derived from the object if empty), the steps with their deadlines, and the steps that look already done.
 */
@Component({
  selector: 'ot-process-start-dialog',
  imports: [
    Notice,
    DATE_PICKER,
    FormsModule,
    MatButtonModule,
    MatCheckboxModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    MatTooltipModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: '../leases/lease-dialogs.scss',
  template: `
    <ng-container *transloco="let t; currentLang as lang">
      <h2 mat-dialog-title>{{ t('processes.start') }}</h2>
      <mat-dialog-content class="content">
        <mat-form-field>
          <mat-label>{{ t('processes.fields.template') }}</mat-label>
          <mat-select
            [ngModel]="templateCode()"
            (ngModelChange)="choose($event)"
            data-testid="process-start-template"
          >
            @for (tpl of templates(); track tpl.code) {
              <mat-option [value]="tpl.code" [attr.data-testid]="'process-template-' + tpl.code">
                {{ tpl.name }}
              </mat-option>
            }
          </mat-select>
        </mat-form-field>
        @if (selected(); as tpl) {
          @if (tpl.description) {
            <p class="hint">{{ tpl.description }}</p>
          }
          <mat-form-field>
            <mat-label>{{ referenceLabel(tpl, t) }}</mat-label>
            <input
              matInput
              [matDatepicker]="pickerReference"
              [ngModel]="referenceDate()"
              (ngModelChange)="referenceDate.set($event || null)"
              [required]="referenceRequired()"
              data-testid="process-start-reference"
            />
            <mat-datepicker-toggle matIconSuffix [for]="pickerReference" />
            <mat-datepicker #pickerReference />
            <mat-hint data-testid="process-start-reference-hint">{{
              referenceRequired() ? t('processes.referenceRequired') : t('processes.referenceHint')
            }}</mat-hint>
          </mat-form-field>
          @if (preview.error()) {
            <ot-notice tone="error" role="alert" data-testid="process-start-error">
              {{ t('common.errors.loadFailed') }}
            </ot-notice>
          } @else if (preview.hasValue() && !referenceRequired()) {
            <ol class="preview" data-testid="process-start-preview">
              @for (s of preview.value().steps; track s.position) {
                <li>
                  <span class="date">{{ formatDate(s.dueDate, lang) }}</span>
                  <span class="title">{{ s.title }}</span>
                  @if (s.alreadyDone) {
                    <mat-checkbox
                      [checked]="done().has(s.position)"
                      (change)="toggle(s.position, $event.checked)"
                      [attr.data-testid]="'process-start-done-' + s.position"
                    >
                      {{ t('processes.alreadyDone') }}
                    </mat-checkbox>
                  }
                </li>
              }
            </ol>
          }
        }
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
        <span [matTooltip]="missing() ? t(missing()!) : ''">
          <button
            matButton="filled"
            type="button"
            data-testid="process-start-save"
            [disabled]="busy() || missing() !== null"
            (click)="start()"
          >
            {{ t('processes.startButton') }}
          </button>
        </span>
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .preview {
      margin: 0;
      padding-left: var(--ot-space-5);
      display: flex;
      flex-direction: column;
      gap: var(--ot-space-1);
    }
    .preview li {
      display: flex;
      flex-wrap: wrap;
      gap: 0 var(--ot-space-3);
      align-items: baseline;
    }
    .date {
      min-width: 6rem;
      color: var(--mat-sys-on-surface-variant);
    }
    .title {
      flex: 1;
      min-width: 10rem;
    }
  `,
})
export class ProcessStartDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly transloco = inject(TranslocoService);
  private readonly dialogRef =
    inject<MatDialogRef<ProcessStartDialog, ProcessResponse>>(MatDialogRef);
  protected readonly data = inject<ProcessStartDialogData>(MAT_DIALOG_DATA);

  protected readonly busy = signal(false);
  protected readonly templateCode = signal<string | null>(this.data.templateCode ?? null);
  protected readonly referenceDate = signal<string | null>(null);
  protected readonly done = signal<ReadonlySet<number>>(new Set());
  protected readonly formatDate = formatDate;

  private readonly allTemplates = resource({
    params: () => ({ language: this.transloco.getActiveLang() }),
    loader: ({ params }) => this.api.invoke(listProcessTemplates, params),
  });
  protected readonly templates = computed(() =>
    this.allTemplates.hasValue()
      ? templatesFor(this.allTemplates.value(), this.data.object.type)
      : [],
  );
  protected readonly selected = computed(
    () => this.templates().find((t) => t.code === this.templateCode()) ?? null,
  );
  protected readonly preview = resource({
    params: () => {
      const code = this.templateCode();
      return code
        ? {
            templateCode: code,
            objectType: this.data.object.type,
            objectId: this.data.object.id,
            ...(this.referenceDate() ? { referenceDate: this.referenceDate()! } : {}),
          }
        : undefined;
    },
    loader: async ({ params }) => {
      const preview = await this.api.invoke(previewProcess, params);
      // Steps that look done are confirmed by default; the user can untick them.
      this.done.set(new Set(preview.steps.filter((s) => s.alreadyDone).map((s) => s.position)));
      return preview;
    },
  });

  /** The object has no date for the template's reference: the date must be entered first. */
  protected readonly referenceRequired = computed(
    () => this.preview.hasValue() && this.preview.value().referenceRequired,
  );

  /** Why "Start" is not possible yet, as a translation key; null when it is. */
  protected readonly missing = computed<string | null>(() => {
    if (!this.templateCode()) {
      return 'processes.missing.template';
    }
    if (this.referenceRequired()) {
      return 'processes.missing.reference';
    }
    return this.preview.hasValue() ? null : 'processes.missing.preview';
  });

  /** Shipped templates name their date ("Reading date"); own templates the kind of reference. */
  protected referenceLabel(
    template: { code: string; reference: string },
    t: (key: string) => string,
  ): string {
    return NAMED_REFERENCES.has(template.code)
      ? t('processes.referenceLabels.' + template.code)
      : t('processes.references.' + template.reference);
  }

  protected choose(code: string): void {
    this.templateCode.set(code);
    this.referenceDate.set(null);
  }

  protected toggle(position: number, checked: boolean): void {
    const next = new Set(this.done());
    if (checked) {
      next.add(position);
    } else {
      next.delete(position);
    }
    this.done.set(next);
  }

  protected async start(): Promise<void> {
    const code = this.templateCode();
    if (!code) {
      return;
    }
    this.busy.set(true);
    try {
      const started = await this.api.invoke(startProcess, {
        body: {
          templateCode: code,
          objectType: this.data.object.type,
          objectId: this.data.object.id,
          ...(this.referenceDate() ? { referenceDate: this.referenceDate()! } : {}),
          doneSteps: [...this.done()],
        },
      });
      this.feedback.saved();
      this.dialogRef.close(started);
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.preview.reload());
    } finally {
      this.busy.set(false);
    }
  }
}
