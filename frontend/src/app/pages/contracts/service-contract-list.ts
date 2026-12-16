import { ChangeDetectionStrategy, Component, computed, inject, input } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatPaginatorModule } from '@angular/material/paginator';
import { MatSortModule } from '@angular/material/sort';
import { MatTableModule } from '@angular/material/table';
import { Router, RouterLink } from '@angular/router';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { RowLink } from '../../core/list/row-link.directive';
import { firstValueFrom } from 'rxjs';

import { Api } from '../../api/api';
import { listServiceContracts } from '../../api/fn/service-contracts/list-service-contracts';
import type { ServiceContractResponse } from '../../api/models/service-contract-response';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { formatDate, formatMoney } from '../../core/format';
import { optionalId, translatedOptions } from '../../core/list/filter-options';
import { FilterOption, LIST_TOOLBAR } from '../../core/list/list-toolbar';
import { ServiceProviderOptions } from '../../core/list/service-provider-options';
import { SelectionLists } from '../../core/contacts/selection-lists.service';
import { PAGE_SIZE_OPTIONS, PagedList, single } from '../../core/list/paged-list';
import { PropertyOptions } from '../../core/list/property-options';
import { PhoneCards } from '../../core/layout/phone-cards';
import { today } from '../tasks/tasks';
import { ServiceContractDialog, ServiceContractDialogData } from './service-contract-dialog';
import { CONTRACT_STATUSES, ContractStatus, noticeSoon, statusIcon } from './service-contracts';
import { PaginatorVisibility } from '../../core/list/paginator-visibility';
import { dialogSize } from '../../core/dialog/dialog-size';
import { SectionHeader } from '../../core/layout/section-header';

/**
 * Service contracts of all properties or of one (requirement 174): on the page Operations › Contracts and in the
 * property tab "Contracts".
 */
