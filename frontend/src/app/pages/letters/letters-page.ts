import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  resource,
  signal,
} from '@angular/core';
import { MatMenuModule } from '@angular/material/menu';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatPaginatorModule } from '@angular/material/paginator';
import { MatSortModule } from '@angular/material/sort';
import { MatTableModule } from '@angular/material/table';
import { MatTabsModule } from '@angular/material/tabs';
import { MatTooltipModule } from '@angular/material/tooltip';
import { RouterLink } from '@angular/router';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { LocalListSpec, localPage } from '../../core/list/local-page';
import { EmailDetailDialog } from './email-detail-dialog';
import { NoteDialog, NoteDialogData, NoteDialogResult } from '../communication/note-dialog';
import { openSendEmail } from '../mail/send-email-dialog';
import { firstValueFrom } from 'rxjs';

import {
  Api,
  CorrespondenceEmailResponse,
  EmailResponse,
  LetterResponse,
  LetterTemplateResponse,
  deleteLetterTemplate,
  downloadDocument,
  getNote,
  listCorrespondenceEmails,
  listEmails,
  listLetterTemplates,
  listLetters,
  resetLetterTemplate,
  retryEmail,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { confirm } from '../../core/dialog/confirm-dialog';
import { saveFile } from '../../core/files/save-file';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { translatedOptions } from '../../core/list/filter-options';
import { LIST_TOOLBAR } from '../../core/list/list-toolbar';
import { ContactChip } from '../../core/list/contact-chip';
import { PropertyOptions } from '../../core/list/property-options';
import { FilterValues, PAGE_SIZE_OPTIONS, PagedList, single } from '../../core/list/paged-list';
import { formatInstant } from '../documents/document-files';
import { emailError } from './email-errors';
import { TemplateDialog, TemplateDialogResult } from './template-dialog';
import { HelpLink } from '../../help/help-link';
import { Flag } from '../../core/i18n/flag';
import { CircularList } from '../circulars/circular-list';
import { AreaTabs } from '../../core/layout/area-tabs';
import { PaginatorVisibility } from '../../core/list/paginator-visibility';
import { Notify } from '../../core/notify';
import { dialogSize } from '../../core/dialog/dialog-size';
import { TabState } from '../../core/tabs/tab-state';
import { Status } from '../../core/status/status';
import { PageHeader } from '../../core/layout/page-header';

type EmailStatus = EmailResponse['status'];
type Channel = LetterResponse['channel'];
const CHANNELS: readonly Channel[] = ['POST', 'EMAIL'];
const EMAIL_STATUSES: readonly EmailStatus[] = ['QUEUED', 'SENT', 'FAILED'];
type Direction = NonNullable<CorrespondenceEmailResponse['direction']>;
const DIRECTIONS: readonly Direction[] = ['IN', 'OUT'];

const TABS = ['letters', 'circulars', 'received', 'emails', 'templates'];

/** The filters the letters and the kept emails share (requirement 218). */
const CORRESPONDENCE_FILTERS = ['propertyId', 'contactId', 'from', 'to'] as const;

/** Property, contact and period of a list as parameters of the API. */
export function correspondenceFilters(filters: FilterValues | undefined): {
  propertyId?: number;
  contactId?: number;
  from?: string;
  to?: string;
} {
  const id = (name: string) => {
    const value = Number(single(filters?.[name]));
    return Number.isInteger(value) && value > 0 ? value : undefined;
  };
  const propertyId = id('propertyId');
  const contactId = id('contactId');
  const from = single(filters?.['from']);
  const to = single(filters?.['to']);
  return {
    ...(propertyId ? { propertyId } : {}),
    ...(contactId ? { contactId } : {}),
    ...(from ? { from } : {}),
    ...(to ? { to } : {}),
  };
}

/** Written letters, the email outbox and the letter templates (requirement 019). */
type EmailSource = EmailResponse['source'];
const EMAIL_SOURCES: readonly EmailSource[] = [
  'LETTER',
  'STATEMENT',
  'DUNNING_NOTICE',
  'HANDOVER_PROTOCOL',
  'OWNER_STATEMENT',
  'PORTAL',
  'MEETING',
  'WRITTEN_RESOLUTION',
  'CIRCULAR',
  'DIRECT_DEBIT',
  'CONFIRMATION',
  'OWNER_REPORT',
  'CONSUMPTION',
  'APPOINTMENT',
  'APPLICATION',
  'CONTRACTOR',
];
const TEMPLATE_CATEGORIES: readonly LetterTemplateResponse['category'][] = [
  'TENANT',
  'CONTACT',
  'CONTRACTOR',
  'RENT_INCREASE',
  'GENERAL',
  'PERMISSION',
  'SALE',
  'SALE_CONSENT',
  'DEPOSIT',
  'CIRCULAR',
];
const TEMPLATE_LIST: LocalListSpec<LetterTemplateResponse> = {
  search: (tpl) => `${tpl.name} ${tpl.subject ?? ''}`,
  filters: {
    language: (tpl, values) => values.includes(tpl.language),
    category: (tpl, values) => values.includes(tpl.category),
  },
};

@Component({
  selector: 'ot-letters-page',
  imports: [
    MatMenuModule,
    PageHeader,
    Status,
    PaginatorVisibility,
    AreaTabs,
    CircularList,
    Flag,
    LIST_TOOLBAR,
    ContactChip,
    MatSortModule,
    HelpLink,
    RouterLink,
    MatButtonModule,
    MatIconModule,
    MatPaginatorModule,
    MatTableModule,
    MatTabsModule,
    MatTooltipModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrls: ['../properties/property-list-page.scss', '../accounting/payments-page.scss'],
  styles: `
    /* The link to the ticket of an order letter: a target of at least 24 px (WCAG 2.5.8), also in short rows. */
    .hint a {
      display: inline-block;
      min-height: 24px;
      line-height: 24px;
    }
    /* The subject opens the email (keyboard); the whole row does too. */
    .subject-link {
      padding: 0;
      border: none;
      background: none;
      color: var(--mat-sys-primary);
      font: inherit;
      font-weight: 500;
      text-align: start;
      cursor: pointer;
    }
    .subject-link:hover,
    .subject-link:focus-visible {
      text-decoration: underline;
    }
    .spacer {
      flex: 1;
    }
    .tab-actions {
      display: flex;
      justify-content: flex-end;
      margin: var(--ot-space-4) 0 var(--ot-space-2);
    }
  `,
  templateUrl: './letters-page.html',
})
export class LettersPage {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly feedback = inject(SaveFeedback);
  private readonly notify = inject(Notify);
  private readonly transloco = inject(TranslocoService);
  protected readonly currentUser = inject(CurrentUserService);
  /** In the URL, so that a notification can open the outbox (requirement 209). */
  protected readonly tabs = new TabState(signal(TABS));

  protected readonly properties = inject(PropertyOptions);

  /** Requirement 218: filtered by property, contact and period, kept in the URL. */
  protected readonly letters = new PagedList<LetterResponse>(
    ({ filters, ...query }) =>
      this.api.invoke(listLetters, {
        ...query,
        channel: single(filters?.['channel']) as Channel | undefined,
        ...correspondenceFilters(filters),
        emailStatus: single(filters?.['emailStatus']) as EmailStatus | undefined,
      }),
    undefined,
    {
      filters: ['channel', ...CORRESPONDENCE_FILTERS, 'emailStatus'],
      url: true,
      allowed: { channel: CHANNELS, emailStatus: EMAIL_STATUSES },
      sortable: ['createdAt'],
      defaultSort: 'createdAt,desc',
    },
  );
  /**
   * The email outbox of the second tab (requirement 134): searched by subject and recipient, filtered by status and
   * kind; its filters are not kept in the URL (one list per page does that).
   */
  protected readonly emails = new PagedList<EmailResponse>(
    ({ filters, ...query }) =>
      this.api.invoke(listEmails, {
        ...query,
        status: single(filters?.['status']) as EmailStatus | undefined,
        source: single(filters?.['source']) as EmailSource | undefined,
      }),
    undefined,
    { filters: ['status', 'source'] },
  );
  /**
   * The emails kept in the correspondence (requirement 159): notes of kind email, received or sent; filtered like the
   * letters (requirement 218), but not in the URL.
   */
  protected readonly received = new PagedList<CorrespondenceEmailResponse>(
    ({ filters, ...query }) =>
      this.api.invoke(listCorrespondenceEmails, {
        ...query,
        direction: single(filters?.['direction']) as Direction | undefined,
        ...correspondenceFilters(filters),
      }),
    undefined,
    { filters: ['direction', ...CORRESPONDENCE_FILTERS] },
  );
  protected readonly receivedColumns = ['occurredAt', 'from', 'subject', 'concerns'];
  protected readonly directionOptions = translatedOptions(
    this.transloco,
    DIRECTIONS,
    'letters.received.directions.',
  );
  protected readonly templates = resource({ loader: () => this.api.invoke(listLetterTemplates) });
  /** The templates, searched and filtered by language and category in the browser (requirement 134). */
  protected readonly templateList = new PagedList<
    LetterTemplateResponse,
    { rows: readonly LetterTemplateResponse[] }
  >(
    ({ rows, ...query }) => Promise.resolve(localPage(rows, query, TEMPLATE_LIST, false)),
    () => ({ rows: this.templates.hasValue() ? this.templates.value() : [] }),
    { filters: ['language', 'category'] },
  );
  protected readonly busy = signal(false);

  protected readonly letterColumns = ['createdAt', 'recipient', 'subject', 'channel', 'actions'];
  protected readonly emailColumns = ['createdAt', 'recipients', 'subject', 'status', 'actions'];
  protected readonly templateColumns = ['name', 'category', 'language', 'state', 'actions'];
  protected readonly emailStatusOptions = translatedOptions(
    this.transloco,
    EMAIL_STATUSES,
    'letters.emailStatuses.',
  );
  protected readonly emailSourceOptions = translatedOptions(
    this.transloco,
    EMAIL_SOURCES,
    'letters.sources.',
  );
  protected readonly templateLanguageOptions = translatedOptions(
    this.transloco,
    ['de', 'en'],
    'languages.',
  );
  protected readonly templateCategoryOptions = translatedOptions(
    this.transloco,
    TEMPLATE_CATEGORIES,
    'letters.categories.',
  );
  protected readonly channelOptions = translatedOptions(
    this.transloco,
    CHANNELS,
    'letters.channels.',
  );
  protected readonly pageSizeOptions = PAGE_SIZE_OPTIONS;
  protected readonly formatInstant = formatInstant;
  protected readonly emailError = emailError;
  protected readonly trackById = (_: number, item: { id: number }) => item.id;

  /** Opens one email of the outbox with its text and attachments (requirement 134). */
  protected openEmail(email: EmailResponse): void {
    this.dialog.open(EmailDetailDialog, {
      data: { id: email.id },
      ...dialogSize('m'),
      autoFocus: 'dialog',
    });
  }

  protected async open(letter: LetterResponse): Promise<void> {
    if (!letter.documentId) {
      return;
    }
    try {
      const content = await this.api.invoke(downloadDocument, { id: letter.documentId });
      saveFile(new Blob([content], { type: 'application/pdf' }), `Brief-${letter.id}.pdf`);
    } catch {
      this.notify.error(this.transloco.translate('common.errors.loadFailed'));
    }
  }

  protected async retry(email: EmailResponse): Promise<void> {
    this.busy.set(true);
    try {
      await this.api.invoke(retryEmail, { id: email.id, body: { version: email.version } });
      this.feedback.saved();
      this.emails.reload();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.emails.reload());
    } finally {
      this.busy.set(false);
    }
  }

  protected async editTemplate(template?: LetterTemplateResponse): Promise<void> {
    const result = await firstValueFrom(
      this.dialog
        .open<TemplateDialog, LetterTemplateResponse | undefined, TemplateDialogResult>(
          TemplateDialog,
          { data: template, ...dialogSize('l') },
        )
        .afterClosed(),
    );
    if (result) {
      this.templates.reload();
    }
  }

  protected async resetTemplate(template: LetterTemplateResponse): Promise<void> {
    const confirmed = await confirm(this.dialog, {
      titleKey: 'letters.templates.reset.title',
      messageKey: 'letters.templates.reset.message',
      messageParams: { name: template.name },
      confirmKey: 'letters.templates.reset.confirm',
    });
    if (confirmed) {
      await this.run(() =>
        this.api.invoke(resetLetterTemplate, {
          id: template.id,
          body: { version: template.version },
        }),
      );
    }
  }

  protected async deleteTemplate(template: LetterTemplateResponse): Promise<void> {
    const confirmed = await confirm(this.dialog, {
      titleKey: 'letters.templates.delete.title',
      messageKey: 'letters.templates.delete.message',
      messageParams: { name: template.name },
      confirmKey: 'common.delete',
    });
    if (confirmed) {
      await this.run(() =>
        this.api.invoke(deleteLetterTemplate, { id: template.id, version: template.version }),
      );
    }
  }

  private async run(action: () => Promise<unknown>): Promise<void> {
    this.busy.set(true);
    try {
      await action();
      this.feedback.saved();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.templates.reload());
    } finally {
      this.busy.set(false);
      this.templates.reload();
    }
  }

  /** Sending a letter by email from a mailbox (requirement 160). */
  protected readonly maySend = computed(
    () => this.currentUser.canWriteLetters() && this.currentUser.canSeePersonalData(),
  );

  protected async sendByEmail(letter: LetterResponse): Promise<void> {
    const place = letter.leaseId ? { leaseId: letter.leaseId } : { contactId: letter.contactId! };
    const sent = await openSendEmail(this.dialog, {
      documents: [{ id: letter.documentId!, fileName: `${letter.subject}.pdf` }],
      places: letter.leaseId || letter.contactId ? [place] : [],
      ...(letter.leaseId || letter.contactId ? { recipientsOf: place } : {}),
      subject: letter.subject,
    });
    if (sent) {
      this.notify.confirm(this.transloco.translate('mail.send.sent'));
      this.received.reload();
    }
  }

  /** Opens a kept email as its note: text, objects and the stored .eml with attachments. */
  protected async openKept(email: CorrespondenceEmailResponse): Promise<void> {
    try {
      const note = await this.api.invoke(getNote, { id: email.id });
      const result = await firstValueFrom(
        this.dialog
          .open<NoteDialog, NoteDialogData, NoteDialogResult>(NoteDialog, {
            data: { note },
            ...dialogSize('m'),
          })
          .afterClosed(),
      );
      if (result) {
        this.received.reload();
      }
    } catch (error) {
      this.feedback.failed(error, undefined, () => undefined);
    }
  }
}
