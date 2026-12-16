import { NgTemplateOutlet } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatDialog } from '@angular/material/dialog';
import { firstValueFrom } from 'rxjs';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatPaginatorModule } from '@angular/material/paginator';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatMenuModule } from '@angular/material/menu';
import { MatSortModule } from '@angular/material/sort';
import { MatTabsModule } from '@angular/material/tabs';
import { MatTooltipModule } from '@angular/material/tooltip';
import { MatTableModule } from '@angular/material/table';
import { RouterLink } from '@angular/router';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import {
  Api,
  DocumentListItemResponse,
  DocumentResponse,
  PaperlessExportResponse,
  listDocuments,
} from '../../api';
import { optionalId, translatedOptions } from '../../core/list/filter-options';
import { LIST_TOOLBAR } from '../../core/list/list-toolbar';
import { PAGE_SIZE_OPTIONS, PagedList, single } from '../../core/list/paged-list';
import { PropertyOptions } from '../../core/list/property-options';
import { formatDate } from '../../core/format';
import {
  DOCUMENT_CATEGORIES,
  DocumentCategory,
  formatFileSize,
  formatInstant,
  openDocumentFile,
} from './document-files';
import { HelpLink } from '../../help/help-link';
import { PhoneCards } from '../../core/layout/phone-cards';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { TabState } from '../../core/tabs/tab-state';
import { DocumentInboxPage } from '../paperless/document-inbox-page';
import { DocumentActions } from './document-actions.service';
import { PaperlessStatus } from '../paperless/paperless-status';
import {
  PaperlessExportDialog,
  PaperlessExportDialogData,
} from '../paperless/paperless-export-dialog';
import {
  PaperlessExportProgress,
  PaperlessExportTracker,
} from '../paperless/paperless-export-progress';
import { TaskBadgeService } from '../tasks/task-badge.service';
import { PaginatorVisibility } from '../../core/list/paginator-visibility';
import { Notify } from '../../core/notify';
import { Notice } from '../../core/layout/notice';
import { PageHeader } from '../../core/layout/page-header';

/** Newest first unless the user sorts otherwise. */
const DEFAULT_SORT = 'createdAt,desc';

/** Link and label of what a document belongs to. */
export interface DocumentSubject {
  readonly link: (string | number)[];
  readonly kind: 'contact' | 'lease' | 'ticket' | 'unit' | 'property';
  readonly name: string;
}

/** What a document of the list belongs to: contact, lease, ticket, unit or property. */
export function documentSubject(item: DocumentListItemResponse): DocumentSubject {
  const d = item.document;
  if (d.contactId) {
    return { link: ['/contacts', d.contactId], kind: 'contact', name: item.contactName ?? '' };
  }
  if (d.leaseId) {
    return { link: ['/leases', d.leaseId], kind: 'lease', name: item.leaseReference ?? '' };
  }
  if (d.ticketId) {
    return { link: ['/tickets', d.ticketId], kind: 'ticket', name: item.ticketTitle ?? '' };
  }
  if (d.unitId) {
    return {
      link: ['/properties', d.propertyId!],
      kind: 'unit',
      name: `${item.propertyName ?? ''} · ${d.unitName ?? ''}`,
    };
  }
  return { link: ['/properties', d.propertyId!], kind: 'property', name: item.propertyName ?? '' };
}

/**
 * All documents of the organization (requirement 005): search in file name and description, filter by category
 * and property, open the file or the record it belongs to. Uploads happen on the records themselves. With a
 * Paperless-ngx connection the page has a second tab with the inbox (requirement 166).
 */