@Component({
  selector: 'ot-service-contract-list',
  imports: [
    SectionHeader,
    PaginatorVisibility,
    LIST_TOOLBAR,
    MatButtonModule,
    MatIconModule,
    MatPaginatorModule,
    MatSortModule,
    MatTableModule,
    PhoneCards,
    RouterLink,
    RowLink,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrls: ['../properties/property-list-page.scss', '../accounting/payments-page.scss'],
  template: `
    <ng-container *transloco="let t; currentLang as lang">
      <ot-section-header>
        @if (propertyId()) {
          <h2>{{ t('serviceContracts.title') }}</h2>
        }
        <span class="spacer"></span>
        @if (currentUser.canEditMasterData()) {
          <button matButton="filled" type="button" (click)="create()" data-testid="contract-create">
            <mat-icon>add</mat-icon>
            {{ t('serviceContracts.create') }}
          </button>
        }
      </ot-section-header>
      <ot-list-toolbar
        [list]="contracts"
        [searchLabel]="t('serviceContracts.search')"
        searchTestId="contract-search"
      >
        <ot-filter-chip
          [list]="contracts"
          name="status"
          [label]="t('serviceContracts.fields.status')"
          [options]="statusOptions()"
          testId="contract-status-filter"
        />
        @if (!propertyId()) {
          <ot-filter-chip
            [list]="contracts"
            name="propertyId"
            [label]="t('serviceContracts.fields.property')"
            [options]="propertyOptions.options()"
            testId="contract-property-filter"
          />
        }
        <!-- Requirement 221: also on the property tab, a property can have several providers. -->
        <ot-filter-chip
          [list]="contracts"
          name="contactId"
          [label]="t('serviceContracts.filters.provider')"
          [options]="providerOptions.options()"
          testId="contract-provider-filter"
        />
        <ot-filter-chip
          [list]="contracts"
          name="trade"
          [label]="t('serviceContracts.filters.trade')"
          [options]="tradeOptions()"
          testId="contract-trade-filter"
        />
      </ot-list-toolbar>
      <table
        mat-table
        otPhoneCards="subject"
        [phoneHidden]="['amount']"
        matSort
        [matSortActive]="contracts.sortActive()"
        [matSortDirection]="contracts.sortDirection()"
        (matSortChange)="contracts.onSort($event)"
        class="table"
        [dataSource]="contracts.items()"
        [trackBy]="trackById"
        data-testid="contracts"
      >
        <ng-container matColumnDef="subject">
          <th mat-header-cell *matHeaderCellDef mat-sort-header>
            {{ t('serviceContracts.fields.subject') }}
          </th>
          <td mat-cell *matCellDef="let c">
            <a
              [routerLink]="['/service-contracts', c.id]"
              [attr.data-testid]="'contract-link-' + c.id"
            >
              {{ c.subject }}
            </a>
            <div class="hint">
              @if (!propertyId()) {
                {{ c.propertyName }} ·
              }
              {{ c.trade ?? '' }}
            </div>
          </td>
        </ng-container>
        <ng-container matColumnDef="provider">
          <th mat-header-cell *matHeaderCellDef mat-sort-header>
            {{ t('serviceContracts.fields.provider') }}
          </th>
          <td mat-cell *matCellDef="let c">{{ c.contactName }}</td>
        </ng-container>
        <ng-container matColumnDef="amount">
          <th mat-header-cell *matHeaderCellDef class="number">
            {{ t('serviceContracts.fields.amount') }}
          </th>
          <td mat-cell *matCellDef="let c" class="number">
            @if (c.currentAmount; as a) {
              {{ formatMoney(a.amount, lang) }}
              <div class="hint">{{ t('serviceContracts.periods.' + a.period) }}</div>
            } @else {
              –
            }
          </td>
        </ng-container>
        <ng-container matColumnDef="status">
          <th mat-header-cell *matHeaderCellDef>{{ t('serviceContracts.fields.status') }}</th>
          <td mat-cell *matCellDef="let c" [attr.data-testid]="'contract-status-' + c.id">
            <mat-icon inline>{{ statusIcon(c.status) }}</mat-icon>
            {{ t('serviceContracts.statuses.' + c.status) }}
            @if (c.status !== 'RUNNING' && c.endWithoutNotice) {
              <div class="hint">
                {{ t('serviceContracts.endsOn', { date: formatDate(c.endWithoutNotice, lang) }) }}
              </div>
            }
          </td>
        </ng-container>
        <ng-container matColumnDef="lastNoticeDay">
          <th mat-header-cell *matHeaderCellDef>
            {{ t('serviceContracts.fields.lastNoticeDay') }}
          </th>
          <td
            mat-cell
            *matCellDef="let c"
            [class.soon]="noticeSoon(c, todayDate)"
            [attr.data-testid]="'contract-notice-' + c.id"
          >
            @if (c.lastNoticeDay) {
              @if (noticeSoon(c, todayDate)) {
                <mat-icon inline>schedule</mat-icon>
              }
              {{ formatDate(c.lastNoticeDay, lang) }}
              <div class="hint">
                {{ t('serviceContracts.forEnd', { date: formatDate(c.nextEnd, lang) }) }}
              </div>
            } @else if (c.nextEnd) {
              {{ t('serviceContracts.anyDay') }}
            } @else {
              –
            }
          </td>
        </ng-container>
        <tr mat-header-row *matHeaderRowDef="columns"></tr>
        <tr
          mat-row
          otRowLink
          *matRowDef="let c; columns: columns"
          [attr.data-testid]="'contract-' + c.id"
        ></tr>
        <tr class="mat-row" *matNoDataRow>
          <td class="mat-cell empty" [attr.colspan]="columns.length">
            {{ t('serviceContracts.empty') }}
          </td>
        </tr>
      </table>
      <mat-paginator
        [length]="contracts.totalItems()"
        [pageIndex]="contracts.pageIndex()"
        [pageSize]="contracts.pageSize()"
        [pageSizeOptions]="pageSizeOptions"
        (page)="contracts.onPage($event)"
      />
    </ng-container>
  `,
  styles: `
    .spacer {
      flex: 1;
    }
    .soon {
      font-weight: 500;
    }
  `,
})
export class ServiceContractList {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly router = inject(Router);
  private readonly transloco = inject(TranslocoService);
  protected readonly currentUser = inject(CurrentUserService);
  protected readonly propertyOptions = inject(PropertyOptions);
  protected readonly providerOptions = inject(ServiceProviderOptions);
  private readonly selectionLists = inject(SelectionLists);
  /** The trades of the settings, shown as entered (as in the contact dialog). */
  protected readonly tradeOptions = computed<readonly FilterOption[]>(() =>
    this.selectionLists.entries('TRADE').map((trade) => ({ value: trade, label: trade })),
  );

  /** Only the contracts of this property; empty for all. */
  readonly propertyId = input<number>();

  protected readonly contracts = new PagedList<ServiceContractResponse, { propertyId?: number }>(
    ({ filters, propertyId, ...query }) =>
      this.api.invoke(listServiceContracts, {
        ...query,
        status: single(filters?.['status']) as ContractStatus | undefined,
        propertyId: propertyId ?? optionalId(single(filters?.['propertyId'])),
        contactId: optionalId(single(filters?.['contactId'])),
        trade: single(filters?.['trade']),
      }),
    () => ({ propertyId: this.propertyId() }),
    {
      filters: ['status', 'propertyId', 'contactId', 'trade'],
      allowed: { status: CONTRACT_STATUSES },
      defaults: { status: ['RUNNING'] },
      sortable: ['subject', 'provider', 'property', 'startDate'],
    },
  );
  protected readonly statusOptions = translatedOptions(
    this.transloco,
    CONTRACT_STATUSES,
    'serviceContracts.statuses.',
  );
  protected readonly columns = ['subject', 'provider', 'amount', 'status', 'lastNoticeDay'];
  protected readonly pageSizeOptions = PAGE_SIZE_OPTIONS;
  protected readonly formatDate = formatDate;
  protected readonly formatMoney = formatMoney;
  protected readonly statusIcon = statusIcon;
  protected readonly noticeSoon = noticeSoon;
  protected readonly todayDate = today();
  protected readonly trackById = (_: number, c: ServiceContractResponse) => c.id;

  protected async create(): Promise<void> {
    const result = await firstValueFrom(
      this.dialog
        .open<ServiceContractDialog, ServiceContractDialogData, ServiceContractResponse>(
          ServiceContractDialog,
          { data: { propertyId: this.propertyId() }, ...dialogSize('m') },
        )
        .afterClosed(),
    );
    if (result) {
      void this.router.navigate(['/service-contracts', result.id]);
    }
  }
}
