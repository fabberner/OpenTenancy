import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatChipsModule } from '@angular/material/chips';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatPaginatorModule } from '@angular/material/paginator';
import { MatSortModule } from '@angular/material/sort';
import { MatTableModule } from '@angular/material/table';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';

import { Api, DispatchDetailsResponse, DispatchResponse, listDispatches } from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { SelectionLists } from '../../core/contacts/selection-lists.service';
import { translatedOptions } from '../../core/list/filter-options';
import { LIST_TOOLBAR } from '../../core/list/list-toolbar';
import { PAGE_SIZE_OPTIONS, PagedList, single } from '../../core/list/paged-list';
import { PropertyOptions } from '../../core/list/property-options';
import { HelpLink } from '../../help/help-link';
import { formatInstant } from '../documents/document-files';
import { DispatchDetailDialog } from './dispatch-detail-dialog';
import { DispatchDialog, DispatchDialogData } from './dispatch-dialog';
import { AreaTabs } from '../../core/layout/area-tabs';
import { PaginatorVisibility } from '../../core/list/paginator-visibility';
import { dialogSize } from '../../core/dialog/dialog-size';
import { PageHeader } from '../../core/layout/page-header';

type Status = DispatchResponse['status'];
const STATUSES: readonly Status[] = ['ACTIVE', 'WITHDRAWN'];