@Component({
  selector: 'ot-documents-page',
  imports: [
    PageHeader,
    Notice,
    PaginatorVisibility,
    DocumentInboxPage,
    MatCheckboxModule,
    MatMenuModule,
    PaperlessExportProgress,
    NgTemplateOutlet,
    MatTabsModule,
    MatTooltipModule,
    PhoneCards,
    LIST_TOOLBAR,
    HelpLink,
    MatButtonModule,
    MatIconModule,
    MatPaginatorModule,
    MatProgressBarModule,
    MatSortModule,
    MatTableModule,
    RouterLink,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './documents-page.html',
  styleUrls: ['../properties/property-list-page.scss', './documents-page.scss'],
})
export class DocumentsPage {
  private readonly api = inject(Api);
  private readonly notify = inject(Notify);
  private readonly transloco = inject(TranslocoService);

  private readonly paperless = inject(PaperlessStatus);
  protected readonly currentUser = inject(CurrentUserService);
  protected readonly badge = inject(TaskBadgeService);
  /** The Paperless inbox is a tab here (requirement 166, decision 438): with a connection and its permission. */
  protected readonly inboxAvailable = computed(
    () => this.paperless.connected() && this.currentUser.canUseDocumentInbox(),
  );
  protected readonly tabs = new TabState(
    computed(() => (this.inboxAvailable() ? ['all', 'inbox'] : ['all'])),
  );

  /** Users who may change documents send them to Paperless when a connection exists (requirement 169). */
  protected readonly canSendToPaperless = computed(
    () => this.paperless.connected() && this.currentUser.canEditMasterData(),
  );
  protected readonly columns = computed(() => [
    ...(this.canSendToPaperless() ? ['select'] : []),
    'fileName',
    'category',
    'subject',
    'createdAt',
    'size',
    ...(this.hasActions() ? ['actions'] : []),
  ]);
  /** Tickets and bills from documents (requirement 170), sending to Paperless (requirement 169). */
  protected readonly hasActions = computed(
    () =>
      this.currentUser.canEditMasterData() ||
      this.currentUser.canEditAccounting() ||
      this.canSendToPaperless(),
  );
  protected readonly actions = inject(DocumentActions);
  protected readonly selected = signal<ReadonlySet<number>>(new Set());
  private readonly dialog = inject(MatDialog);
  private readonly tracker = inject(PaperlessExportTracker);
  protected readonly categories = DOCUMENT_CATEGORIES;
  protected readonly pageSizeOptions = PAGE_SIZE_OPTIONS;
  protected readonly properties = inject(PropertyOptions);
  protected readonly categoryOptions = translatedOptions(
    this.transloco,
    DOCUMENT_CATEGORIES,
    'documents.categories.',
  );
  protected readonly list = new PagedList<DocumentListItemResponse>(
    ({ filters, ...query }) =>
      this.api.invoke(listDocuments, {
        ...query,
        sort: query.sort ?? DEFAULT_SORT,
        category: single(filters?.['category']) as DocumentCategory | undefined,
        propertyId: optionalId(single(filters?.['propertyId'])),
        from: single(filters?.['from']),
        to: single(filters?.['to']),
      }),
    undefined,
    {
      filters: ['category', 'propertyId', 'from', 'to'],
      url: true,
      allowed: { category: DOCUMENT_CATEGORIES },
      sortable: ['fileName', 'category', 'sizeBytes', 'createdAt'],
      defaultSort: DEFAULT_SORT,
    },
  );
  protected readonly subject = documentSubject;
  protected readonly formatDate = formatDate;
  protected readonly formatFileSize = formatFileSize;
  protected readonly formatInstant = formatInstant;

  protected readonly allSelected = computed(() => {
    const items = this.list.items();
    return items.length > 0 && items.every((item) => this.selected().has(item.document.id));
  });

  protected toggle(id: number, checked: boolean): void {
    const next = new Set(this.selected());
    if (checked) {
      next.add(id);
    } else {
      next.delete(id);
    }
    this.selected.set(next);
  }

  /** All documents of the page shown; the selection of other pages stays. */
  protected toggleAll(checked: boolean): void {
    const next = new Set(this.selected());
    for (const item of this.list.items()) {
      if (checked) {
        next.add(item.document.id);
      } else {
        next.delete(item.document.id);
      }
    }
    this.selected.set(next);
  }

  protected async sendToPaperless(): Promise<void> {
    const started = await firstValueFrom(
      this.dialog
        .open<PaperlessExportDialog, PaperlessExportDialogData, PaperlessExportResponse>(
          PaperlessExportDialog,
          { data: { documentIds: [...this.selected()] }, autoFocus: 'dialog' },
        )
        .afterClosed(),
    );
    if (started) {
      this.selected.set(new Set());
      this.tracker.started(started);
    }
  }

  protected async recordTermination(document: DocumentResponse): Promise<void> {
    if (await this.actions.recordTermination(document)) {
      this.list.reload();
    }
  }

  protected async recordBill(document: DocumentResponse): Promise<void> {
    if (await this.actions.recordBill(document)) {
      this.list.reload();
    }
  }

  protected async open(item: DocumentListItemResponse): Promise<void> {
    try {
      await openDocumentFile(this.api, item.document);
    } catch {
      this.notify.error(this.transloco.translate('common.errors.loadFailed'));
    }
  }
}
