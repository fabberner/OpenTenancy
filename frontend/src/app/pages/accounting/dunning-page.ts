import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  inject,
  resource,
  signal,
} from '@angular/core';
import { MatMenuModule } from '@angular/material/menu';
import { FormArray, FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatChipsModule } from '@angular/material/chips';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatPaginatorModule } from '@angular/material/paginator';
import { MatSortModule } from '@angular/material/sort';
import { MatTableModule } from '@angular/material/table';
import { MatTabsModule } from '@angular/material/tabs';
import { MatTooltipModule } from '@angular/material/tooltip';
import { RouterLink } from '@angular/router';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { AccountingTabs } from './accounting-tabs';
import { RowLink } from '../../core/list/row-link.directive';

import {
  Api,
  emailDunningNotice,
  DunningNoticeResponse,
  exportOpenItems,
  OpenItemResponse,
  approveDunningNotice,
  cancelDunningNotice,
  discardDunningNotice,
  downloadDocument,
  downloadDunningLetters,
  getDunningSettings,
  listDunningNotices,
  listOpenItemTotals,
  listOpenItems,
  proposeDunningNotices,
  updateDunningSettings,
} from '../../api';
import { ExportButton, Exporter } from '../../core/export/export-button';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { confirm } from '../../core/dialog/confirm-dialog';
import { formatDate, formatMoney } from '../../core/format';
import { saveFile } from '../../core/files/save-file';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { maxDecimals, validationMessage, wholeNumber } from '../../core/forms/validation-messages';
import { optionalId, translatedOptions } from '../../core/list/filter-options';
import { FilterChip, FilterOption, LIST_TOOLBAR } from '../../core/list/list-toolbar';
import { PAGE_SIZE_OPTIONS, PagedList, single } from '../../core/list/paged-list';
import { PropertyOptions } from '../../core/list/property-options';
import { EmailFeedback } from '../letters/letters';
import { HelpLink } from '../../help/help-link';
import { PaginatorVisibility } from '../../core/list/paginator-visibility';
import { Notify } from '../../core/notify';
import { PageHeader } from '../../core/layout/page-header';
import { PhoneCards } from '../../core/layout/phone-cards';
import { InfoCard } from '../../core/layout/info-card';

type AgeBand = OpenItemResponse['ageBand'];

type LevelForm = FormGroup<{
  level: FormControl<number>;
  name: FormControl<string>;
  fee: FormControl<number | null>;
  deadlineDays: FormControl<number | null>;
}>;

/** Open items, dunning drafts, approved notices and dunning settings (requirement 009). */
const APPROVED_SORT = 'noticeDate,desc';
const LEVELS = ['1', '2', '3'];
/** Requirement 214 (L8): the open items without sort show the highest amount first. */
const OPEN_SORT = 'totalOverdue,desc';
/** Arrears by age (requirement 066, decision 231). */
const AGE_BANDS: readonly AgeBand[] = ['UP_TO_30', 'DAYS_31_TO_60', 'DAYS_61_TO_90', 'OVER_90'];

/** The filters of the open items as parameters of the list, totals and export endpoints. */
function openItemFilters(filters: Readonly<Record<string, readonly string[]>> | undefined) {
  const level = single(filters?.['level']);
  return {
    propertyId: optionalId(single(filters?.['propertyId'])),
    level: level === undefined ? undefined : Number(level),
    ageBand: single(filters?.['ageBand']) as AgeBand | undefined,
  };
}