/** All dispatches of documents to the portals with their read state (requirement 092). */
@Component({
  selector: 'ot-dispatches-page',
  imports: [
    PageHeader,
    PaginatorVisibility,
    AreaTabs,
    HelpLink,
    LIST_TOOLBAR,
    MatButtonModule,
    MatChipsModule,
    MatIconModule,
    MatPaginatorModule,
    MatSortModule,
    MatTableModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrls: ['../properties/property-list-page.scss'],
  styles: `
    .withdrawn {
      color: var(--mat-sys-on-surface-variant);
      text-decoration: line-through;
    }
    .unread {
      font-weight: 500;
    }
    tr.mat-mdc-row {
      cursor: pointer;
    }
    mat-chip {
      --mat-chip-container-height: 1.5rem;
    }
  `,
  template: `
    <ng-container *transloco="let t; currentLang as lang">
      <!-- Decision 541: the pages of the menu entry as tabs. -->
      <ot-area-tabs area="communication" />
      <ot-page-header>
        <div class="ot-title">
          <h1>{{ t('dispatches.title') }}</h1>
          <ot-help-link chapter="documents" anchor="dispatch" />
        </div>
        <ng-container ngProjectAs="[pageHeaderActions]">
          @if (currentUser.canInvitePortal()) {
            <button
              matButton="filled"
              type="button"
              data-testid="dispatch-create"
              (click)="create()"
            >
              <mat-icon>send</mat-icon>
              {{ t('dispatches.create') }}
            </button>
          }
        </ng-container>
      </ot-page-header>

      <ot-list-toolbar
        [list]="list"
        [searchLabel]="t('dispatches.search')"
        searchTestId="dispatch-search"
      >
        <ot-filter-chip
          [list]="list"
          name="propertyId"
          [label]="t('dispatches.fields.property')"
          [options]="propertyOptions.options()"
          testId="dispatch-property-filter"
        />
        <ot-filter-chip
          [list]="list"
          name="tag"
          [label]="t('dispatches.fields.tags')"
          [options]="tagOptions()"
          testId="dispatch-tag-filter"
        />
        <ot-filter-chip
          [list]="list"
          name="status"
          [label]="t('dispatches.fields.status')"
          [options]="statusOptions()"
          testId="dispatch-status-filter"
        />
        <ot-toggle-chip
          [list]="list"
          name="unread"
          [label]="t('dispatches.onlyUnread')"
          testId="dispatch-unread-filter"
        />
        <ot-period-chip
          [list]="list"
          [label]="t('dispatches.fields.sentAt')"
          testId="dispatch-period"
        />
      </ot-list-toolbar>

      <table
        mat-table
        matSort
        [matSortActive]="list.sortActive()"
        [matSortDirection]="list.sortDirection()"
        (matSortChange)="list.onSort($event)"
        class="table"
        [dataSource]="list.items()"
        [trackBy]="trackById"
        data-testid="dispatch-table"
      >
        <ng-container matColumnDef="sentAt">
          <th mat-header-cell *matHeaderCellDef mat-sort-header>
            {{ t('dispatches.fields.sentAt') }}
          </th>
          <td mat-cell *matCellDef="let d">
            {{ formatInstant(d.sentAt, lang) }}
            @if (d.sentByName) {
              <div class="hint">{{ d.sentByName }}</div>
            }
          </td>
        </ng-container>
        <ng-container matColumnDef="subject">
          <th mat-header-cell *matHeaderCellDef mat-sort-header>
            {{ t('dispatches.fields.subject') }}
          </th>
          <td mat-cell *matCellDef="let d">
            <span [class.withdrawn]="d.status === 'WITHDRAWN'">{{ d.subject }}</span>
            @if (d.propertyName) {
              <div class="hint">{{ d.propertyName }}</div>
            }
          </td>
        </ng-container>
        <ng-container matColumnDef="tags">
          <th mat-header-cell *matHeaderCellDef>{{ t('dispatches.fields.tags') }}</th>
          <td mat-cell *matCellDef="let d">
            <mat-chip-set>
              @for (tag of d.tags; track tag) {
                <mat-chip>{{ tag }}</mat-chip>
              }
            </mat-chip-set>
          </td>
        </ng-container>
        <ng-container matColumnDef="read">
          <th mat-header-cell *matHeaderCellDef>{{ t('dispatches.fields.read') }}</th>
          <td
            mat-cell
            *matCellDef="let d"
            [class.unread]="d.readers < d.recipients"
            [attr.data-testid]="'dispatch-read-count-' + d.id"
          >
            {{ t('dispatches.readCount', { read: d.readers, total: d.recipients }) }}
          </td>
        </ng-container>
        <ng-container matColumnDef="status">
          <th mat-header-cell *matHeaderCellDef>{{ t('dispatches.fields.status') }}</th>
          <td mat-cell *matCellDef="let d">{{ t('dispatches.statuses.' + d.status) }}</td>
        </ng-container>
        <tr mat-header-row *matHeaderRowDef="columns"></tr>
        <tr
          mat-row
          *matRowDef="let d; columns: columns"
          tabindex="0"
          [attr.data-testid]="'dispatch-' + d.id"
          (click)="open(d)"
          (keydown.enter)="open(d)"
        ></tr>
        <tr class="mat-row" *matNoDataRow>
          <td class="mat-cell empty" [attr.colspan]="columns.length">
            {{ t('dispatches.empty') }}
          </td>
        </tr>
      </table>
      <mat-paginator
        [length]="list.totalItems()"
        [pageIndex]="list.pageIndex()"
        [pageSize]="list.pageSize()"
        [pageSizeOptions]="pageSizeOptions"
        (page)="list.onPage($event)"
      />
    </ng-container>
  `,
})
export class DispatchesPage {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly transloco = inject(TranslocoService);
  private readonly selectionLists = inject(SelectionLists);
  protected readonly currentUser = inject(CurrentUserService);
  protected readonly propertyOptions = inject(PropertyOptions);

  protected readonly list = new PagedList<DispatchResponse>(
    ({ filters, ...query }) => {
      const property = single(filters?.['propertyId']);
      const tag = single(filters?.['tag']);
      const from = single(filters?.['from']);
      const to = single(filters?.['to']);
      return this.api.invoke(listDispatches, {
        ...query,
        ...(property ? { propertyId: Number(property) } : {}),
        ...(tag ? { tag } : {}),
        status: single(filters?.['status']) as Status | undefined,
        unread: single(filters?.['unread']) === 'true',
        ...(from ? { from } : {}),
        ...(to ? { to } : {}),
      });
    },
    undefined,
    {
      filters: ['propertyId', 'tag', 'status', 'unread', 'from', 'to'],
      url: true,
      allowed: { status: STATUSES, unread: ['true'] },
      sortable: ['sentAt', 'subject'],
      defaultSort: 'sentAt,desc',
    },
  );
  protected readonly columns = ['sentAt', 'subject', 'tags', 'read', 'status'];
  protected readonly statusOptions = translatedOptions(
    this.transloco,
    STATUSES,
    'dispatches.statuses.',
  );
  protected readonly tagOptions = computed(() =>
    this.selectionLists.entries('DISPATCH_TAG').map((tag) => ({ value: tag, label: tag })),
  );
  protected readonly pageSizeOptions = PAGE_SIZE_OPTIONS;
  protected readonly formatInstant = formatInstant;
  protected readonly trackById = (_: number, item: { id: number }) => item.id;

  protected async create(): Promise<void> {
    const sent = await firstValueFrom(
      this.dialog
        .open<DispatchDialog, DispatchDialogData, DispatchDetailsResponse>(DispatchDialog, {
          data: {},
          ...dialogSize('m'),
        })
        .afterClosed(),
    );
    if (sent) {
      this.list.reload();
    }
  }

  protected async open(dispatch: DispatchResponse): Promise<void> {
    await firstValueFrom(
      this.dialog
        .open(DispatchDetailDialog, { data: dispatch.id, ...dialogSize('l') })
        .afterClosed(),
    );
    this.list.reload();
  }
}
