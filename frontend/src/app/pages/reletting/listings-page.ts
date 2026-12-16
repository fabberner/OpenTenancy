import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { MatIconModule } from '@angular/material/icon';
import { MatPaginatorModule } from '@angular/material/paginator';
import { MatTableModule } from '@angular/material/table';
import { RouterLink } from '@angular/router';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import { Api, ListingResponse, listListings } from '../../api';
import { formatDate, formatMoney } from '../../core/format';
import { translatedOptions } from '../../core/list/filter-options';
import { LIST_TOOLBAR } from '../../core/list/list-toolbar';
import { PAGE_SIZE_OPTIONS, PagedList, single } from '../../core/list/paged-list';
import { RowLink } from '../../core/list/row-link.directive';
import { HelpLink } from '../../help/help-link';
import { LISTING_STATUSES } from './reletting';
import { AreaTabs } from '../../core/layout/area-tabs';
import { PaginatorVisibility } from '../../core/list/paginator-visibility';
import { Status } from '../../core/status/status';
import { EmptyState } from '../../core/layout/empty-state';
import { PageHeader } from '../../core/layout/page-header';

/** Operations › Re-letting (requirement 180): the listings with their status and applicants. */
@Component({
  selector: 'ot-listings-page',
  imports: [
    PageHeader,
    EmptyState,
    Status,
    PaginatorVisibility,
    AreaTabs,
    HelpLink,
    LIST_TOOLBAR,
    MatIconModule,
    MatPaginatorModule,
    MatTableModule,
    RouterLink,
    RowLink,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrls: ['../properties/property-list-page.scss'],
  template: `
    <ng-container *transloco="let t">
      <!-- Decision 541: the pages of the menu entry as tabs. -->
      <ot-area-tabs area="leases" />
      <ot-page-header>
        <div class="ot-title">
          <h1>{{ t('reletting.title') }}</h1>
          <ot-help-link chapter="reletting" />
        </div>
      </ot-page-header>
      <p class="intro">{{ t('reletting.intro') }}</p>
      <ot-list-toolbar
        [list]="listings"
        [searchLabel]="t('reletting.search')"
        searchTestId="listing-search"
      >
        <ot-filter-chip
          [list]="listings"
          name="status"
          [label]="t('reletting.status')"
          [options]="statusOptions()"
          testId="listing-status-filter"
        />
      </ot-list-toolbar>
      @if (listings.items().length === 0) {
        <ot-empty-state [text]="t('reletting.empty')" data-testid="listings-empty" />
      } @else {
        <table mat-table class="table" [dataSource]="listings.items()" data-testid="listings">
          <ng-container matColumnDef="title">
            <th mat-header-cell *matHeaderCellDef>{{ t('reletting.fields.title') }}</th>
            <td mat-cell *matCellDef="let l">
              <a [routerLink]="['/listings', l.id]" [attr.data-testid]="'listing-link-' + l.id">{{
                l.data.title
              }}</a>
              <div class="hint">{{ l.propertyName }} · {{ l.unitName }}</div>
            </td>
          </ng-container>
          <ng-container matColumnDef="status">
            <th mat-header-cell *matHeaderCellDef>{{ t('reletting.status') }}</th>
            <td mat-cell *matCellDef="let l">
              <ot-status [value]="l.status" [hint]="t('reletting.statusHints.' + l.status)">{{
                t('reletting.statuses.' + l.status)
              }}</ot-status>
              @if (l.online) {
                <mat-icon class="online" [attr.aria-label]="t('reletting.publication.online')"
                  >public</mat-icon
                >
              }
            </td>
          </ng-container>
          <ng-container matColumnDef="available">
            <th mat-header-cell *matHeaderCellDef>{{ t('reletting.fields.availableFrom') }}</th>
            <td mat-cell *matCellDef="let l">{{ date(l.data.availableFrom) }}</td>
          </ng-container>
          <ng-container matColumnDef="rent">
            <th mat-header-cell *matHeaderCellDef>{{ t('reletting.fields.baseRent') }}</th>
            <td mat-cell *matCellDef="let l">{{ money(l.data.baseRent) }}</td>
          </ng-container>
          <ng-container matColumnDef="applicants">
            <th mat-header-cell *matHeaderCellDef>{{ t('reletting.applicants.title') }}</th>
            <td mat-cell *matCellDef="let l">
              {{ t('reletting.applicantCount', { open: l.openApplicants, all: l.applicants }) }}
            </td>
          </ng-container>
          <tr mat-header-row *matHeaderRowDef="columns"></tr>
          <tr mat-row *matRowDef="let l; columns: columns" otRowLink></tr>
        </table>
        <mat-paginator
          [length]="listings.totalItems()"
          [pageIndex]="listings.pageIndex()"
          [pageSize]="listings.pageSize()"
          [pageSizeOptions]="pageSizeOptions"
          (page)="listings.onPage($event)"
        />
      }
    </ng-container>
  `,
  styles: `
    .intro,
    .hint,
    .empty {
      color: var(--mat-sys-on-surface-variant);
    }
    .hint {
      font: var(--mat-sys-body-small);
    }
    .online {
      font-size: 18px;
      width: 18px;
      height: 18px;
      vertical-align: middle;
    }
  `,
})
export class ListingsPage {
  private readonly api = inject(Api);
  private readonly transloco = inject(TranslocoService);
  private readonly language = toSignal(this.transloco.langChanges$, {
    initialValue: this.transloco.getActiveLang(),
  });

  protected readonly listings = new PagedList<ListingResponse>(
    ({ filters, ...query }) =>
      this.api.invoke(listListings, {
        ...query,
        status: single(filters?.['status']) as ListingResponse['status'] | undefined,
      }),
    undefined,
    { filters: ['status'], allowed: { status: LISTING_STATUSES } },
  );
  protected readonly statusOptions = translatedOptions(
    this.transloco,
    LISTING_STATUSES,
    'reletting.statuses.',
  );
  protected readonly columns = ['title', 'status', 'available', 'rent', 'applicants'];
  protected readonly pageSizeOptions = PAGE_SIZE_OPTIONS;

  protected date(value: string): string {
    return formatDate(value, this.language());
  }

  protected money(value: number): string {
    return formatMoney(value, this.language());
  }
}
