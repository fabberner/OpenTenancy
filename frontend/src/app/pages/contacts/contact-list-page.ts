import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatPaginatorModule } from '@angular/material/paginator';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSortModule } from '@angular/material/sort';
import { MatTableModule } from '@angular/material/table';
import { MatTooltipModule } from '@angular/material/tooltip';
import { Router, RouterLink } from '@angular/router';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';

import { Api, ContactSummaryResponse, exportContacts, listContacts } from '../../api';
import { saveFile } from '../../core/files/save-file';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { LIST_TOOLBAR } from '../../core/list/list-toolbar';
import { RowLink } from '../../core/list/row-link.directive';
import { PAGE_SIZE_OPTIONS, PagedList, single } from '../../core/list/paged-list';
import { translatedOptions } from '../../core/list/filter-options';
import { FilterOption } from '../../core/list/list-toolbar';
import { SelectionLists } from '../../core/contacts/selection-lists.service';
import { pinnedNoteText } from '../communication/pinned-note';
import {
  ContactExportChoice,
  ContactExportData,
  ContactExportDialog,
} from './contact-export-dialog';
import { ContactFormData, ContactFormDialog, ContactFormResult } from './contact-form-dialog';
import { ContactImportDialog } from './contact-import-dialog';
import { HelpLink } from '../../help/help-link';
import { PhoneCards } from '../../core/layout/phone-cards';
import { PaginatorVisibility } from '../../core/list/paginator-visibility';
import { dialogSize } from '../../core/dialog/dialog-size';
import { Notice } from '../../core/layout/notice';
import { PageHeader } from '../../core/layout/page-header';

type ContactKind = 'PERSON' | 'COMPANY';
type ContactType = NonNullable<ContactSummaryResponse['types']>[number];
const TYPES: readonly ContactType[] = [
  'TENANT',
  'FORMER_TENANT',
  'OWNER',
  'SERVICE_PROVIDER',
  'PORTAL_USER',
];
const KINDS: readonly ContactKind[] = ['PERSON', 'COMPANY'];

/** List of the organization's contacts (requirement 003); contains no sensitive data. */
@Component({
  selector: 'ot-contact-list-page',
  imports: [
    PageHeader,
    Notice,
    PaginatorVisibility,
    PhoneCards,
    HelpLink,
    LIST_TOOLBAR,
    MatButtonModule,
    MatIconModule,
    MatPaginatorModule,
    MatProgressBarModule,
    MatSortModule,
    MatTableModule,
    MatTooltipModule,
    RouterLink,
    RowLink,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './contact-list-page.html',
  styleUrls: ['../properties/property-list-page.scss', './contact-list-page.scss'],
})
export class ContactListPage {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly router = inject(Router);
  protected readonly currentUser = inject(CurrentUserService);

  protected readonly columns = ['name', 'types', 'email', 'phone', 'city'];
  protected readonly pageSizeOptions = PAGE_SIZE_OPTIONS;
  private readonly transloco = inject(TranslocoService);
  protected readonly list = new PagedList<ContactSummaryResponse>(
    ({ filters, ...query }) =>
      this.api.invoke(listContacts, {
        ...query,
        kind: single(filters?.['kind']) as ContactKind | undefined,
        types: filters?.['types'] as ContactType[] | undefined,
        trade: single(filters?.['trade']),
      }),
    undefined,
    {
      filters: ['types', 'kind', 'trade'],
      url: true,
      allowed: { kind: KINDS, types: TYPES },
      sortable: ['name', 'email', 'city'],
      defaultSort: 'name',
    },
  );
  protected readonly kindOptions = translatedOptions(this.transloco, KINDS, 'contacts.kinds.');
  protected readonly typeOptions = translatedOptions(this.transloco, TYPES, 'contacts.types.');
  private readonly selectionLists = inject(SelectionLists);
  /** The trades of the settings, shown as entered (as in the contact dialog). */
  protected readonly tradeOptions = computed<readonly FilterOption[]>(() =>
    this.selectionLists.entries('TRADE').map((trade) => ({ value: trade, label: trade })),
  );
  protected readonly pinnedNoteText = pinnedNoteText;

  /** Import from CSV or Excel (requirement 045); the list reloads when contacts were created. */
  protected async import(): Promise<void> {
    const created = await firstValueFrom(
      this.dialog
        .open<ContactImportDialog, void, boolean>(ContactImportDialog, { ...dialogSize('l') })
        .afterClosed(),
    );
    if (created) {
      this.list.reload();
    }
  }

  /** Export of the filtered list (requirement 045); sensitive data only with access to personal data. */
  protected async export(): Promise<void> {
    const choice = await firstValueFrom(
      this.dialog
        .open<ContactExportDialog, ContactExportData, ContactExportChoice>(ContactExportDialog, {
          data: {
            count: this.list.totalItems(),
            mayIncludeSensitive: this.currentUser.canSeePersonalData(),
          },
        })
        .afterClosed(),
    );
    if (!choice) {
      return;
    }
    const filters = this.list.filters();
    const query = this.list.query();
    const blob = await this.api.invoke(exportContacts, {
      format: choice.format,
      sensitive: choice.sensitive,
      language: this.transloco.getActiveLang(),
      ...(query.q ? { q: query.q } : {}),
      ...(query.sort ? { sort: query.sort } : {}),
      kind: single(filters['kind']) as ContactKind | undefined,
      types: filters['types'] as ContactType[] | undefined,
      trade: single(filters['trade']),
    });
    const date = new Date().toISOString().slice(0, 10);
    saveFile(new Blob([blob]), `contacts-${date}.${choice.format === 'CSV' ? 'csv' : 'xlsx'}`);
  }

  protected async create(): Promise<void> {
    const result = await firstValueFrom(
      this.dialog
        .open<ContactFormDialog, ContactFormData, ContactFormResult>(ContactFormDialog, {
          data: {},
        })
        .afterClosed(),
    );
    if (result && result !== 'reload') {
      await this.router.navigate(['/contacts', result.id]);
    }
  }
}
