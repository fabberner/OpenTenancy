import { ChangeDetectionStrategy, Component, computed, inject, input, resource } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatMenuModule } from '@angular/material/menu';
import { MatTabsModule } from '@angular/material/tabs';
import { MatTooltipModule } from '@angular/material/tooltip';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { firstValueFrom, map } from 'rxjs';

import { Api, listContacts } from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { CHIP_STYLES } from '../../core/list/list-toolbar';
import { PropertyOptions } from '../../core/list/property-options';
import { HelpLink } from '../../help/help-link';
import { CostsReport } from './costs-report';
import { FinancesReport } from './finances-report';
import { LettingReport } from './letting-report';
import { MonthPeriod, ReportPeriodDialog } from './report-ui';
import {
  COMPARE_YEARS,
  QUICK_PERIODS,
  QuickPeriod,
  REPORT_TABS,
  ReportTab,
  filterFromQuery,
  isReportTab,
  monthLabel,
  quickPeriod,
} from './reports';
import { RentsReport } from './rents-report';
import { PageHeader } from '../../core/layout/page-header';

/**
 * Reports (requirement 068): four tabs with charts and tables, filtered by property, owner and period, optionally
 * compared with 1–3 earlier years (decision 609). The filter is kept in the URL; the tab "Finances" needs FINANCE_READ (decision 236).
 */
