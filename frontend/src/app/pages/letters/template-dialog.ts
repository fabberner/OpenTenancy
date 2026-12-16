import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  resource,
  signal,
} from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { debounceTime, from, merge, of, startWith, switchMap } from 'rxjs';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatChipsModule } from '@angular/material/chips';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import {
  Api,
  LetterTemplateRequest,
  LetterTemplateResponse,
  TemplateFinding,
  checkLetterTemplate,
  createLetterTemplate,
  listLetterPlaceholders,
  updateLetterTemplate,
} from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { validationMessage } from '../../core/forms/validation-messages';
import { TemplateEditor } from '../../core/template-editor/template-editor';
import { EditorFinding, EditorVariable } from '../../core/template-editor/template-model';
import { findingMessage } from '../../core/template-editor/template-findings';
import { TEMPLATE_CATEGORIES, TemplateCategory } from './letters';
import { Flag } from '../../core/i18n/flag';
import { Truncated } from '../../core/layout/truncated';

export type TemplateDialogResult = LetterTemplateResponse | 'reload' | undefined;

/**
 * Create or change a letter template (ADR-015): plain text with placeholders from the list of the
 * category; paragraphs by blank lines, **bold** as the only formatting.
 */
@Component({
  selector: 'ot-template-dialog',
  imports: [
    Truncated,
    Flag,
    ReactiveFormsModule,
    MatButtonModule,
    MatCheckboxModule,
    MatChipsModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    MatTooltipModule,
    TemplateEditor,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: '../leases/lease-dialogs.scss',
  styles: `
    .placeholders {
      margin-bottom: var(--ot-space-4);
    }
    .placeholders p {
      margin: 0 0 var(--ot-space-1);
      color: var(--mat-sys-on-surface-variant);
    }
    .editor-label {
      display: block;
      margin-bottom: var(--ot-space-1);
      font: var(--mat-sys-body-small);
      color: var(--mat-sys-on-surface-variant);
    }
    .editor-hint,
    .editor-error {
      margin: var(--ot-space-1) 0 var(--ot-space-3);
      font: var(--mat-sys-body-small);
      color: var(--mat-sys-on-surface-variant);
    }
    .editor-error {
      color: var(--mat-sys-error);
    }
    .findings {
      margin: 0 0 var(--ot-space-4);
      padding-left: 1.25rem;
      font: var(--mat-sys-body-small);
    }
    .findings .ERROR {
      color: var(--mat-sys-error);
    }
  `,
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>
        {{ template ? t('letters.templates.editTitle') : t('letters.templates.createTitle') }}
      </h2>
      <form [formGroup]="form" (ngSubmit)="save()">
        <mat-dialog-content class="content">
          <div class="row">
            <mat-form-field>
              <mat-label>{{ t('letters.templates.fields.name') }}</mat-label>
              <input matInput formControlName="name" data-testid="template-name" />
              @if (message('name'); as m) {
                <mat-error>{{ t(m.key, m.params) }}</mat-error>
              }
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('letters.templates.fields.category') }}</mat-label>
              <mat-select formControlName="category" data-testid="template-category">
                @for (c of categories; track c) {
                  <mat-option [value]="c">{{ t('letters.categories.' + c) }}</mat-option>
                }
              </mat-select>
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('letters.templates.fields.language') }}</mat-label>
              <mat-select formControlName="language" data-testid="template-language">
                <mat-select-trigger>
                  @if (form.controls.language.value; as code) {
                    <span class="ot-flag-value"
                      ><ot-flag [language]="code" /><span class="ot-flag-name" otTruncated>{{
                        t('languages.' + code)
                      }}</span></span
                    >
                  }
                </mat-select-trigger>
                <mat-option value="de"
                  ><ot-flag language="de" /><span class="ot-flag-name" otTruncated>{{
                    t('languages.de')
                  }}</span></mat-option
                >
                <mat-option value="en"
                  ><ot-flag language="en" /><span class="ot-flag-name" otTruncated>{{
                    t('languages.en')
                  }}</span></mat-option
                >
              </mat-select>
            </mat-form-field>
          </div>
          <mat-form-field>
            <mat-label>{{ t('letters.fields.subject') }}</mat-label>
            <input matInput formControlName="subject" data-testid="template-subject" />
            @if (message('subject'); as m) {
              <mat-error>{{ t(m.key, m.params) }}</mat-error>
            }
          </mat-form-field>
          <span class="editor-label" id="template-body-label">{{ t('letters.fields.body') }}</span>
          <ot-template-editor
            #bodyEditor
            formControlName="body"
            mode="letter-text"
            testId="template-body"
            [label]="t('letters.fields.body')"
            [variables]="variables()"
            [findings]="bodyFindings()"
          />
          @if (message('body'); as m) {
            <p class="editor-error">{{ t(m.key, m.params) }}</p>
          } @else {
            <p class="editor-hint">{{ t('letters.bodyHint') }}</p>
          }
          @if (findings().length > 0) {
            <ul class="findings" data-testid="template-findings">
              @for (f of findings(); track $index) {
                <li [class]="f.severity">{{ f.text }}</li>
              }
            </ul>
          }
          <div class="placeholders" data-testid="template-placeholders">
            <p>{{ t('letters.templates.placeholderHint') }}</p>
            <mat-chip-set>
              @for (key of keys(); track key) {
                <mat-chip
                  [matTooltip]="t('letters.placeholders.' + key)"
                  (click)="insert(bodyEditor, key)"
                  [attr.data-testid]="'placeholder-' + key"
                >
                  {{ placeholder(key) }}
                </mat-chip>
              }
            </mat-chip-set>
          </div>
          <mat-checkbox formControlName="active">{{
            t('letters.templates.fields.active')
          }}</mat-checkbox>
        </mat-dialog-content>
        <mat-dialog-actions align="end">
          <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
          <button
            matButton="filled"
            type="submit"
            data-testid="template-save"
            [disabled]="saving()"
          >
            {{ t('common.save') }}
          </button>
        </mat-dialog-actions>
      </form>
    </ng-container>
  `,
})
export class TemplateDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly dialogRef =
    inject<MatDialogRef<TemplateDialog, TemplateDialogResult>>(MatDialogRef);
  protected readonly template = inject<LetterTemplateResponse | undefined>(MAT_DIALOG_DATA);
  private readonly transloco = inject(TranslocoService);

  protected readonly categories = TEMPLATE_CATEGORIES;
  protected readonly saving = signal(false);
  protected readonly form = new FormGroup({
    name: new FormControl(this.template?.name ?? '', {
      nonNullable: true,
      validators: [Validators.required, Validators.maxLength(100)],
    }),
    category: new FormControl<TemplateCategory>(
      { value: this.template?.category ?? 'TENANT', disabled: !!this.template?.shipped },
      { nonNullable: true },
    ),
    /** Language of the letters (requirement 057); shipped templates keep theirs. */
    language: new FormControl<string>(
      { value: this.template?.language ?? 'de', disabled: !!this.template?.shipped },
      { nonNullable: true },
    ),
    subject: new FormControl(this.template?.subject ?? '', {
      nonNullable: true,
      validators: [Validators.required, Validators.maxLength(200)],
    }),
    body: new FormControl(this.template?.body ?? '', {
      nonNullable: true,
      validators: [Validators.required, Validators.maxLength(10000)],
    }),
    active: new FormControl(this.template?.active ?? true, { nonNullable: true }),
  });
  private readonly category = toSignal(this.form.controls.category.valueChanges, {
    initialValue: this.form.controls.category.value,
  });
  private readonly placeholders = resource({
    loader: () => this.api.invoke(listLetterPlaceholders),
  });
  /** Placeholders of the chosen category. */
  protected readonly keys = computed(() =>
    this.placeholders.hasValue()
      ? (this.placeholders.value().find((p) => p.category === this.category())?.keys ?? [])
      : [],
  );

  /** The placeholders of the category for the completion, described in the UI language. */
  protected readonly variables = computed<readonly EditorVariable[]>(() =>
    this.keys().map((key) => ({
      name: key,
      kind: 'TEXT',
      description: this.transloco.translate('letters.placeholders.' + key),
      fields: [],
    })),
  );

  /** The server check while typing (requirement 054): positions in the editor, a list below it. */
  private readonly checked = toSignal(
    merge(
      this.form.controls.body.valueChanges,
      this.form.controls.subject.valueChanges,
      this.form.controls.category.valueChanges,
    ).pipe(
      startWith(null),
      debounceTime(500),
      switchMap(() => {
        const v = this.form.getRawValue();
        if (!v.body && !v.subject) {
          return of({ subject: [], body: [] });
        }
        return from(
          this.api
            .invoke(checkLetterTemplate, {
              body: { category: v.category, subject: v.subject, body: v.body },
            })
            .catch(() => ({ subject: [] as TemplateFinding[], body: [] as TemplateFinding[] })),
        );
      }),
    ),
    { initialValue: { subject: [] as TemplateFinding[], body: [] as TemplateFinding[] } },
  );

  protected readonly bodyFindings = computed<readonly EditorFinding[]>(() =>
    this.checked().body.map((f) => ({
      line: f.line,
      column: f.column,
      severity: f.severity,
      message: findingMessage(this.transloco, f),
      // The placeholder is reported by its key; the mark covers the braces too.
      length:
        f.code === 'UNKNOWN_PLACEHOLDER'
          ? (f.params['name']?.length ?? 0) + 4
          : (f.params['name']?.length ?? 2),
    })),
  );

  protected readonly findings = computed(() => [
    ...this.checked().subject.map((f) => ({
      severity: f.severity,
      text: `${this.transloco.translate('letters.fields.subject')}: ${findingMessage(this.transloco, f)}`,
    })),
    ...this.checked().body.map((f) => ({
      severity: f.severity,
      text: `${this.transloco.translate('templates.findings.at', { line: f.line })}: ${findingMessage(this.transloco, f)}`,
    })),
  ]);

  protected message(field: 'name' | 'subject' | 'body') {
    const errors = this.form.controls[field].errors;
    if (errors?.['server'] === 'UnknownPlaceholder') {
      return { key: 'letters.templates.unknownPlaceholder' };
    }
    return validationMessage(errors);
  }

  /** The placeholder as written in the text. */
  protected placeholder(key: string): string {
    return `{{${key}}}`;
  }

  /** Inserts the placeholder at the cursor of the editor. */
  protected insert(editor: TemplateEditor, key: string): void {
    editor.insert(this.placeholder(key));
  }

  protected async save(): Promise<void> {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    const body: LetterTemplateRequest = {
      name: v.name.trim(),
      category: v.category,
      subject: v.subject.trim(),
      body: v.body,
      active: v.active,
      language: v.language,
    };
    this.saving.set(true);
    try {
      const saved = this.template
        ? await this.api.invoke(updateLetterTemplate, {
            id: this.template.id,
            body: { ...body, version: this.template.version },
          })
        : await this.api.invoke(createLetterTemplate, { body });
      this.feedback.saved();
      this.dialogRef.close(saved);
    } catch (error) {
      this.feedback.failed(error, this.form, () => this.dialogRef.close('reload'));
    } finally {
      this.saving.set(false);
    }
  }
}
