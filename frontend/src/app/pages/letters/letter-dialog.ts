import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  inject,
  OnInit,
  resource,
  signal,
  untracked,
} from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatTooltipModule } from '@angular/material/tooltip';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective } from '@jsverse/transloco';
import { toSignal } from '@angular/core/rxjs-interop';

import {
  Api,
  LetterDraftRequest,
  LetterPreviewResponse,
  LetterTemplateResponse,
  LetterWrittenResponse,
  getLease,
  listLetterTemplates,
  previewLetter,
  writeLetter,
} from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { validationMessage } from '../../core/forms/validation-messages';
import { germanLegalText } from '../../core/jurisdiction/jurisdiction';
import { LetterTarget, categoriesFor } from './letters';
import { FieldInfo } from '../../core/forms/field-info';
import { Notice } from '../../core/layout/notice';

export interface LetterDialogData {
  readonly target: LetterTarget;
  /** Code of the template chosen first, e.g. CONTRACTOR_ORDER. */
  readonly templateCode?: string;
}

/**
 * Write a letter from a template (requirement 019): the text is filled in and can be changed for
 * this letter, the preview shows it for the recipient; then PDF or email.
 */
@Component({
  selector: 'ot-letter-dialog',
  imports: [
    MatTooltipModule,
    Notice,
    FieldInfo,
    ReactiveFormsModule,
    MatButtonModule,
    MatButtonToggleModule,
    MatCheckboxModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrls: ['../leases/lease-dialogs.scss', './letter-preview.scss'],
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ t('letters.write.title') }}</h2>
      <mat-dialog-content class="content">
        <div class="language">
          <span class="language-label">{{ t('letters.language.label') }}</span>
          <mat-button-toggle-group
            [value]="language()"
            (change)="switchLanguage($event.value)"
            [attr.aria-label]="t('letters.language.label')"
            data-testid="letter-language"
          >
            <mat-button-toggle value="de" data-testid="letter-language-de">{{
              t('languages.de')
            }}</mat-button-toggle>
            <mat-button-toggle value="en" data-testid="letter-language-en">{{
              t('languages.en')
            }}</mat-button-toggle>
          </mat-button-toggle-group>
        </div>
        @if (recipientLanguage(); as r) {
          <p class="hint" data-testid="letter-recipient-language">
            {{ t('letters.language.recipient', { language: t('languages.' + r) }) }}
            @if (mixed()) {
              <br /><mat-icon inline>info</mat-icon> {{ t('letters.language.mixed') }}
            }
          </p>
        }
        @if (otherLanguageOnly()) {
          <ot-notice tone="warning" data-testid="letter-language-warning"
            >{{ t('letters.language.onlyIn', { language: t('languages.' + otherLanguageOnly()) }) }}
          </ot-notice>
        }
        <mat-form-field>
          <mat-label>{{ t('letters.fields.template') }}</mat-label>
          <mat-select
            [value]="templateId()"
            (valueChange)="choose($event)"
            data-testid="letter-template"
          >
            @for (template of templates(); track template.id) {
              <mat-option
                [value]="template.id"
                [attr.data-testid]="'letter-template-' + template.id"
              >
                {{ template.name }}
                @if (template.language !== language()) {
                  ({{
                    t('letters.language.onlyShort', {
                      language: t('languages.' + template.language),
                    })
                  }})
                }
              </mat-option>
            }
          </mat-select>
        </mat-form-field>
        @if (templateId() !== null) {
          <form [formGroup]="form">
            <mat-form-field>
              <mat-label>{{ t('letters.fields.subject') }}</mat-label>
              <input matInput formControlName="subject" data-testid="letter-subject" />
              @if (message('subject'); as m) {
                <mat-error>{{ t(m.key, m.params) }}</mat-error>
              }
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('letters.fields.body') }}</mat-label>
              <textarea
                matInput
                rows="12"
                formControlName="body"
                data-testid="letter-body"
              ></textarea>
              <mat-hint>{{ t('letters.bodyHint') }}</mat-hint>
              @if (message('body'); as m) {
                <mat-error>{{ t(m.key, m.params) }}</mat-error>
              }
              <ot-field-info
                matSuffix
                [text]="t('letters.bodyInfo')"
                [label]="t('fieldInfo.label', { field: t('letters.fields.body') })"
              />
            </mat-form-field>
            @if (germanLegalText()) {
              <ot-notice tone="warning" icon="gavel" data-testid="letter-jurisdiction-warning"
                >{{ t('jurisdictions.letter') }}
              </ot-notice>
            }
          </form>
          <div class="preview-actions">
            <button
              matButton
              type="button"
              data-testid="letter-preview"
              [disabled]="busy() || form.invalid"
              (click)="preview()"
            >
              <mat-icon>visibility</mat-icon>
              {{ t('letters.preview') }}
            </button>
          </div>
          @if (shown(); as p) {
            <div class="letter-preview" data-testid="letter-preview-content">
              <div class="recipient">
                @for (line of p.recipient; track $index) {
                  <div>{{ line }}</div>
                }
              </div>
              <h3>{{ p.subject }}</h3>
              @for (paragraph of p.paragraphs; track $index) {
                <p>
                  @for (span of paragraph.spans; track $index) {
                    @if (span.bold) {
                      <strong>{{ span.text }}</strong>
                    } @else {
                      <span>{{ span.text }}</span>
                    }
                  }
                </p>
              }
            </div>
            @if (p.missing.length) {
              <ot-notice tone="warning" data-testid="letter-missing"
                >{{ t('letters.missing', { keys: p.missing.join(', ') }) }}
              </ot-notice>
            }
            <p class="hint" data-testid="letter-recipients">
              @if (p.emails.length) {
                {{ t('letters.email.to', { emails: p.emails.join(', ') }) }}
              } @else {
                {{ t('letters.email.none') }}
              }
              @if (p.emails.length && p.withoutEmail.length) {
                <br />{{ t('letters.email.without', { names: p.withoutEmail.join(', ') }) }}
              }
            </p>
          }
          @if (language() === 'en') {
            <mat-checkbox
              [checked]="germanCopy()"
              (change)="germanCopy.set($event.checked)"
              [disabled]="!germanCopyPossible()"
              disabledInteractive
              [matTooltip]="
                !germanCopyPossible() ? t('letters.language.germanCopyNotPossible') : ''
              "
              data-testid="letter-german-copy"
            >
              {{ t('letters.language.germanCopy') }}
            </mat-checkbox>
            <p class="hint">{{ t('letters.language.germanCopyHint') }}</p>
          }
        }
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
        <button
          matButton
          type="button"
          data-testid="letter-email"
          [disabled]="busy() || form.invalid || templateId() === null || !canEmail()"
          (click)="write('EMAIL')"
        >
          <mat-icon>mail</mat-icon>
          {{ t('letters.sendEmail') }}
        </button>
        <button
          matButton="filled"
          type="button"
          data-testid="letter-pdf"
          [disabled]="busy() || form.invalid || templateId() === null"
          (click)="write('POST')"
        >
          <mat-icon>picture_as_pdf</mat-icon>
          {{ t('letters.createPdf') }}
        </button>
      </mat-dialog-actions>
    </ng-container>
  `,
})
export class LetterDialog implements OnInit {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly dialogRef =
    inject<MatDialogRef<LetterDialog, LetterWrittenResponse | undefined>>(MatDialogRef);
  protected readonly data = inject<LetterDialogData>(MAT_DIALOG_DATA);

  private readonly categories = categoriesFor(this.data.target);
  private readonly all = resource({ loader: () => this.api.invoke(listLetterTemplates) });
  /** Active templates whose category fits the recipient, in all languages. */
  private readonly fitting = computed<LetterTemplateResponse[]>(() =>
    this.all.hasValue()
      ? this.all.value().filter((t) => t.active && this.categories.includes(t.category))
      : [],
  );
  /** Letter language (requirement 057): the recipient's at first, switchable. */
  protected readonly language = signal<'de' | 'en'>('de');
  protected readonly recipientLanguage = signal<string | null>(null);
  protected readonly mixed = signal(false);
  protected readonly germanCopy = signal(false);
  /** Templates of the chosen language, and own templates that exist in the other language only. */
  protected readonly templates = computed<LetterTemplateResponse[]>(() =>
    templatesFor(this.fitting(), this.language()),
  );
  protected readonly templateId = signal<number | null>(null);
  protected readonly busy = signal(false);
  protected readonly shown = signal<LetterPreviewResponse | null>(null);
  /** Before a preview: unknown, so email stays possible; the server reports missing addresses. */
  protected readonly canEmail = computed(() => {
    const preview = this.shown();
    return !preview || preview.emails.length > 0;
  });
  protected readonly form = new FormGroup({
    subject: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.maxLength(200)],
    }),
    body: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.maxLength(10000)],
    }),
  });

  /** The jurisdiction of the property of a lease letter (requirement 064, decision 202). */
  private readonly leaseJurisdiction = resource({
    params: () => (this.data.target.leaseId ? { id: this.data.target.leaseId } : undefined),
    loader: async ({ params }) => (await this.api.invoke(getLease, params)).jurisdiction,
  });
  private readonly bodyText = toSignal(this.form.controls.body.valueChanges, { initialValue: '' });
  /** The text refers to German law (§) while the property is not in Germany: warn before sending. */
  protected readonly germanLegalText = computed(() =>
    germanLegalText(
      this.leaseJurisdiction.hasValue() ? this.leaseJurisdiction.value() : null,
      this.bodyText(),
    ),
  );

  /** The chosen template exists in the other language only (own templates). */
  protected readonly otherLanguageOnly = computed(() => {
    const template = this.fitting().find((t) => t.id === this.templateId());
    return template && template.language !== this.language() ? template.language : null;
  });
  /** A German copy needs the German twin of a shipped template. */
  protected readonly germanCopyPossible = computed(() => {
    const template = this.fitting().find((t) => t.id === this.templateId());
    return !!template?.code && !!twinOf(this.fitting(), template, 'de');
  });

  constructor() {
    this.form.valueChanges.subscribe(() => this.shown.set(null));
    // The preselected (or only) template once the templates are loaded; then the recipient's language.
    effect(() => {
      const templates = this.templates();
      untracked(() => {
        if (this.templateId() !== null) {
          return;
        }
        const wanted = templates.find((t) => t.code === this.data.templateCode);
        const first = wanted ?? (templates.length === 1 ? templates[0] : undefined);
        if (first) {
          this.choose(first.id);
        }
      });
    });
  }

  ngOnInit(): void {
    void this.detectLanguage();
  }

  protected choose(id: number): void {
    const template = this.fitting().find((t) => t.id === id);
    if (!template) {
      return;
    }
    this.templateId.set(id);
    this.form.setValue({ subject: template.subject, body: template.body });
  }

  /** Switches the letter language; a shipped template is replaced by its twin in that language. */
  protected switchLanguage(language: 'de' | 'en'): void {
    if (language === this.language()) {
      return;
    }
    this.language.set(language);
    this.germanCopy.set(false);
    const template = this.fitting().find((t) => t.id === this.templateId());
    const twin = template ? twinOf(this.fitting(), template, language) : undefined;
    if (twin) {
      this.choose(twin.id);
    }
    this.shown.set(null);
  }

  /** Asks the server for the recipient's correspondence language (a preview of a placeholder text). */
  private async detectLanguage(): Promise<void> {
    try {
      const preview = await this.api.invoke(previewLetter, {
        body: { subject: '-', body: '-', category: this.categories[0], ...this.data.target },
      });
      this.recipientLanguage.set(preview.recipientLanguage);
      this.mixed.set(preview.mixedLanguages);
      const language = preview.recipientLanguage === 'en' ? 'en' : 'de';
      this.switchLanguage(language);
    } catch {
      // Without a language the dialog stays German; the preview reports problems.
    }
  }

  protected message(field: 'subject' | 'body') {
    return validationMessage(this.form.controls[field].errors);
  }

  protected async preview(): Promise<void> {
    this.busy.set(true);
    try {
      const preview = await this.api.invoke(previewLetter, { body: this.draft() });
      this.recipientLanguage.set(preview.recipientLanguage);
      this.mixed.set(preview.mixedLanguages);
      this.shown.set(preview);
    } catch (error) {
      this.feedback.failed(error, this.form, () => this.all.reload());
    } finally {
      this.busy.set(false);
    }
  }

  protected async write(channel: 'POST' | 'EMAIL'): Promise<void> {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    this.busy.set(true);
    try {
      const written = await this.api.invoke(writeLetter, {
        body: {
          draft: this.draft(),
          channel,
          ...(this.language() === 'en' && this.germanCopy() ? { attachGermanCopy: true } : {}),
        },
      });
      this.dialogRef.close(written);
    } catch (error) {
      this.feedback.failed(error, this.form, () => this.all.reload());
    } finally {
      this.busy.set(false);
    }
  }

  private draft(): LetterDraftRequest {
    const v = this.form.getRawValue();
    return {
      templateId: this.templateId()!,
      subject: v.subject,
      body: v.body,
      language: this.language(),
      ...this.data.target,
    };
  }
}

/** The templates offered for a language: those of the language, and own templates of the other one only. */
export function templatesFor(
  templates: readonly LetterTemplateResponse[],
  language: string,
): LetterTemplateResponse[] {
  return templates.filter(
    (t) => t.language === language || (!t.code && !twinOf(templates, t, language)),
  );
}

/** The shipped template with the same code in the language (requirement 057). */
export function twinOf(
  templates: readonly LetterTemplateResponse[],
  template: LetterTemplateResponse,
  language: string,
): LetterTemplateResponse | undefined {
  if (template.language === language) {
    return template;
  }
  return template.code
    ? templates.find((t) => t.code === template.code && t.language === language)
    : undefined;
}
