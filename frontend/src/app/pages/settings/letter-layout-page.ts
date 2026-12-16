import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  inject,
  resource,
  signal,
  untracked,
  viewChild,
} from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatRadioModule } from '@angular/material/radio';
import { MatSelectModule } from '@angular/material/select';
import { MatTabsModule } from '@angular/material/tabs';

import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { debounceTime, filter, from, map, of, switchMap } from 'rxjs';

import {
  Api,
  LayoutFindingsResponse,
  LayoutSampleResponse,
  LetterLayoutRequest,
  LetterLayoutResponse,
  TemplateFinding,
  checkLetterLayout,
  getLetterLayout,
  getShippedLetterLayout,
  listLetterLayoutSampleRecords,
  listLetterLayoutVariables,
  listTemplateImages,
  previewLetterLayout,
  resetLetterLayout,
  saveLetterLayout,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { confirm } from '../../core/dialog/confirm-dialog';
import { problemOf } from '../../core/forms/problem';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { TemplateEditor } from '../../core/template-editor/template-editor';
import { findingMessage } from '../../core/template-editor/template-findings';
import { EditorFinding, editorVariables } from '../../core/template-editor/template-model';
import { HelpLink } from '../../help/help-link';
import { TemplateImageLibrary } from './template-image-library';
import { FieldInfo } from '../../core/forms/field-info';
import { PageHeader } from '../../core/layout/page-header';
import { Notice } from '../../core/layout/notice';

/** The parts of the layout that can be own HTML or CSS (advanced view). */
export const LAYOUT_PARTS = ['letterhead', 'followHeader', 'footer', 'css'] as const;
export type LayoutPart = (typeof LAYOUT_PARTS)[number];

const PART_FIELDS: Record<
  LayoutPart,
  'letterheadHtml' | 'followHeaderHtml' | 'footerHtml' | 'css'
> = {
  letterhead: 'letterheadHtml',
  followHeader: 'followHeaderHtml',
  footer: 'footerHtml',
  css: 'css',
};

const COLOR = /^#[0-9a-f]{6}$/;

/** The footer columns as text areas (one line per row) and back; empty columns are left out. */
export function columnsToText(columns: readonly (readonly string[])[]): string[] {
  return [0, 1, 2, 3].map((i) => (columns[i] ?? []).join('\n'));
}

export function textToColumns(texts: readonly string[]): string[][] {
  return texts
    .map((text) =>
      text
        .split('\n')
        .map((line) => line.trim())
        .filter((line) => line.length > 0)
        .slice(0, 6),
    )
    .filter((lines) => lines.length > 0);
}

/** What the layout preview can show (requirement 217, L54). */
type PreviewSample = 'LETTER' | 'DUNNING_LETTER' | 'UTILITY_STATEMENT';
const PREVIEW_SAMPLES: readonly PreviewSample[] = ['LETTER', 'DUNNING_LETTER', 'UTILITY_STATEMENT'];

/**
 * The letter layout of the organization (requirement 055, decision 154): logo, sender line, footer, accent colour,
 * fold marks and page numbers as a form; letterhead, header of following pages, footer and CSS as own HTML in the
 * template editor (advanced); the image library; a preview of a sample letter. Administrators change it, everybody
 * sees it.
 */
@Component({
  selector: 'ot-letter-layout-page',
  imports: [
    PageHeader,
    Notice,
    FieldInfo,
    HelpLink,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatProgressBarModule,
    MatRadioModule,
    MatSelectModule,
    MatTabsModule,
    ReactiveFormsModule,
    TemplateEditor,
    TemplateImageLibrary,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: './letter-layout-page.scss',
  templateUrl: './letter-layout-page.html',
})
export class LetterLayoutPage {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly feedback = inject(SaveFeedback);
  private readonly transloco = inject(TranslocoService);
  protected readonly currentUser = inject(CurrentUserService);

  protected readonly parts = LAYOUT_PARTS;
  protected readonly canEdit = this.currentUser.canDesignTemplates;
  protected readonly saving = signal(false);
  protected readonly previewing = signal(false);
  protected readonly pages = signal<readonly string[]>([]);
  /** Why the preview failed, other than findings (e.g. its time limit, requirement 217). */
  protected readonly previewError = signal<string | null>(null);
  /** What the preview shows: the sample letter or a real dunning letter or statement (requirement 217, L54). */
  protected readonly previewSamples = PREVIEW_SAMPLES;
  protected readonly previewSample = signal<PreviewSample>('LETTER');
  /** The newest records of the chosen kind; null while loading. */
  protected readonly sampleRecords = signal<readonly LayoutSampleResponse[] | null>(null);
  protected readonly recordId = signal<number | null>(null);
  protected readonly tab = signal(0);
  protected readonly serverFindings = signal<Partial<Record<LayoutPart, TemplateFinding[]>>>({});
  private readonly version = signal<number | null>(null);
  private readonly library = viewChild(TemplateImageLibrary);

  protected readonly form = new FormGroup({
    logoImageId: new FormControl<number | null>(null),
    logoPosition: new FormControl<'LEFT' | 'RIGHT'>('RIGHT', { nonNullable: true }),
    senderLine: new FormControl('', { nonNullable: true, validators: Validators.maxLength(200) }),
    footer0: new FormControl('', { nonNullable: true }),
    footer1: new FormControl('', { nonNullable: true }),
    footer2: new FormControl('', { nonNullable: true }),
    footer3: new FormControl('', { nonNullable: true }),
    accentColor: new FormControl('#000000', {
      nonNullable: true,
      validators: [Validators.required, Validators.pattern(COLOR)],
    }),
    foldMarks: new FormControl(false, { nonNullable: true }),
    pageNumbers: new FormControl(true, { nonNullable: true }),
    letterheadHtml: new FormControl('', { nonNullable: true }),
    followHeaderHtml: new FormControl('', { nonNullable: true }),
    footerHtml: new FormControl('', { nonNullable: true }),
    css: new FormControl('', { nonNullable: true }),
  });
  protected readonly footerControls = [
    this.form.controls.footer0,
    this.form.controls.footer1,
    this.form.controls.footer2,
    this.form.controls.footer3,
  ];

  protected readonly layout = resource({
    loader: async () => {
      const layout = await this.api.invoke(getLetterLayout);
      this.apply(layout);
      return layout;
    },
  });
  private readonly shipped = resource({ loader: () => this.api.invoke(getShippedLetterLayout) });
  protected readonly images = resource({
    loader: async () => {
      const images = await this.api.invoke(listTemplateImages);
      void this.library()?.load(images);
      return images;
    },
  });
  private readonly declared = resource({
    loader: () => this.api.invoke(listLetterLayoutVariables),
  });
  private readonly language = toSignal(this.transloco.langChanges$, {
    initialValue: this.transloco.getActiveLang(),
  });
  protected readonly variables = computed(() =>
    this.declared.hasValue() ? editorVariables(this.declared.value(), this.language()) : [],
  );
  private readonly value = toSignal(this.form.valueChanges, { initialValue: null });
  /** Parts with own HTML or CSS. */
  protected readonly own = computed(() => {
    this.value();
    const v = this.form.getRawValue();
    return {
      letterhead: v.letterheadHtml.trim().length > 0,
      followHeader: v.followHeaderHtml.trim().length > 0,
      footer: v.footerHtml.trim().length > 0,
      css: v.css.trim().length > 0,
    } satisfies Record<LayoutPart, boolean>;
  });

  /** The check while typing in the advanced view (administrators only). */
  private readonly checked = toSignal(
    this.form.valueChanges.pipe(
      filter(() => this.canEdit() && this.form.controls.accentColor.valid),
      debounceTime(600),
      switchMap(() =>
        Object.values(this.own()).some(Boolean)
          ? from(
              this.api
                .invoke(checkLetterLayout, { body: this.request() })
                .catch(() => null as LayoutFindingsResponse | null),
            )
          : of(null),
      ),
      map((r) => r ?? undefined),
    ),
  );

  protected readonly findings = computed<Record<LayoutPart, readonly EditorFinding[]>>(() => {
    const server = this.serverFindings();
    const live = this.checked();
    const result = {} as Record<LayoutPart, readonly EditorFinding[]>;
    for (const part of LAYOUT_PARTS) {
      const list = (live?.[part] ?? server[part] ?? []).filter(() => this.own()[part]);
      result[part] = list.map((f) => ({
        line: f.line,
        column: f.column,
        severity: f.severity,
        message: findingMessage(this.transloco, f),
        length: f.params['name']?.length ?? 1,
      }));
    }
    return result;
  });

  protected readonly errorCount = computed(() =>
    LAYOUT_PARTS.reduce(
      (sum, part) => sum + this.findings()[part].filter((f) => f.severity === 'ERROR').length,
      0,
    ),
  );

  constructor() {
    this.form.disable({ emitEvent: false });
    // Administrators edit and see the preview once both the layout and their permissions are known.
    effect(() => {
      if (this.canEdit() && this.layout.hasValue()) {
        untracked(() => {
          this.form.enable({ emitEvent: false });
          void this.preview();
        });
      }
    });
  }

  protected selectTab(index: number): void {
    this.tab.set(index);
    if (index === 2) {
      void this.library()?.load(this.images.hasValue() ? this.images.value() : []);
    }
  }

  /** Starts own HTML of a part from the shipped one. */
  protected customize(part: Exclude<LayoutPart, 'css'>): void {
    if (!this.shipped.hasValue()) {
      return;
    }
    const shipped = this.shipped.value();
    const source = {
      letterhead: shipped.letterheadHtml,
      followHeader: shipped.followHeaderHtml,
      footer: shipped.footerHtml,
    }[part];
    this.form.controls[PART_FIELDS[part]].setValue(source);
    this.form.markAsDirty();
  }

  /** Back to the generated HTML of a part (the form fields apply again). */
  protected useForm(part: LayoutPart): void {
    this.form.controls[PART_FIELDS[part]].setValue('');
    this.form.markAsDirty();
  }

  /** Chooses what the preview shows; for records, the newest is preselected. */
  protected async choosePreviewSample(sample: PreviewSample): Promise<void> {
    this.previewSample.set(sample);
    this.sampleRecords.set(null);
    this.recordId.set(null);
    if (sample !== 'LETTER') {
      try {
        const records = await this.api.invoke(listLetterLayoutSampleRecords, { kind: sample });
        this.sampleRecords.set(records);
        this.recordId.set(records[0]?.id ?? null);
      } catch (error) {
        this.sampleRecords.set([]);
        this.feedback.failed(error, undefined, () => undefined);
      }
    }
    await this.preview();
  }

  protected chooseRecord(id: number): void {
    this.recordId.set(id);
    void this.preview();
  }

  protected async preview(): Promise<void> {
    if (!this.canEdit() || this.form.controls.accentColor.invalid) {
      return;
    }
    this.previewing.set(true);
    this.previewError.set(null);
    const sample = this.previewSample();
    const recordId = this.recordId();
    try {
      const response = await this.api.invoke(previewLetterLayout, {
        language: this.language() === 'de' ? 'de' : 'en',
        // Without a record of the kind, the preview stays on the sample letter.
        ...(sample !== 'LETTER' && recordId !== null ? { sample, recordId } : {}),
        body: this.request(),
      });
      this.pages.set(response.pages);
    } catch (error) {
      if (!this.showFindings(error)) {
        this.pages.set([]);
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
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    this.saving.set(true);
    try {
      const saved = await this.api.invoke(saveLetterLayout, { body: this.request() });
      this.apply(saved);
      this.serverFindings.set({});
      this.feedback.saved();
      void this.preview();
    } catch (error) {
      if (!this.showFindings(error)) {
        this.feedback.failed(error, this.form, () => this.layout.reload());
      }
    } finally {
      this.saving.set(false);
    }
  }

  protected async reset(): Promise<void> {
    const version = this.version();
    if (version === null) {
      return;
    }
    const ok = await confirm(this.dialog, {
      titleKey: 'templates.layout.resetTitle',
      messageKey: 'templates.layout.resetMessage',
      confirmKey: 'templates.layout.reset',
    });
    if (!ok) {
      return;
    }
    try {
      await this.api.invoke(resetLetterLayout, { version });
      // The shipped layout is in use now; the reload fills in its fields.
      this.version.set(null);
      this.layout.reload();
      this.feedback.saved();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.layout.reload());
    }
  }

  protected imagesChanged(): void {
    this.images.reload();
    this.declared.reload();
  }

  /** Errors of own HTML or CSS from the server: shown at the editors of the advanced view. */
  private showFindings(error: unknown): boolean {
    const problem = problemOf(error) as
      (ReturnType<typeof problemOf> & { findings?: Record<LayoutPart, TemplateFinding[]> }) | null;
    if (problem?.code !== 'TEMPLATE_INVALID' || !problem.findings) {
      return false;
    }
    this.serverFindings.set(problem.findings);
    this.tab.set(1);
    return true;
  }

  private apply(layout: LetterLayoutResponse): void {
    const columns = columnsToText(layout.footerColumns);
    this.form.reset({
      logoImageId: layout.logoImageId ?? null,
      logoPosition: layout.logoPosition,
      senderLine: layout.senderLine ?? '',
      footer0: columns[0],
      footer1: columns[1],
      footer2: columns[2],
      footer3: columns[3],
      accentColor: layout.accentColor,
      foldMarks: layout.foldMarks,
      pageNumbers: layout.pageNumbers,
      letterheadHtml: layout.letterheadHtml ?? '',
      followHeaderHtml: layout.followHeaderHtml ?? '',
      footerHtml: layout.footerHtml ?? '',
      css: layout.css ?? '',
    });
    this.version.set(layout.version ?? null);
  }

  protected hasVersion(): boolean {
    return this.version() !== null;
  }

  private request(): LetterLayoutRequest {
    const v = this.form.getRawValue();
    const text = (value: string) => (value.trim() ? value : undefined);
    return {
      logoImageId: v.logoImageId ?? undefined,
      logoPosition: v.logoPosition,
      senderLine: text(v.senderLine),
      footerColumns: textToColumns([v.footer0, v.footer1, v.footer2, v.footer3]),
      accentColor: v.accentColor,
      foldMarks: v.foldMarks,
      pageNumbers: v.pageNumbers,
      letterheadHtml: text(v.letterheadHtml),
      followHeaderHtml: text(v.followHeaderHtml),
      footerHtml: text(v.footerHtml),
      css: text(v.css),
      version: this.version() ?? undefined,
    };
  }
}
