import { ChangeDetectionStrategy, Component, OnInit, signal, inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatChipsModule } from '@angular/material/chips';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatTooltipModule } from '@angular/material/tooltip';
import { MatPaginatorModule } from '@angular/material/paginator';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSortModule } from '@angular/material/sort';
import { MatTableModule } from '@angular/material/table';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { EmptyState } from '../../core/layout/empty-state';
import { PropertyTile } from './property-tile';
import { firstValueFrom } from 'rxjs';

import { Api, PropertySummaryResponse, listProperties } from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { formatAddress } from '../../core/forms/address-form';
import { translatedOptions } from '../../core/list/filter-options';
import { LIST_TOOLBAR } from '../../core/list/list-toolbar';
import { RowLink } from '../../core/list/row-link.directive';
import { PAGE_SIZE_OPTIONS, PagedList, single } from '../../core/list/paged-list';
import { PropertyFormData, PropertyFormDialog, PropertyFormResult } from './property-form-dialog';
import { PropertyImportDialog } from './property-import-dialog';
import { PropertyWorkbookData, PropertyWorkbookDialog } from './property-workbook-dialog';
import { HelpLink } from '../../help/help-link';
import { Thumbnail } from '../documents/thumbnail';
import { PhoneCards } from '../../core/layout/phone-cards';
import { PaginatorVisibility } from '../../core/list/paginator-visibility';
import { dialogSize } from '../../core/dialog/dialog-size';
import { Notice } from '../../core/layout/notice';
import { PageHeader } from '../../core/layout/page-header';
import { ViewSwitch } from '../../core/list/view-switch';
import { pinnedNoteText } from '../communication/pinned-note';

type PropertyKind = 'RENTAL' | 'CONDOMINIUM';
const KINDS: readonly PropertyKind[] = ['RENTAL', 'CONDOMINIUM'];

/** List of the organization's properties (requirement 001). */
const VIEW_KEY = 'ot.properties.view';

/** The remembered view; picture tiles unless the user chose the list (requirement 137, changed 2026-12-07). */
export function storedView(): 'list' | 'grid' {
  try {
    return localStorage.getItem(VIEW_KEY) === 'list' ? 'list' : 'grid';
  } catch {
    return 'grid';
  }
}

@Component({
  selector: 'ot-property-list-page',
  imports: [
    ViewSwitch,
    PageHeader,
    Notice,
    PaginatorVisibility,
    PropertyTile,
    EmptyState,
    MatButtonToggleModule,
    PhoneCards,
    Thumbnail,
    LIST_TOOLBAR,
    HelpLink,
    MatButtonModule,
    MatChipsModule,
    MatIconModule,
    MatTooltipModule,
    MatPaginatorModule,
    MatProgressBarModule,
    MatSortModule,
    MatTableModule,
    RouterLink,
    RowLink,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './property-list-page.html',
  styleUrl: './property-list-page.scss',
})
export class PropertyListPage implements OnInit {
  private readonly api = inject(Api);
  protected readonly pinnedNoteText = pinnedNoteText;
  private readonly dialog = inject(MatDialog);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  protected readonly currentUser = inject(CurrentUserService);

  protected readonly columns = ['name', 'city', 'buildingCount', 'unitCount'];
  protected readonly pageSizeOptions = PAGE_SIZE_OPTIONS;
  /** List or grid of picture tiles (requirement 137), remembered per browser; never needed for the data. */
  protected readonly view = signal<'list' | 'grid'>(storedView());

  protected setView(view: 'list' | 'grid'): void {
    this.view.set(view);
    try {
      localStorage.setItem(VIEW_KEY, view);
    } catch {
      // Storage may be blocked (private mode); the choice then lasts for this page only.
    }
  }
  protected readonly formatAddress = formatAddress;
  private readonly transloco = inject(TranslocoService);

  /** "Only mine": the properties the user is responsible for (requirement 022). */
  protected readonly list = new PagedList<PropertySummaryResponse, { me: number | null }>(
    ({ filters, me, ...query }) =>
      this.api.invoke(listProperties, {
        ...query,
        includeArchived: single(filters?.['archived']) === 'true',
        kind: single(filters?.['kind']) as PropertyKind | undefined,
        ...(single(filters?.['mine']) === 'true' && me !== null ? { responsibleUserId: me } : {}),
      }),
    () => ({ me: this.currentUser.userId() }),
    {
      filters: ['kind', 'mine', 'archived'],
      url: true,
      allowed: { kind: KINDS, mine: ['true'], archived: ['true'] },
      sortable: ['name', 'city', 'units'],
      defaultSort: 'name',
    },
  );
  protected readonly kindOptions = translatedOptions(this.transloco, KINDS, 'properties.kinds.');

  ngOnInit(): void {
    // From the setup assistant (requirement 154): "?action=create" or "?action=import" opens the dialog once.
    const action = this.route.snapshot.queryParamMap.get('action');
    if (action === 'create' || action === 'import' || action === 'workbook') {
      void this.router.navigate([], {
        queryParams: { action: null },
        queryParamsHandling: 'merge',
        replaceUrl: true,
      });
      setTimeout(
        () =>
          void (action === 'create'
            ? this.create()
            : action === 'workbook'
              ? this.importWorkbook()
              : this.importFile()),
      );
    }
  }

  /** Import of properties, buildings and units from CSV or Excel (requirement 096). */
  protected async importFile(): Promise<void> {
    const created = await firstValueFrom(
      this.dialog
        .open<PropertyImportDialog, void, boolean>(PropertyImportDialog, { ...dialogSize('l') })
        .afterClosed(),
    );
    if (created) {
      this.list.reload();
    }
  }

  /** A whole property from one workbook (requirement 156). */
  protected async importWorkbook(): Promise<void> {
    const created = await firstValueFrom(
      this.dialog
        .open<PropertyWorkbookDialog, PropertyWorkbookData, boolean>(PropertyWorkbookDialog, {
          data: {},
          ...dialogSize('l'),
        })
        .afterClosed(),
    );
    if (created) {
      this.list.reload();
    }
  }

  protected async create(): Promise<void> {
    const ref = this.dialog.open<PropertyFormDialog, PropertyFormData, PropertyFormResult>(
      PropertyFormDialog,
      { data: {} },
    );
    const result = await firstValueFrom(ref.afterClosed());
    if (result && result !== 'reload') {
      await this.router.navigate(['/properties', result.id]);
    }
  }
}
