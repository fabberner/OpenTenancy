import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  computed,
  effect,
  inject,
  resource,
  signal,
} from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatAutocompleteModule } from '@angular/material/autocomplete';
import { MatButtonModule } from '@angular/material/button';
import { MatChipsModule } from '@angular/material/chips';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatRadioModule } from '@angular/material/radio';
import { MatSelectModule } from '@angular/material/select';
import { DomSanitizer, SafeResourceUrl } from '@angular/platform-browser';
import { RouterLink } from '@angular/router';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { toObservable, toSignal } from '@angular/core/rxjs-interop';
import { debounceTime, firstValueFrom } from 'rxjs';

import {
  Api,
  PaperlessDocumentResponse,
  filePaperlessDocument,
  getPaperlessDocumentFile,
  ignorePaperlessDocument,
  listLeases,
  listPaperlessInbox,
  listProperties,
  listCostTypes,
  listUnits,
  retryPaperlessTags,
  filePaperlessBill,
  getPaperlessBillProposal,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import {
  ContactOption,
  contactName,
  contactSuggestions,
  selectedContact,
} from '../../core/contacts/contact-search';
import { confirm } from '../../core/dialog/confirm-dialog';
import { berlinDay, formatDate, formatDateTime } from '../../core/format';
import { problemOf } from '../../core/forms/problem';
import { HelpLink } from '../../help/help-link';
import { LIST_TOOLBAR, SearchableList } from '../../core/list/list-toolbar';
import { DOCUMENT_CATEGORIES, DocumentCategory } from '../documents/document-files';
import { TaskBadgeService } from '../tasks/task-badge.service';
import { TicketActions } from '../tickets/ticket-actions.service';
import { PaperlessStatus } from './paperless-status';
import { PaginatorVisibility } from '../../core/list/paginator-visibility';
import { Notify } from '../../core/notify';
import { dialogSize } from '../../core/dialog/dialog-size';
import { Notice } from '../../core/layout/notice';
import { EmptyState } from '../../core/layout/empty-state';

type Target = 'property' | 'contact' | 'lease';

interface LeaseOption {
  readonly id: number;
  readonly label: string;
}

const PAGE_SIZE = 20;

/**
 * The document inbox from Paperless-ngx (requirement 164): the documents tagged for OpenTenancy, read live, with a
 * preview and a form to file each one with a property, unit, contact or lease – or to ignore it.
 */
/** Pause after typing before the inbox is searched in Paperless. */
const SEARCH_DELAY_MS = 300;

@Component({
  selector: 'ot-document-inbox',
  imports: [
    EmptyState,
    Notice,
    PaginatorVisibility,
    HelpLink,
    LIST_TOOLBAR,
    MatAutocompleteModule,
    MatButtonModule,
    MatChipsModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatPaginatorModule,
    MatProgressBarModule,
    MatRadioModule,
    MatSelectModule,
    ReactiveFormsModule,
    RouterLink,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './document-inbox-page.html',
  styleUrl: './document-inbox-page.scss',
})
export class DocumentInboxPage {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly notify = inject(Notify);
  private readonly transloco = inject(TranslocoService);
  private readonly sanitizer = inject(DomSanitizer);
  private readonly badge = inject(TaskBadgeService);
  private readonly tickets = inject(TicketActions);
  protected readonly paperless = inject(PaperlessStatus);
  protected readonly currentUser = inject(CurrentUserService);

  protected readonly categories = DOCUMENT_CATEGORIES.filter((c) => c !== 'PICTURE');
  protected readonly pageIndex = signal(0);
  private readonly searchText = signal('');
  private readonly searchTerm = toSignal(
    toObservable(this.searchText).pipe(debounceTime(SEARCH_DELAY_MS)),
    { initialValue: '' },
  );
  /** The search of the list toolbar (requirement 166, decision 439): same field as in the other lists. */
  protected readonly searchList: SearchableList = {
    searchValue: this.searchText.asReadonly(),
    hasActiveFilters: computed(() => this.searchText().trim() !== ''),
    search: (text) => {
      this.searchText.set(text);
      this.pageIndex.set(0);
    },
    clearFilters: () => {
      this.searchText.set('');
      this.pageIndex.set(0);
    },
  };
  private readonly reloadTick = signal(0);

  protected readonly inbox = resource({
    params: () => ({
      page: this.pageIndex(),
      q: this.searchTerm().trim(),
      tick: this.reloadTick(),
    }),
    loader: ({ params }) =>
      this.api.invoke(listPaperlessInbox, {
        page: params.page,
        size: PAGE_SIZE,
        ...(params.q ? { q: params.q } : {}),
      }),
  });
  protected readonly documents = computed(() =>
    this.inbox.hasValue() ? (this.inbox.value()?.items ?? []) : [],
  );
  protected readonly total = computed(() =>
    this.inbox.hasValue() ? (this.inbox.value()?.totalItems ?? 0) : 0,
  );
  protected readonly tagMissing = computed(
    () => this.inbox.hasValue() && this.inbox.value()?.inboxTagMissing === true,
  );
  protected readonly loadProblem = computed(() => {
    const error = this.inbox.error();
    return error ? (problemOf(error)?.code ?? 'PAPERLESS_ERROR') : null;
  });
  protected readonly pageSize = PAGE_SIZE;

  protected readonly selectedId = signal<number | null>(null);
  protected readonly selected = computed(
    () => this.documents().find((d) => d.id === this.selectedId()) ?? null,
  );
  protected readonly preview = signal<SafeResourceUrl | null>(null);
  protected readonly busy = signal(false);
  private previewUrl: string | null = null;

  protected readonly target = signal<Target>('property');
  protected readonly form = new FormGroup({
    propertyId: new FormControl<number | null>(null),
    unitId: new FormControl<number | null>(null),
    contact: new FormControl<ContactOption | string | null>(null, selectedContact),
    lease: new FormControl<LeaseOption | string | null>(null),
    category: new FormControl<DocumentCategory>('OTHER', {
      nonNullable: true,
      validators: Validators.required,
    }),
    description: new FormControl('', { nonNullable: true, validators: Validators.maxLength(2000) }),
  });
  private readonly contactInput = toSignal(this.form.controls.contact.valueChanges, {
    initialValue: null,
  });
  protected readonly contacts = contactSuggestions(this.contactInput);
  protected readonly contactName = contactName;
  private readonly leaseInput = toSignal(this.form.controls.lease.valueChanges, {
    initialValue: null,
  });
  private readonly chosenProperty = toSignal(this.form.controls.propertyId.valueChanges, {
    initialValue: null,
  });

  protected readonly properties = resource({
    loader: () => this.api.invoke(listProperties, { size: 100, sort: 'name' }),
  });
  protected readonly units = resource({
    params: () => {
      const propertyId = this.chosenProperty();
      return propertyId ? { propertyId } : undefined;
    },
    loader: ({ params }) => this.api.invoke(listUnits, { propertyId: params.propertyId }),
  });
  protected readonly leases = resource({
    params: () => {
      const value = this.leaseInput();
      return typeof value === 'string' && value.trim().length > 1 ? { q: value.trim() } : undefined;
    },
    loader: async ({ params }) => {
      const page = await this.api.invoke(listLeases, { q: params.q, size: 10 });
      return page.items.map((l) => ({
        id: l.id,
        label: [l.reference, l.tenantNames.join(', '), l.propertyName].filter(Boolean).join(' · '),
      }));
    },
  });
  protected readonly leaseName = (lease: LeaseOption | string | null): string =>
    typeof lease === 'object' && lease ? lease.label : (lease ?? '');

  constructor() {
    // A new selection fills the form with the suggestions and loads the preview.
    effect(() => {
      const document = this.selected();
      if (document) {
        this.prefill(document);
      }
    });
    effect(() => {
      const id = this.selectedId();
      this.preview.set(null);
      this.releasePreview();
      if (id !== null) {
        void this.loadPreview(id);
      }
    });
    // The first document is chosen when the list loads and nothing is chosen.
    effect(() => {
      const list = this.documents();
      if (list.length && !list.some((d) => d.id === this.selectedId())) {
        this.selectedId.set(list[0].id);
      }
    });
    inject(DestroyRef).onDestroy(() => this.releasePreview());
  }

  protected date(value: string | undefined): string {
    return value ? formatDate(value, this.transloco.getActiveLang()) : '';
  }

  protected dateTime(value: string | null | undefined): string {
    return value ? formatDateTime(value, this.transloco.getActiveLang()) : '';
  }

  protected categoryLabel(category: DocumentCategory): string {
    return this.transloco.translate(`documents.categories.${category}`);
  }

  protected problemText(code: string): string {
    const key = `paperless.connection.problems.${code}`;
    const message = this.transloco.translate(key);
    return message === key
      ? this.transloco.translate('paperless.connection.problems.PAPERLESS_ERROR')
      : message;
  }

  protected choose(document: PaperlessDocumentResponse): void {
    this.selectedId.set(document.id);
  }

  protected page(event: PageEvent): void {
    this.pageIndex.set(event.pageIndex);
  }

  protected reload(): void {
    this.reloadTick.update((n) => n + 1);
    this.paperless.reload();
    this.badge.refresh();
  }

  protected chooseTarget(target: Target): void {
    this.target.set(target);
  }

  protected canFile(): boolean {
    const v = this.form.getRawValue();
    switch (this.target()) {
      case 'property':
        return !!v.propertyId;
      case 'contact':
        return typeof v.contact === 'object' && v.contact !== null;
      case 'lease':
        return typeof v.lease === 'object' && v.lease !== null;
    }
  }

  /**
   * A letter becomes a ticket (requirement 170): the ticket dialog opens prefilled from the document and the
   * suggestions; after saving, the document is filed with the ticket and its tags are switched.
   */
  protected async createTicket(document: PaperlessDocumentResponse): Promise<void> {
    const s = document.suggestion;
    const ticket = await this.tickets.edit({
      ...(s.propertyId ? { propertyId: s.propertyId } : {}),
      fromDocument: {
        title: document.title ?? `Paperless ${document.id}`,
        ...(s.contactId ? { reporter: { id: s.contactId, displayName: s.contactName ?? '' } } : {}),
        fileName: document.title ?? `Paperless ${document.id}`,
      },
    });
    if (!ticket || ticket === 'reload') {
      return;
    }
    this.busy.set(true);
    try {
      const filed = await this.api.invoke(filePaperlessDocument, {
        id: document.id,
        body: { ticketId: ticket.id, category: s.category ?? 'LETTER', confirmed: true },
      });
      this.notify.error(
        this.transloco.translate(
          filed.tagsUpdated ? 'paperless.inbox.ticketFiled' : 'paperless.inbox.filedTagsPending',
          { ref: ticket.reference },
        ),
      );
      this.next();
    } catch (error) {
      this.fail(error);
    } finally {
      this.busy.set(false);
    }
  }

  /**
   * A tenant's notice of termination (requirement 171): the dialog proposes the lease of the suggested contact; on
   * confirmation the document is filed with the lease first, then the notice is recorded with it.
   */
  protected async recordTermination(document: PaperlessDocumentResponse): Promise<void> {
    const { TerminationDialog } = await import('../leases/termination-dialog');
    const s = document.suggestion;
    const recorded = await firstValueFrom(
      this.dialog
        .open(TerminationDialog, {
          ...dialogSize('m'),
          data: {
            fileName: document.title ?? `Paperless ${document.id}`,
            receivedOn: document.added
              ? berlinDay(document.added)
              : berlinDay(new Date().toISOString()),
            ...(s.contactId ? { contactId: s.contactId } : {}),
            fileWithLease: async (leaseId: number) =>
              (
                await this.api.invoke(filePaperlessDocument, {
                  id: document.id,
                  body: { leaseId, category: 'LETTER', confirmed: true },
                })
              ).documentId,
          },
        })
        .afterClosed(),
    );
    if (recorded) {
      this.notify.confirm(this.transloco.translate('leases.termination.recorded'));
      this.next();
    }
  }

  protected async file(confirmed = false): Promise<void> {
    const document = this.selected();
    if (!document || !this.canFile()) {
      return;
    }
    const v = this.form.getRawValue();
    const target =
      this.target() === 'property'
        ? { propertyId: v.propertyId!, ...(v.unitId ? { unitId: v.unitId } : {}) }
        : this.target() === 'contact'
          ? { contactId: (v.contact as ContactOption).id }
          : { leaseId: (v.lease as LeaseOption).id };
    this.busy.set(true);
    try {
      const filed = await this.api.invoke(filePaperlessDocument, {
        id: document.id,
        body: {
          ...target,
          category: v.category,
          ...(v.description.trim() ? { description: v.description.trim() } : {}),
          ...(confirmed ? { confirmed: true } : {}),
        },
      });
      this.notify.error(
        this.transloco.translate(
          filed.tagsUpdated ? 'paperless.inbox.filed' : 'paperless.inbox.filedTagsPending',
        ),
      );
      this.next();
    } catch (error) {
      const code = problemOf(error)?.code;
      if (
        !confirmed &&
        (code === 'PAPERLESS_ALREADY_FILED' || code === 'PAPERLESS_SAME_CONTENT') &&
        (await confirm(this.dialog, {
          titleKey: 'paperless.inbox.confirmTitle',
          messageKey: `paperless.inbox.confirm.${code}`,
          confirmKey: 'paperless.inbox.fileAnyway',
        }))
      ) {
        this.busy.set(false);
        await this.file(true);
        return;
      }
      this.fail(error);
    } finally {
      this.busy.set(false);
    }
  }

  protected async ignore(): Promise<void> {
    const document = this.selected();
    if (!document) {
      return;
    }
    this.busy.set(true);
    try {
      const result = await this.api.invoke(ignorePaperlessDocument, { id: document.id });
      this.notify.error(
        this.transloco.translate(
          result.tagsUpdated ? 'paperless.inbox.ignored' : 'paperless.inbox.filedTagsPending',
        ),
      );
      this.next();
    } catch (error) {
      this.fail(error);
    } finally {
      this.busy.set(false);
    }
  }

  protected async retryTags(document: PaperlessDocumentResponse): Promise<void> {
    this.busy.set(true);
    try {
      const result = await this.api.invoke(retryPaperlessTags, { id: document.id });
      this.notify.error(
        this.transloco.translate(
          result.tagsUpdated ? 'paperless.inbox.tagsUpdated' : 'paperless.inbox.filedTagsPending',
        ),
      );
      this.reload();
    } catch (error) {
      this.fail(error);
    } finally {
      this.busy.set(false);
    }
  }

  /**
   * Opens the bill dialog prefilled from Paperless (requirement 165) with the file attached; after saving, the
   * filing is recorded and the tags in Paperless are switched.
   */
  protected async recordBill(document: PaperlessDocumentResponse): Promise<void> {
    this.busy.set(true);
    try {
      const [proposal, blob, properties, costTypes, { BillDialog }] = await Promise.all([
        this.api.invoke(getPaperlessBillProposal, { id: document.id }),
        this.api.invoke(getPaperlessDocumentFile, { id: document.id }),
        this.api.invoke(listProperties, { size: 100, sort: 'name' }),
        this.api.invoke(listCostTypes),
        import('../bills/bill-dialog'),
      ]);
      const file = new File([blob], `${document.title ?? 'paperless-' + document.id}.pdf`, {
        type: document.mimeType ?? 'application/pdf',
      });
      // Requirement 182: a ZUGFeRD PDF from Paperless is read; its values win over the Paperless fields.
      const { readEInvoiceFile, eInvoicePrefill } = await import('../bills/e-invoice');
      const eInvoice = await readEInvoiceFile(this.api, file);
      const fromPaperless = 'paperless' as const;
      const suggested = 'suggested' as const;
      const vendor = proposal.vendorContactId
        ? { id: proposal.vendorContactId, displayName: proposal.vendorName ?? '' }
        : undefined;
      // Requirement 218: custom fields without a value, unless the e-invoice filled them.
      const missingFields = proposal.missingFields
        .map((field, i) => ({ field, name: proposal.missingFieldNames[i] ?? field }))
        .filter(({ field }) =>
          field === 'INVOICE_NUMBER' ? !eInvoice?.invoiceNumber : !eInvoice?.grossAmount,
        )
        .map(({ name }) => name);
      const result = await firstValueFrom(
        this.dialog
          .open(BillDialog, {
            ...dialogSize('l'),
            data: {
              properties: properties.items.map(({ id, name }) => ({ id, name })),
              costTypes,
              ...(proposal.propertyId
                ? { propertyId: proposal.propertyId }
                : eInvoice?.propertyId
                  ? { propertyId: eInvoice.propertyId }
                  : {}),
              file,
              ...(eInvoice ? { eInvoice } : {}),
              prefill: eInvoice
                ? {
                    ...eInvoicePrefill(eInvoice),
                    ...(proposal.receivedDate ? { receivedDate: proposal.receivedDate } : {}),
                    missingFields,
                  }
                : {
                    ...(proposal.invoiceNumber ? { invoiceNumber: proposal.invoiceNumber } : {}),
                    ...(proposal.invoiceDate ? { invoiceDate: proposal.invoiceDate } : {}),
                    ...(proposal.receivedDate ? { receivedDate: proposal.receivedDate } : {}),
                    ...(proposal.grossAmount ? { grossAmount: proposal.grossAmount } : {}),
                    ...(vendor ? { vendor } : {}),
                    ...(proposal.costTypeId ? { costTypeId: proposal.costTypeId } : {}),
                    ...(proposal.buildingId ? { buildingId: proposal.buildingId } : {}),
                    ...(proposal.unitId ? { unitId: proposal.unitId } : {}),
                    ...(proposal.apportionable === false ? { apportionable: false } : {}),
                    ...(proposal.amountNotTaken ? { amountNotTaken: proposal.amountNotTaken } : {}),
                    ...(proposal.title ? { description: proposal.title } : {}),
                    missingFields,
                    sources: {
                      ...(proposal.invoiceNumber ? { invoiceNumber: fromPaperless } : {}),
                      ...(proposal.invoiceDate ? { invoiceDate: fromPaperless } : {}),
                      ...(proposal.grossAmount ? { grossAmount: fromPaperless } : {}),
                      ...(vendor ? { vendor: suggested } : {}),
                      ...(proposal.propertyId ? { propertyId: suggested } : {}),
                      ...(proposal.costTypeId ? { costTypeId: suggested } : {}),
                    },
                  },
            },
          })
          .afterClosed(),
      );
      if (!result || result === 'reload') {
        return;
      }
      const tags = await this.api.invoke(filePaperlessBill, {
        id: document.id,
        body: { billId: result.id },
      });
      this.notify.error(
        this.transloco.translate(
          result.possibleDuplicate
            ? 'paperless.inbox.billDuplicate'
            : tags.tagsUpdated
              ? 'paperless.inbox.billRecorded'
              : 'paperless.inbox.filedTagsPending',
        ),
      );
      this.next();
    } catch (error) {
      this.fail(error);
    } finally {
      this.busy.set(false);
    }
  }

  /** Opens the file in a new tab (phones show no preview beside the form). */
  protected async open(document: PaperlessDocumentResponse): Promise<void> {
    const tab = window.open('', '_blank');
    try {
      const blob = await this.api.invoke(getPaperlessDocumentFile, { id: document.id });
      const url = URL.createObjectURL(
        new Blob([blob], { type: document.mimeType ?? 'application/pdf' }),
      );
      if (tab) {
        tab.location.href = url;
      }
      setTimeout(() => URL.revokeObjectURL(url), 60_000);
    } catch (error) {
      tab?.close();
      this.fail(error);
    }
  }

  /** Moves on to the next document after filing or ignoring one. */
  private next(): void {
    const list = this.documents();
    const index = list.findIndex((d) => d.id === this.selectedId());
    const following = list[index + 1] ?? list[index - 1] ?? null;
    this.selectedId.set(following?.id ?? null);
    this.reload();
  }

  private prefill(document: PaperlessDocumentResponse): void {
    const s = document.suggestion;
    const contact = s.contactId ? { id: s.contactId, displayName: s.contactName ?? '' } : null;
    this.target.set(contact ? 'contact' : 'property');
    this.form.reset({
      propertyId: s.propertyId ?? null,
      unitId: null,
      contact,
      lease: null,
      category: s.category ?? 'OTHER',
      description: document.title ?? '',
    });
  }

  private async loadPreview(id: number): Promise<void> {
    const document = this.documents().find((d) => d.id === id);
    if (!document || (document.mimeType && !document.mimeType.startsWith('application/pdf'))) {
      return;
    }
    try {
      const blob = await this.api.invoke(getPaperlessDocumentFile, { id });
      if (this.selectedId() !== id) {
        return;
      }
      this.previewUrl = URL.createObjectURL(new Blob([blob], { type: 'application/pdf' }));
      // Own blob URL of the PDF the API returned (type fixed to application/pdf), no foreign URL.
      this.preview.set(this.sanitizer.bypassSecurityTrustResourceUrl(this.previewUrl)); // NOSONAR typescript:S6268
    } catch {
      this.preview.set(null);
    }
  }

  private releasePreview(): void {
    if (this.previewUrl) {
      URL.revokeObjectURL(this.previewUrl);
      this.previewUrl = null;
    }
  }

  private fail(error: unknown): void {
    const code = problemOf(error)?.code;
    const key = `paperless.connection.problems.${code}`;
    const message = code ? this.transloco.translate(key) : key;
    this.notify.error(
      message === key ? this.transloco.translate('common.errors.saveFailed') : message,
    );
  }
}