@Component({
  selector: 'ot-dunning-page',
  imports: [
    PhoneCards,
    InfoCard,
    MatMenuModule,
    FilterChip,
    PageHeader,
    PaginatorVisibility,
    AccountingTabs,
    RowLink,
    ExportButton,
    LIST_TOOLBAR,
    MatSortModule,
    HelpLink,
    ReactiveFormsModule,
    RouterLink,
    MatButtonModule,
    MatCheckboxModule,
    MatChipsModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatPaginatorModule,
    MatTableModule,
    MatTabsModule,
    MatTooltipModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './dunning-page.html',
  styleUrls: [
    '../properties/property-list-page.scss',
    './payments-page.scss',
    './dunning-page.scss',
  ],
})
export class DunningPage {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly feedback = inject(SaveFeedback);
  private readonly notify = inject(Notify);
  private readonly transloco = inject(TranslocoService);
  private readonly emails = inject(EmailFeedback);
  protected readonly currentUser = inject(CurrentUserService);

  protected readonly busy = signal(false);
  protected readonly selected = signal<ReadonlySet<number>>(new Set());
  /** Requirement 214 (L8): filtered, sorted and paged on the server; the state is kept in the URL (`open…`). */
  protected readonly openItems = new PagedList<OpenItemResponse>(
    ({ filters, ...query }) =>
      this.api.invoke(listOpenItems, { ...query, ...openItemFilters(filters) }),
    undefined,
    {
      filters: ['propertyId', 'level', 'ageBand'],
      url: true,
      prefix: 'open',
      allowed: { level: ['0', ...LEVELS], ageBand: AGE_BANDS },
      sortable: ['totalOverdue', 'daysOverdue'],
      defaultSort: OPEN_SORT,
    },
  );
  /** The missing amount per property with the same filters, independent of the page. */
  protected readonly openTotals = resource({
    params: () => openItemFilters(this.openItems.filters()),
    loader: ({ params }) => this.api.invoke(listOpenItemTotals, params),
  });
  protected readonly drafts = new PagedList<DunningNoticeResponse>((query) =>
    this.api.invoke(listDunningNotices, { ...query, status: 'DRAFT', size: 100 }),
  );
  protected readonly properties = inject(PropertyOptions);
  protected readonly levelOptions = translatedOptions(this.transloco, LEVELS, 'dunning.levels.');
  protected readonly approved = new PagedList<DunningNoticeResponse>(
    ({ filters, ...query }) =>
      this.api.invoke(listDunningNotices, {
        ...query,
        sort: query.sort ?? APPROVED_SORT,
        status: 'APPROVED',
        level: optionalId(single(filters?.['level'])),
        propertyId: optionalId(single(filters?.['propertyId'])),
        from: single(filters?.['from']),
        to: single(filters?.['to']),
      }),
    undefined,
    {
      filters: ['level', 'propertyId', 'from', 'to'],
      url: true,
      allowed: { level: LEVELS },
      sortable: ['noticeDate', 'level', 'totalOverdue'],
      defaultSort: APPROVED_SORT,
    },
  );
  protected readonly settings = resource({ loader: () => this.api.invoke(getDunningSettings) });
  /** "No notice" and the names of the levels from the settings. */
  protected readonly openLevelOptions = computed<readonly FilterOption[]>(() => {
    const names = new Map(
      (this.settings.hasValue() ? (this.settings.value()?.levels ?? []) : []).map((l) => [
        String(l.level),
        l.name,
      ]),
    );
    return [
      { value: '0', label: this.transloco.translate('dunning.filters.noNotice') },
      ...this.levelOptions().map((o) => ({ ...o, label: names.get(o.value) ?? o.label })),
    ];
  });

  protected readonly openColumns = [
    'tenants',
    'property',
    'total',
    'oldest',
    'age',
    'level',
    'hint',
  ];
  protected ageOptions(t: (key: string) => string): FilterOption[] {
    return AGE_BANDS.map((value) => ({ value, label: t('dunning.age.bands.' + value) }));
  }
  /** Requirement 069: the open items as Excel or CSV, with the filters and sorting of the list. */
  protected readonly openItemsExporter: Exporter = (format, language) =>
    this.api.invoke(exportOpenItems, {
      format,
      language,
      ...openItemFilters(this.openItems.filters()),
      sort: this.openItems.query().sort,
    });
  protected readonly draftColumns = ['select', 'tenants', 'level', 'total', 'fee', 'actions'];
  protected readonly approvedColumns = [
    'noticeDate',
    'tenants',
    'level',
    'total',
    'deadline',
    'actions',
  ];
  protected readonly pageSizeOptions = PAGE_SIZE_OPTIONS;
  protected readonly formatDate = formatDate;
  protected readonly formatMoney = formatMoney;

  protected readonly settingsForm = new FormGroup({
    minimumAmount: new FormControl<number | null>(null, [
      Validators.required,
      Validators.min(0),
      maxDecimals(2),
    ]),
    graceDays: new FormControl<number | null>(null, [
      Validators.required,
      Validators.min(0),
      Validators.max(60),
      wholeNumber,
    ]),
    rentMissingAfterDays: new FormControl<number | null>(null, [
      Validators.required,
      Validators.min(0),
      Validators.max(15),
      wholeNumber,
    ]),
    levels: new FormArray<LevelForm>([]),
  });

  constructor() {
    effect(() => {
      if (this.settings.hasValue()) {
        const s = this.settings.value();
        this.settingsForm.controls.levels.clear();
        for (const level of s.levels) {
          this.settingsForm.controls.levels.push(
            new FormGroup({
              level: new FormControl(level.level, { nonNullable: true }),
              name: new FormControl(level.name, {
                nonNullable: true,
                validators: [Validators.required, Validators.maxLength(100)],
              }),
              fee: new FormControl<number | null>(level.fee, [
                Validators.required,
                Validators.min(0),
                maxDecimals(2),
              ]),
              deadlineDays: new FormControl<number | null>(level.deadlineDays, [
                Validators.required,
                Validators.min(1),
                Validators.max(60),
                wholeNumber,
              ]),
            }),
          );
        }
        this.settingsForm.patchValue({
          minimumAmount: s.minimumAmount,
          graceDays: s.graceDays,
          rentMissingAfterDays: s.rentMissingAfterDays ?? 3,
        });
        if (this.currentUser.canEditAccountingSettings()) {
          this.settingsForm.enable();
        } else {
          this.settingsForm.disable();
        }
      }
    });
  }

  protected message(control: FormControl<unknown>) {
    return validationMessage(control.errors);
  }

  protected toggle(id: number, checked: boolean): void {
    const next = new Set(this.selected());
    if (checked) {
      next.add(id);
    } else {
      next.delete(id);
    }
    this.selected.set(next);
  }

  protected async propose(): Promise<void> {
    await this.run(async () => {
      const result = await this.api.invoke(proposeDunningNotices);
      this.notify.confirm(this.transloco.translate('dunning.proposed', { count: result.drafts }));
    });
  }

  /** Approves one after the other; approving several ends with the letters per language (requirement 217). */
  protected async approve(
    notices: readonly DunningNoticeResponse[],
    summary = false,
  ): Promise<void> {
    await this.run(async () => {
      const languages = { german: 0, english: 0 };
      for (const notice of notices) {
        const approved = await this.api.invoke(approveDunningNotice, {
          id: notice.id,
          body: { version: notice.version },
        });
        if (approved.letterLanguage === 'en') {
          languages.english++;
        } else {
          languages.german++;
        }
      }
      this.selected.set(new Set());
      if (summary) {
        this.notify.confirm(
          this.transloco.translate('dunning.approvedLanguages', {
            count: notices.length,
            ...languages,
          }),
        );
      }
    });
  }

  protected approveSelected(): Promise<void> {
    return this.approve(
      this.drafts.items().filter((n) => this.selected().has(n.id)),
      true,
    );
  }

  protected async discard(notice: DunningNoticeResponse): Promise<void> {
    await this.run(() =>
      this.api.invoke(discardDunningNotice, { id: notice.id, body: { version: notice.version } }),
    );
  }

  protected async cancel(notice: DunningNoticeResponse): Promise<void> {
    const confirmed = await confirm(this.dialog, {
      titleKey: 'dunning.cancel.title',
      messageKey: 'dunning.cancel.message',
      confirmKey: 'dunning.cancel.confirm',
    });
    if (confirmed) {
      await this.run(() =>
        this.api.invoke(cancelDunningNotice, { id: notice.id, body: { version: notice.version } }),
      );
    }
  }

  /** One letter: the PDF document of the lease. */
  /** Emails the letter of an approved notice to the tenants (decision 62). */
  protected async email(notice: DunningNoticeResponse): Promise<void> {
    this.busy.set(true);
    try {
      const result = await this.api.invoke(emailDunningNotice, { id: notice.id });
      this.emails.queued(result.withoutEmail);
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.approved.reload());
    } finally {
      this.busy.set(false);
    }
  }

  protected async letter(notice: DunningNoticeResponse): Promise<void> {
    if (notice.documentId !== undefined) {
      const content = await this.api.invoke(downloadDocument, { id: notice.documentId });
      saveFile(new Blob([content], { type: 'application/pdf' }), `Mahnung-${notice.id}.pdf`);
    }
  }

  /** All letters on the current page as one PDF for printing. */
  protected async allLetters(): Promise<void> {
    const ids = this.approved.items().map((n) => n.id);
    if (ids.length) {
      const content = await this.api.invoke(downloadDunningLetters, { ids });
      saveFile(new Blob([content], { type: 'application/pdf' }), 'Mahnungen.pdf');
    }
  }

  protected async saveSettings(): Promise<void> {
    if (this.settingsForm.invalid || !this.settings.hasValue()) {
      this.settingsForm.markAllAsTouched();
      return;
    }
    const v = this.settingsForm.getRawValue();
    this.busy.set(true);
    try {
      const saved = await this.api.invoke(updateDunningSettings, {
        body: {
          minimumAmount: v.minimumAmount!,
          graceDays: v.graceDays!,
          rentMissingAfterDays: v.rentMissingAfterDays!,
          levels: v.levels.map((l) => ({
            level: l.level,
            name: l.name.trim(),
            fee: l.fee!,
            deadlineDays: l.deadlineDays!,
          })),
          version: this.settings.value().version,
        },
      });
      this.settings.set(saved);
      this.feedback.saved();
    } catch (error) {
      this.feedback.failed(error, this.settingsForm, () => this.settings.reload());
    } finally {
      this.busy.set(false);
    }
  }

  private async run(action: () => Promise<unknown>): Promise<void> {
    this.busy.set(true);
    try {
      await action();
    } catch (error) {
      this.feedback.failed(error, undefined, () => undefined);
    } finally {
      this.busy.set(false);
      this.drafts.reload();
      this.approved.reload();
      this.openItems.reload();
      this.openTotals.reload();
    }
  }
}
