import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  inject,
  input,
  resource,
  signal,
  untracked,
} from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormControl, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatTabsModule } from '@angular/material/tabs';

import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { debounceTime, filter, from, switchMap } from 'rxjs';

import {
  Api,
  DocumentTemplateResponse,
  TemplateFinding,
  TemplateVariable,
  checkDocumentTemplate,
  getDocumentTemplate,
  getShippedDocumentTemplate,
  listDocumentTemplateVariables,
  previewDocumentTemplate,
  resetDocumentTemplate,
  saveDocumentTemplate,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { confirm } from '../../core/dialog/confirm-dialog';
import { problemOf } from '../../core/forms/problem';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { TemplateCompare } from '../../core/template-editor/template-compare';
import { TemplateEditor } from '../../core/template-editor/template-editor';
import { findingMessage } from '../../core/template-editor/template-findings';
import { EditorFinding, editorVariables } from '../../core/template-editor/template-model';
import { HelpLink } from '../../help/help-link';
import { Status } from '../../core/status/status';
import { PageHeader } from '../../core/layout/page-header';
import { Notice } from '../../core/layout/notice';

/** A variable of the reference, flattened with its path and depth. */
export interface ReferenceRow {
  readonly path: string;
  readonly depth: number;
  readonly kind: TemplateVariable['kind'];
  readonly description: string;
  readonly example?: string;
}

/** The variable tree as rows for the reference beside the editor; texts of the language file are left out. */
export function referenceRows(
  variables: readonly TemplateVariable[],
  language: string,
  prefix = '',
  depth = 0,
): ReferenceRow[] {
  const rows: ReferenceRow[] = [];
  for (const v of variables) {
    if (depth === 0 && v.name === 'text') {
      continue;
    }
    const path = prefix + v.name;
    rows.push(
      {
        path,
        depth,
        kind: v.kind,
        description: language === 'de' ? v.descriptionDe : v.descriptionEn,
        example: v.example ?? undefined,
      },
      ...referenceRows(v.fields, language, path + '.', depth + 1),
    );
  }
  return rows;
}

/**
 * One document template (requirement 056): the template in the editor with completion and the check while typing,
 * the variable reference, a preview with example data in the letter layout, the comparison with the shipped template,
 * save and reset. Administrators edit; everybody else reads.
 */
@Component({
  selector: 'ot-document-template-page',
  imports: [
    PageHeader,
    Notice,
    Status,
    HelpLink,
    MatButtonModule,
    MatIconModule,
    MatProgressBarModule,
    MatTabsModule,
    ReactiveFormsModule,
    TemplateCompare,
    TemplateEditor,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styles: `
    @use 'breakpoints' as bp;
    .hint {
      color: var(--mat-sys-on-surface-variant);
    }
    .layout {
      display: grid;
      grid-template-columns: minmax(0, 1fr) minmax(16rem, 24rem);
      gap: var(--ot-space-5);
      align-items: start;
    }
    @include bp.content-below(50rem) {
      .layout {
        grid-template-columns: minmax(0, 1fr);
      }
    }
    .editor {
      --ot-editor-min-height: 24rem;
      --ot-editor-max-height: 40rem;
    }
    .findings {
      padding-left: 1.25rem;
      font: var(--mat-sys-body-small);
    }
    .findings .ERROR {
      color: var(--mat-sys-error);
    }
    .actions {
      display: flex;
      flex-wrap: wrap;
      justify-content: flex-end;
      gap: var(--ot-space-2);
      margin: var(--ot-space-4) 0;
    }
    .side {
      position: sticky;
      top: 1rem;
    }
    .preview img {
      width: 100%;
      border: 1px solid var(--mat-sys-outline-variant);
      box-shadow: var(--mat-sys-level1);
      background: #fff;
      margin-bottom: var(--ot-space-3);
    }
    .email {
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: var(--mat-sys-corner-small);
      padding: var(--ot-space-3);
      background: var(--mat-sys-surface-container-lowest);
    }
    .email .subject {
      padding-bottom: var(--ot-space-2);
      margin-bottom: var(--ot-space-2);
      border-bottom: 1px solid var(--mat-sys-outline-variant);
    }
    .email pre {
      white-space: pre-wrap;
      font: var(--mat-sys-body-medium);
      margin: 0;
    }
    .reference {
      max-height: 40rem;
      overflow: auto;
      font: var(--mat-sys-body-small);
    }
    .reference .row {
      padding: var(--ot-space-1) 0;
      border-bottom: 1px solid var(--mat-sys-outline-variant);
    }
    .reference code {
      font-family: ui-monospace, Menlo, Consolas, monospace;
      color: var(--mat-sys-error);
    }
    .reference .example {
      color: var(--mat-sys-on-surface-variant);
    }
  `,
  template: `
    <ng-container *transloco="let t">
      <ot-page-header
        [crumbs]="[{ label: t('templates.documents.title'), link: '/settings/templates' }]"
      >
        <div class="ot-title">
          <h1>{{ t('templates.types.' + type() + '.name') }}</h1>
          <ot-help-link chapter="templates" anchor="documents" />
        </div>
      </ot-page-header>
      <p class="hint">{{ t('templates.types.' + type() + '.purpose') }}</p>
      @if (template.hasValue()) {
        <p>
          <ot-status
            [value]="template.value().status"
            [hint]="t('templates.statusHints.' + template.value().status)"
            data-testid="document-template-status"
          >
            {{ t('templates.statusText.' + template.value().status) }}
          </ot-status>
        </p>
      }
      @if (template.isLoading() || saving()) {
        <mat-progress-bar mode="indeterminate" />
      }

      <div class="layout">
        <div>
          @if (comparing() && shipped.hasValue()) {
            <ot-template-compare
              [own]="body.value"
              [shipped]="shipped.value().body"
              [ownLabel]="t('templates.documents.ownCopy')"
              [shippedLabel]="t('templates.documents.shippedVersion')"
            />
          } @else {
            <ot-template-editor
              class="editor"
              [formControl]="body"
              mode="html"
              testId="document-template-body"
              [label]="t('templates.types.' + type() + '.name')"
              [variables]="variables()"
              [findings]="editorFindings()"
              [readonly]="!canEdit()"
            />
          }
          @if (findingList().length > 0) {
            <ul class="findings" data-testid="document-template-findings">
              @for (f of findingList(); track $index) {
                <li [class]="f.severity">{{ f.text }}</li>
              }
            </ul>
          }
          @if (canEdit()) {
            <div class="actions">
              @if (template.hasValue() && template.value().own) {
                <button
                  matButton
                  type="button"
                  (click)="comparing.set(!comparing())"
                  data-testid="template-compare-toggle"
                >
                  <mat-icon>difference</mat-icon>
                  {{
                    comparing() ? t('templates.documents.edit') : t('templates.documents.compare')
                  }}
                </button>
                <button
                  matButton
                  type="button"
                  (click)="reset()"
                  data-testid="document-template-reset"
                >
                  {{ t('templates.documents.reset') }}
                </button>
              }
              <button
                matButton="tonal"
                type="button"
                (click)="preview()"
                [disabled]="previewing()"
                data-testid="document-template-preview"
              >
                <mat-icon>visibility</mat-icon>
                {{ t('templates.layout.preview') }}
              </button>
              <button
                matButton="filled"
                type="button"
                (click)="save()"
                [disabled]="saving() || body.pristine || errors() > 0"
                data-testid="document-template-save"
              >
                {{ t('common.save') }}
              </button>
            </div>
          }
        </div>
        <aside class="side">
          <mat-tab-group mat-stretch-tabs="false" class="ot-segment-tabs">
            <mat-tab>
              <ng-template mat-tab-label
                ><mat-icon class="ot-tab-icon">visibility</mat-icon
                >{{ t('templates.layout.preview') }}</ng-template
              >
              <div class="preview">
                @if (previewing()) {
                  <mat-progress-bar mode="indeterminate" />
                }
                @if (previewError(); as message) {
                  <ot-notice
                    tone="error"
                    role="alert"
                    data-testid="document-template-preview-error"
                    >{{ message }}</ot-notice
                  >
                }
                @if (email(); as mail) {
                  <div class="email" data-testid="document-template-email">
                    <div class="subject">
                      <strong>{{ t('templates.documents.subject') }}:</strong> {{ mail.subject }}
                    </div>
                    <pre>{{ mail.text }}</pre>
                  </div>
                }
                @for (page of pages(); track $index) {
                  <img
                    [src]="page"
                    [alt]="t('templates.layout.page', { number: $index + 1 })"
                    [attr.data-testid]="'document-template-page-' + $index"
                  />
                } @empty {
                  @if (!email() && !previewError()) {
                    <p class="hint">{{ t('templates.documents.previewHint') }}</p>
                  }
                }
              </div>
            </mat-tab>
            <mat-tab>
              <ng-template mat-tab-label
                ><mat-icon class="ot-tab-icon">data_object</mat-icon
                >{{ t('templates.documents.variables') }}</ng-template
              >
              <div class="reference" data-testid="document-template-variables">
                <p class="hint">{{ t('templates.documents.variablesHint') }}</p>
                @for (row of reference(); track row.path) {
                  <div class="row" [style.padding-left.rem]="row.depth">
                    <code>{{ row.path }}</code> – {{ row.description }}
                    @if (row.example) {
                      <span class="example">({{ row.example }})</span>
                    }
                  </div>
                }
              </div>
            </mat-tab>
          </mat-tab-group>
        </aside>
      </div>
    </ng-container>
  `,
})
export class DocumentTemplatePage {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly feedback = inject(SaveFeedback);
  private readonly transloco = inject(TranslocoService);
  private readonly currentUser = inject(CurrentUserService);

  /** Route parameters. */
  readonly type = input.required<DocumentTemplateResponse['type']>();
  readonly language = input.required<string>();

  protected readonly canEdit = this.currentUser.canDesignTemplates;
  protected readonly body = new FormControl('', {
    nonNullable: true,
    validators: [Validators.required, Validators.maxLength(200_000)],
  });
  protected readonly saving = signal(false);
  protected readonly previewing = signal(false);
  protected readonly comparing = signal(false);
  protected readonly pages = signal<readonly string[]>([]);
  /** The preview of an email template: subject and plain text. */
  protected readonly email = signal<{ subject: string; text: string } | null>(null);
  /** Why the preview failed, other than findings (e.g. its time limit, requirement 217). */
  protected readonly previewError = signal<string | null>(null);
  private readonly serverFindings = signal<readonly TemplateFinding[] | null>(null);

  protected readonly template = resource({
    params: () => ({ type: this.type(), language: this.language() }),
    loader: async ({ params }) => {
      const template = await this.api.invoke(getDocumentTemplate, params);
      this.body.reset(template.body);
      this.serverFindings.set(null);
      return template;
    },
  });
  protected readonly shipped = resource({
    params: () => ({ type: this.type() }),
    loader: ({ params }) => this.api.invoke(getShippedDocumentTemplate, params),
  });
  private readonly declared = resource({
    params: () => ({ type: this.type() }),
    loader: ({ params }) => this.api.invoke(listDocumentTemplateVariables, params),
  });
  private readonly uiLanguage = toSignal(this.transloco.langChanges$, {
    initialValue: this.transloco.getActiveLang(),
  });
  protected readonly variables = computed(() =>
    this.declared.hasValue() ? editorVariables(this.declared.value(), this.uiLanguage()) : [],
  );
  protected readonly reference = computed(() =>
    this.declared.hasValue() ? referenceRows(this.declared.value(), this.uiLanguage()) : [],
  );

  /** The check while typing (administrators). */
  private readonly checked = toSignal(
    this.body.valueChanges.pipe(
      filter(() => this.canEdit() && this.body.dirty),
      debounceTime(600),
      switchMap((source) =>
        from(
          this.api
            .invoke(checkDocumentTemplate, { type: this.type(), body: { body: source } })
            .catch(() => null),
        ),
      ),
    ),
  );

  private readonly findings = computed<readonly TemplateFinding[]>(
    () => this.serverFindings() ?? this.checked() ?? [],
  );
  protected readonly editorFindings = computed<readonly EditorFinding[]>(() =>
    this.findings().map((f) => ({
      line: f.line,
      column: f.column,
      severity: f.severity,
      message: findingMessage(this.transloco, f),
      length: f.params['name']?.length ?? 1,
    })),
  );
  protected readonly findingList = computed(() =>
    this.findings().map((f) => ({
      severity: f.severity,
      text: `${this.transloco.translate('templates.findings.at', { line: f.line })}: ${findingMessage(this.transloco, f)}`,
    })),
  );
  protected readonly errors = computed(
    () => this.findings().filter((f) => f.severity === 'ERROR').length,
  );

  constructor() {
    // The preview of the template in use, once it and the permissions are known.
    effect(() => {
      if (this.canEdit() && this.template.hasValue()) {
        untracked(() => void this.preview());
      }
    });
  }

  protected async preview(): Promise<void> {
    this.previewing.set(true);
    this.previewError.set(null);
    try {
      const response = await this.api.invoke(previewDocumentTemplate, {
        type: this.type(),
        language: this.language(),
        body: { body: this.body.value },
      });
      this.pages.set(response.pages);
      this.email.set(
        response.subject != null ? { subject: response.subject, text: response.text ?? '' } : null,
      );
    } catch (error) {
      if (!this.showFindings(error)) {
        this.pages.set([]);
        this.email.set(null);
        this.previewError.set(
          this.feedback.conflictMessage(error) ??
            this.transloco.translate('templates.previewFailed'),
        );
      }
    } finally {
      this.previewing.set(false);
    }
  }

  protected async save(): Promise<void> {
    const current = this.template.hasValue() ? this.template.value() : null;
    this.saving.set(true);
    try {
      const saved = await this.api.invoke(saveDocumentTemplate, {
        type: this.type(),
        language: this.language(),
        body: { body: this.body.value, version: current?.own ? current.version : undefined },
      });
      this.template.set(saved);
      this.body.reset(saved.body);
      this.serverFindings.set(null);
      this.feedback.saved();
      void this.preview();
    } catch (error) {
      if (!this.showFindings(error)) {
        this.feedback.failed(error, undefined, () => this.template.reload());
      }
    } finally {
      this.saving.set(false);
    }
  }

  protected async reset(): Promise<void> {
    const current = this.template.hasValue() ? this.template.value() : null;
    if (!current?.own || current.version == null) {
      return;
    }
    const ok = await confirm(this.dialog, {
      titleKey: 'templates.documents.resetTitle',
      messageKey: 'templates.documents.resetMessage',
      confirmKey: 'templates.documents.reset',
    });
    if (!ok) {
      return;
    }
    try {
      await this.api.invoke(resetDocumentTemplate, {
        type: this.type(),
        language: this.language(),
        version: current.version,
      });
      this.comparing.set(false);
      this.template.reload();
      this.feedback.saved();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.template.reload());
    }
  }

  private showFindings(error: unknown): boolean {
    const problem = problemOf(error) as
      (ReturnType<typeof problemOf> & { findings?: { body?: TemplateFinding[] } }) | null;
    if (problem?.code !== 'TEMPLATE_INVALID' || !problem.findings?.body) {
      return false;
    }
    this.serverFindings.set(problem.findings.body);
    return true;
  }
}
