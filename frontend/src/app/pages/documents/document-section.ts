import { ChangeDetectionStrategy, Component, computed, inject, input, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatPaginatorModule } from '@angular/material/paginator';
import { MatSelectModule } from '@angular/material/select';
import { MatSortModule } from '@angular/material/sort';
import { MatTableModule } from '@angular/material/table';
import { MatMenuModule } from '@angular/material/menu';
import { MatTooltipModule } from '@angular/material/tooltip';
import { RouterLink } from '@angular/router';
import { textWorking } from './document-text-panel';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';

import {
  Api,
  DocumentResponse,
  deleteDocument,
  getContact,
  getHousingEntitlement,
  listContactDocuments,
  listLeaseDocuments,
  listPropertyDocuments,
  listTicketDocuments,
  setDocumentPortalVisibility,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { PaperlessStatus } from '../paperless/paperless-status';
import { DocumentActions } from './document-actions.service';
import { confirm } from '../../core/dialog/confirm-dialog';
import { formatDate } from '../../core/format';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { PAGE_SIZE_OPTIONS, PagedList } from '../../core/list/paged-list';
import { HousingEntitlementData, HousingEntitlementDialog } from './housing-entitlement-dialog';
import { DocumentEditDialog, DocumentEditResult } from './document-edit-dialog';
import {
  DOCUMENT_CATEGORIES,
  DocumentCategory,
  formatFileSize,
  formatInstant,
  openDocumentFile,
} from './document-files';
import { DocumentOwner, DocumentUploadDialog } from './document-upload-dialog';
import { HelpLink } from '../../help/help-link';
import { documentEmail, openSendEmail } from '../mail/send-email-dialog';
import { DispatchDialog, DispatchDialogData } from '../dispatches/dispatch-dialog';
import { PaginatorVisibility } from '../../core/list/paginator-visibility';
import { Notify } from '../../core/notify';
import { dialogSize } from '../../core/dialog/dialog-size';
import { SectionHeader } from '../../core/layout/section-header';
import { Notice } from '../../core/layout/notice';
import { FilterChip, FilterOption, signalFilter } from '../../core/list/list-toolbar';

const DEFAULT_SORT = 'createdAt,desc';

/** Documents of a property (including its units), a contact, a lease or a ticket (requirement 005). */
@Component({
  selector: 'ot-document-section',
  imports: [
    FilterChip,
    Notice,
    SectionHeader,
    PaginatorVisibility,
    HelpLink,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatIconModule,
    MatPaginatorModule,
    MatSelectModule,
    MatSortModule,
    MatTableModule,
    MatMenuModule,
    MatTooltipModule,
    RouterLink,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './document-section.html',
  styleUrl: './document-section.scss',
})
export class DocumentSection {
  private readonly api = inject(Api);
  protected readonly textWorking = textWorking;
  private readonly dialog = inject(MatDialog);
  private readonly feedback = inject(SaveFeedback);
  private readonly notify = inject(Notify);
  private readonly transloco = inject(TranslocoService);
  protected readonly currentUser = inject(CurrentUserService);
  /** Links to Paperless-ngx for documents filed from it (requirement 164). */
  protected readonly paperless = inject(PaperlessStatus);
  protected readonly actions = inject(DocumentActions);

  readonly owner = input.required<DocumentOwner>();
  /** Editors of an object that is not archived. */
  readonly canEdit = input.required<boolean>();

  protected readonly categories = DOCUMENT_CATEGORIES;
  protected readonly category = signal<DocumentCategory | null>(null);
  protected readonly busy = signal(false);
  protected readonly pageSizeOptions = PAGE_SIZE_OPTIONS;
  protected readonly list = new PagedList<DocumentResponse, ListFilters>(
    ({ owner, category, sort, ...query }) => {
      const params = { ...query, sort: sort ?? DEFAULT_SORT, ...(category ? { category } : {}) };
      switch (owner.kind) {
        case 'property':
          return this.api.invoke(listPropertyDocuments, {
            ...params,
            propertyId: owner.propertyId,
            includeUnits: true,
            ...(owner.unitId === undefined ? {} : { unitId: owner.unitId }),
          });
        case 'lease':
          return this.api.invoke(listLeaseDocuments, { ...params, leaseId: owner.leaseId });
        case 'ticket':
          return this.api.invoke(listTicketDocuments, { ...params, ticketId: owner.ticketId });
        default:
          return this.api.invoke(listContactDocuments, { ...params, contactId: owner.contactId });
      }
    },
    () => ({ owner: this.owner(), category: this.category() }),
  );
  protected readonly formatDate = formatDate;
  /** Today as ISO date, to mark expired documents. */
  protected readonly today = new Date().toISOString().slice(0, 10);
  protected readonly formatFileSize = formatFileSize;
  protected readonly formatInstant = formatInstant;

  /** Documents chosen to be sent to the portals (requirement 092), by ID with their file name. */
  protected readonly selected = signal<ReadonlyMap<number, string>>(new Map());
  /** Property, lease and contact documents can be sent to the portals by staff who share with it. */
  protected readonly canDispatch = computed(
    () => this.owner().kind !== 'ticket' && this.canEdit() && this.currentUser.canInvitePortal(),
  );

  protected columns(): string[] {
    const columns =
      this.owner().kind === 'property'
        ? ['fileName', 'category', 'scope', 'sizeBytes', 'createdAt', 'actions']
        : ['fileName', 'category', 'sizeBytes', 'createdAt', 'actions'];
    return this.canDispatch() ? ['select', ...columns] : columns;
  }

  protected toggleSelected(document: DocumentResponse, checked: boolean): void {
    const next = new Map(this.selected());
    if (checked) {
      next.set(document.id, document.fileName);
    } else {
      next.delete(document.id);
    }
    this.selected.set(next);
  }

  /** Opens the dispatch dialog with the chosen documents and the object of the list as recipients. */
  protected async dispatch(): Promise<void> {
    const owner = this.owner();
    const documents = [...this.selected()].map(([id, fileName]) => ({ id, fileName }));
    let data: DispatchDialogData = { documents };
    if (owner.kind === 'property') {
      data = { documents, propertyId: owner.propertyId };
    } else if (owner.kind === 'lease') {
      data = { documents, leaseId: owner.leaseId };
    } else if (owner.kind === 'contact') {
      const contact = await this.api.invoke(getContact, { id: owner.contactId }).catch(() => null);
      data = contact
        ? { documents, contact: { id: contact.id, displayName: contact.displayName } }
        : { documents };
    }
    const sent = await firstValueFrom(
      this.dialog.open(DispatchDialog, { data, ...dialogSize('m') }).afterClosed(),
    );
    if (sent) {
      this.selected.set(new Map());
    }
  }

  protected unitLabel(document: DocumentResponse): string {
    const owner = this.owner();
    if (owner.kind !== 'property' || document.unitId === undefined) {
      return '';
    }
    return (
      owner.units.find((unit) => unit.id === document.unitId)?.label ?? document.unitName ?? ''
    );
  }

  /** The category filter as a chip (requirement 193). */
  protected readonly filters = signalFilter({
    category: Object.assign(() => this.category(), {
      set: (value: string | null) => this.filter(value as DocumentCategory | null),
    }),
  });

  protected categoryOptions(t: (key: string) => string): FilterOption[] {
    return this.categories.map((value) => ({ value, label: t('documents.categories.' + value) }));
  }

  protected filter(category: DocumentCategory | null): void {
    this.category.set(category);
    this.list.firstPage();
  }

  protected async upload(): Promise<void> {
    const stored = await firstValueFrom(
      this.dialog
        .open<DocumentUploadDialog, DocumentOwner, number>(DocumentUploadDialog, {
          data: this.owner(),
        })
        .afterClosed(),
    );
    if (stored) {
      this.list.reload();
    }
  }

  /** The details of a WBS (requirement 047); recorded when missing. */
  protected async housingEntitlement(document: DocumentResponse): Promise<void> {
    const details = await this.api
      .invoke(getHousingEntitlement, { id: document.id })
      .catch(() => null);
    const saved = await firstValueFrom(
      this.dialog
        .open<HousingEntitlementDialog, HousingEntitlementData, boolean>(HousingEntitlementDialog, {
          data: { documentId: document.id, details },
        })
        .afterClosed(),
    );
    if (saved) {
      this.list.reload();
    }
  }

  /** Sending by email (requirement 160) writes correspondence with personal data. */
  protected readonly maySend = computed(
    () => this.currentUser.canWriteLetters() && this.currentUser.canSeePersonalData(),
  );

  /** Paperless only with a connection; never documents that came from it, nor pictures (decision 451). */
  protected canSendToPaperless(document: DocumentResponse): boolean {
    return (
      this.canEdit() &&
      this.paperless.connected() &&
      !document.paperlessDocumentId &&
      document.category !== 'PICTURE'
    );
  }

  /** Whether the menu of a document has anything (requirement 170). */
  protected hasActions(document: DocumentResponse): boolean {
    return (
      this.canEdit() ||
      (this.currentUser.canEditAccounting() && document.category !== 'PICTURE') ||
      this.canSendToPaperless(document)
    );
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

  protected async sendByEmail(document: DocumentResponse): Promise<void> {
    if (await openSendEmail(this.dialog, documentEmail(document))) {
      this.notify.confirm(this.transloco.translate('mail.send.sent'));
    }
  }

  protected async edit(document: DocumentResponse): Promise<void> {
    const result = await firstValueFrom(
      this.dialog
        .open<DocumentEditDialog, DocumentResponse, DocumentEditResult>(DocumentEditDialog, {
          data: document,
        })
        .afterClosed(),
    );
    if (result) {
      this.list.reload();
    }
  }

  /** Shares the document with the tenants in the portal or withdraws it (requirement 027). */
  protected async togglePortal(document: DocumentResponse): Promise<void> {
    await this.setAudience(document, !this.forTenants(document), this.forOwners(document));
  }

  /** Shares a property or unit document with the owners in the portal or withdraws it (requirement 032). */
  protected async toggleOwners(document: DocumentResponse): Promise<void> {
    await this.setAudience(document, this.forTenants(document), !this.forOwners(document));
  }

  protected forTenants(document: DocumentResponse): boolean {
    return document.portalAudience === 'TENANTS' || document.portalAudience === 'BOTH';
  }

  protected forOwners(document: DocumentResponse): boolean {
    return document.portalAudience === 'OWNERS' || document.portalAudience === 'BOTH';
  }

  /** Documents of the property or a unit can be shared with owners. */
  protected ownerDocument(document: DocumentResponse): boolean {
    return document.propertyId !== undefined && document.leaseId === undefined;
  }

  private async setAudience(
    document: DocumentResponse,
    tenants: boolean,
    owners: boolean,
  ): Promise<void> {
    const audience = tenants ? (owners ? 'BOTH' : 'TENANTS') : owners ? 'OWNERS' : 'NONE';
    this.busy.set(true);
    try {
      await this.api.invoke(setDocumentPortalVisibility, {
        id: document.id,
        body: { audience, version: document.version },
      });
      this.list.reload();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.list.reload());
    } finally {
      this.busy.set(false);
    }
  }

  protected async delete(document: DocumentResponse): Promise<void> {
    const confirmed = await confirm(this.dialog, {
      titleKey: 'documents.delete.title',
      messageKey: 'documents.delete.message',
      messageParams: { name: document.fileName },
      confirmKey: 'common.delete',
    });
    if (!confirmed) {
      return;
    }
    this.busy.set(true);
    try {
      await this.api.invoke(deleteDocument, { id: document.id, version: document.version });
      this.list.reload();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.list.reload());
    } finally {
      this.busy.set(false);
    }
  }

  /** Opens or downloads the file (see openDocumentFile). */
  protected async open(document: DocumentResponse): Promise<void> {
    try {
      await openDocumentFile(this.api, document);
    } catch {
      this.notify.error(this.transloco.translate('common.errors.loadFailed'));
    }
  }
}

interface ListFilters {
  readonly owner: DocumentOwner;
  readonly category: DocumentCategory | null;
}