@Component({
  selector: 'ot-reports-page',
  imports: [
    PageHeader,
    RouterLink,
    MatButtonModule,
    MatIconModule,
    MatMenuModule,
    MatTabsModule,
    MatTooltipModule,
    TranslocoDirective,
    HelpLink,
    LettingReport,
    RentsReport,
    CostsReport,
    FinancesReport,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      <!-- Requirement 193: the reports as tabs above the title, with icons, like the other areas. -->
      <nav mat-tab-nav-bar [tabPanel]="panel" mat-stretch-tabs="false" class="report-tabs">
        @for (tab of tabs(); track tab) {
          <a
            mat-tab-link
            [routerLink]="['/reports', tab]"
            queryParamsHandling="preserve"
            [active]="activeTab() === tab"
            [attr.data-testid]="'report-tab-' + tab"
            ><mat-icon class="ot-tab-icon">{{ tabIcon(tab) }}</mat-icon>{{ t('reports.tabs.' + tab) }}</a
          >
        }
      </nav>
      <ot-page-header><div class="ot-title">
        <h1>{{ t('reports.title') }}</h1>
        <ot-help-link chapter="reports" [anchor]="activeTab()" />
      </div></ot-page-header>
      <div class="filters" data-testid="report-filters">
        <span class="chip" [class.active]="!!filter().propertyId">
          <button
            type="button"
            class="open"
            [matMenuTriggerFor]="propertyMenu"
            data-testid="report-property"
          >
            <span>{{ t('reports.property') }}: {{ propertyName() ?? t('reports.allProperties') }}</span>
            <mat-icon aria-hidden="true">arrow_drop_down</mat-icon>
          </button>
          @if (filter().propertyId) {
            <button
              type="button"
              class="remove"
              data-testid="report-property-remove"
              [attr.aria-label]="t('list.removeFilter', { filter: t('reports.property') })"
              (click)="apply({ propertyId: null })"
            >
              <mat-icon>close</mat-icon>
            </button>
          }
        </span>
        <mat-menu #propertyMenu="matMenu">
          <button mat-menu-item type="button" role="menuitemradio" [attr.aria-checked]="!filter().propertyId"
            data-testid="report-property-all" (click)="apply({ propertyId: null })">
            {{ t('reports.allProperties') }}
          </button>
          @for (p of properties.options(); track p.value) {
            <button mat-menu-item type="button" role="menuitemradio"
              [attr.aria-checked]="filter().propertyId === +p.value"
              [attr.data-testid]="'report-property-' + p.value" (click)="apply({ propertyId: +p.value })">
              {{ p.label }}
            </button>
          }
        </mat-menu>

        <span class="chip" [class.active]="!!filter().ownerId">
          <button type="button" class="open" [matMenuTriggerFor]="ownerMenu" data-testid="report-owner">
            <span>{{ t('reports.owner') }}: {{ ownerName() ?? t('reports.allOwners') }}</span>
            <mat-icon aria-hidden="true">arrow_drop_down</mat-icon>
          </button>
          @if (filter().ownerId) {
            <button
              type="button"
              class="remove"
              data-testid="report-owner-remove"
              [attr.aria-label]="t('list.removeFilter', { filter: t('reports.owner') })"
              (click)="apply({ ownerId: null })"
            >
              <mat-icon>close</mat-icon>
            </button>
          }
        </span>
        <mat-menu #ownerMenu="matMenu">
          <button mat-menu-item type="button" role="menuitemradio" [attr.aria-checked]="!filter().ownerId"
            data-testid="report-owner-all" (click)="apply({ ownerId: null })">
            {{ t('reports.allOwners') }}
          </button>
          @if (owners.hasValue()) {
            @for (o of owners.value().items; track o.id) {
              <button mat-menu-item type="button" role="menuitemradio" [attr.aria-checked]="filter().ownerId === o.id"
                [attr.data-testid]="'report-owner-' + o.id" (click)="apply({ ownerId: o.id })">
                {{ o.displayName }}
              </button>
            }
          }
        </mat-menu>

        <span class="chip" [class.active]="!!(filter().from || filter().to)">
          <button type="button" class="open" [matMenuTriggerFor]="periodMenu" data-testid="report-period">
            <mat-icon aria-hidden="true">calendar_month</mat-icon>
            <span>{{ periodLabel() }}</span>
            <mat-icon aria-hidden="true">arrow_drop_down</mat-icon>
          </button>
          @if (filter().from || filter().to) {
            <button
              type="button"
              class="remove"
              data-testid="report-period-reset"
              [attr.aria-label]="t('reports.defaultPeriod')"
              (click)="apply({ from: null, to: null })"
            >
              <mat-icon>close</mat-icon>
            </button>
          }
        </span>
        <mat-menu #periodMenu="matMenu">
          <button mat-menu-item type="button" data-testid="report-period-default" (click)="apply({ from: null, to: null })">
            {{ t('reports.defaultPeriod') }}
          </button>
          @for (quick of quickPeriods; track quick) {
            <button mat-menu-item type="button" [attr.data-testid]="'report-period-' + quick" (click)="choosePeriod(quick)">
              {{ t('reports.periods.' + quick) }}
            </button>
          }
          <button mat-menu-item type="button" data-testid="report-period-custom" (click)="customPeriod()">
            {{ t('reports.periods.custom') }}…
          </button>
        </mat-menu>

        <span class="chip" [class.active]="!!filter().compare">
          <button
            type="button"
            class="open"
            [matMenuTriggerFor]="compareMenu"
            [matTooltip]="t('reports.filter.compare.hint')"
            data-testid="report-compare"
          >
            <span>{{ t('reports.filter.compare.label') }}: {{
              t('reports.filter.compare.' + (filter().compare ? 'earlier' + filter().compare : 'none'))
            }}</span>
            <mat-icon aria-hidden="true">arrow_drop_down</mat-icon>
          </button>
          @if (filter().compare) {
            <button
              type="button"
              class="remove"
              data-testid="report-compare-remove"
              [attr.aria-label]="t('list.removeFilter', { filter: t('reports.filter.compare.label') })"
              (click)="apply({ compare: null })"
            >
              <mat-icon>close</mat-icon>
            </button>
          }
        </span>
        <mat-menu #compareMenu="matMenu">
          <p class="menu-hint" data-testid="report-compare-hint">{{ t('reports.filter.compare.hint') }}</p>
          <button mat-menu-item type="button" role="menuitemradio" [attr.aria-checked]="!filter().compare"
            data-testid="report-compare-none" (click)="apply({ compare: null })">
            {{ t('reports.filter.compare.none') }}
          </button>
          @for (years of compareYears; track years) {
            <button mat-menu-item type="button" role="menuitemradio" [attr.aria-checked]="filter().compare === years"
              [attr.data-testid]="'report-compare-' + years" (click)="apply({ compare: years })">
              {{ t('reports.filter.compare.earlier' + years) }}
            </button>
          }
        </mat-menu>
      </div>
      <mat-tab-nav-panel #panel class="panel">
        @switch (activeTab()) {
          @case ('letting') {
            <ot-letting-report [filter]="filter()" />
          }
          @case ('rents') {
            <ot-rents-report [filter]="filter()" />
          }
          @case ('costs') {
            <ot-costs-report [filter]="filter()" />
          }
          @case ('finances') {
            @if (currentUser.canReadFinances()) {
              <ot-finances-report [filter]="filter()" />
            }
          }
        }
      </mat-tab-nav-panel>
    </ng-container>
  `,
  styles: `
    .filters {
      display: flex;
      flex-wrap: wrap;
      gap: var(--ot-space-2) var(--ot-space-3);
      align-items: center;
      margin-bottom: var(--ot-space-2);
    }
    .chip .open mat-icon:first-child {
      width: 18px;
      height: 18px;
      font-size: 18px;
    }
    .menu-hint {
      margin: 0;
      padding: var(--ot-space-2) var(--ot-space-4);
      max-width: 28ch;
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
    }
    .panel {
      display: block;
      padding-top: var(--ot-space-5);
    }
  ` + CHIP_STYLES,
})
export class ReportsPage {
  private static readonly ICONS: Readonly<Record<string, string>> = {
    letting: 'home_work',
    rents: 'payments',
    costs: 'receipt_long',
    finances: 'account_balance',
  };

  protected tabIcon(tab: string): string {
    return ReportsPage.ICONS[tab] ?? 'monitoring';
  }

  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  protected readonly currentUser = inject(CurrentUserService);
  protected readonly properties = inject(PropertyOptions);

  /** The tab (route parameter). */
  readonly tab = input<string>();

  private readonly query = toSignal(
    this.route.queryParamMap.pipe(
      map((params) =>
        Object.fromEntries(params.keys.map((key) => [key, params.get(key) ?? undefined])),
      ),
    ),
    { initialValue: {} as Record<string, string | undefined> },
  );
  protected readonly filter = computed(() => filterFromQuery(this.query()));
  protected readonly tabs = computed<readonly ReportTab[]>(() =>
    REPORT_TABS.filter((t) => t !== 'finances' || this.currentUser.canReadFinances()),
  );
  protected readonly activeTab = computed<ReportTab>(() => {
    const tab = this.tab();
    return isReportTab(tab) && this.tabs().includes(tab) ? tab : 'letting';
  });

  protected readonly owners = resource({
    loader: () => this.api.invoke(listContacts, { types: ['OWNER'], size: 200, sort: 'name' }),
  });
  private readonly transloco = inject(TranslocoService);
  private readonly dialog = inject(MatDialog);
  protected readonly quickPeriods = QUICK_PERIODS;
  protected readonly compareYears = COMPARE_YEARS;

  protected readonly propertyName = computed(() => {
    const id = this.filter().propertyId;
    return id ? (this.properties.options().find((p) => +p.value === id)?.label ?? null) : null;
  });
  protected readonly ownerName = computed(() => {
    const id = this.filter().ownerId;
    return id && this.owners.hasValue()
      ? (this.owners.value().items?.find((o) => o.id === id)?.displayName ?? null)
      : null;
  });
  /** "Period: default" or the months of the period, e.g. "Jan. 25 – Dez. 25". */
  protected readonly periodLabel = computed(() => {
    const { from, to } = this.filter();
    const language = this.transloco.getActiveLang();
    const label = this.transloco.translate('reports.period');
    if (!from && !to) {
      return `${label}: ${this.transloco.translate('reports.defaultPeriodShort')}`;
    }
    const month = (value: string | null) => (value ? monthLabel(value, language) : '…');
    return `${label}: ${month(from)} – ${month(to)}`;
  });

  protected choosePeriod(quick: QuickPeriod): void {
    this.apply(quickPeriod(quick, new Date()));
  }

  protected async customPeriod(): Promise<void> {
    const { from, to } = this.filter();
    const period = await firstValueFrom(
      this.dialog
        .open<ReportPeriodDialog, MonthPeriod, MonthPeriod>(ReportPeriodDialog, {
          data: { from, to },
        })
        .afterClosed(),
    );
    if (period) {
      this.apply({ from: period.from, to: period.to });
    }
  }

  protected apply(
    change: Partial<Record<'propertyId' | 'ownerId' | 'from' | 'to' | 'compare', unknown>>,
  ): void {
    const queryParams: Record<string, unknown> = {};
    for (const [key, value] of Object.entries(change)) {
      queryParams[key] = value === null || value === undefined || value === '' ? null : value;
    }
    void this.router.navigate([], { relativeTo: this.route, queryParams, queryParamsHandling: 'merge' });
  }
}
