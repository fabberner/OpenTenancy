import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { MatIconModule } from '@angular/material/icon';
import { NavigationEnd, Router, RouterLink, RouterLinkActive } from '@angular/router';
import { filter, map } from 'rxjs';
import { TranslocoDirective } from '@jsverse/transloco';

import { CurrentUserService } from '../../core/auth/current-user.service';

/** The four areas of accounting (requirement 193, decision 565). */
type AccountingGroup = 'income' | 'expenses' | 'statements' | 'tax';

const GROUPS: readonly { readonly key: AccountingGroup; readonly icon: string }[] = [
  { key: 'income', icon: 'savings' },
  { key: 'expenses', icon: 'receipt_long' },
  { key: 'statements', icon: 'request_quote' },
  { key: 'tax', icon: 'calculate' },
];

interface AccountingTab {
  readonly group: AccountingGroup;
  readonly link: string;
  readonly label: string;
  readonly icon: string;
  readonly testId: string;
  /** Only the exact address (the payments, whose address is the start of all others). */
  readonly exact?: boolean;
}

/**
 * The areas of accounting as one tab bar (requirement 134), shown at the top of each of their pages instead of a row of
 * links on the payments page. The addresses stay; the bar scrolls on phones. Tabs the user may not use are left out.
 */
@Component({
  selector: 'ot-accounting-tabs',
  imports: [MatIconModule, RouterLink, RouterLinkActive, TranslocoDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      <!-- Requirement 193 (decision 565): four areas as tabs, their pages as segments below. -->
      <nav class="bar" [attr.aria-label]="t('nav.accounting')" data-testid="accounting-tabs">
        @for (group of groups(); track group.key) {
          <a
            class="tab"
            [class.active]="group.key === activeGroup()"
            [attr.aria-current]="group.key === activeGroup() ? 'page' : null"
            [routerLink]="group.link"
            [attr.data-testid]="'accounting-group-' + group.key"
          >
            <mat-icon aria-hidden="true">{{ group.icon }}</mat-icon>{{
              t('accounting.groups.' + group.key)
            }}
          </a>
        }
      </nav>
      <nav class="ot-segments" [attr.aria-label]="t('accounting.groups.' + activeGroup())">
        @for (tab of activeTabs(); track tab.link) {
          <a
            class="ot-segment"
            [routerLink]="tab.link"
            routerLinkActive="active"
            #active="routerLinkActive"
            ariaCurrentWhenActive="page"
            [routerLinkActiveOptions]="{ exact: tab.exact ?? false }"
            [attr.data-testid]="tab.testId"
          >
            <mat-icon aria-hidden="true">{{ active.isActive ? 'check' : tab.icon }}</mat-icon>{{
              t(tab.label)
            }}
          </a>
        }
      </nav>
    </ng-container>
  `,
  styles: `
    @use 'breakpoints' as bp;
    :host {
      display: block;
      margin-bottom: var(--ot-space-2);
    }
    /* Links in the look of tabs; they scroll sideways on phones. */
    .bar {
      display: flex;
      flex-wrap: wrap;
      border-bottom: 1px solid var(--mat-sys-outline-variant);
    }
    .ot-segments {
      margin-block: var(--ot-space-3);
    }
    .tab {
      display: inline-flex;
      align-items: center;
      gap: var(--ot-space-2);
      min-height: 48px;
      padding: 0 var(--ot-space-4);
      border-bottom: 3px solid transparent;
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-title-small);
      text-decoration: none;
      white-space: nowrap;
    }
    .tab:hover {
      background: var(--mat-sys-surface-container-high);
    }
    .tab:focus-visible {
      outline: 2px solid var(--mat-sys-primary);
      outline-offset: -2px;
    }
    .tab.active {
      color: var(--mat-sys-primary);
      border-bottom-color: var(--mat-sys-primary);
    }
    .tab mat-icon {
      font-size: 20px;
      width: 20px;
      height: 20px;
    }
    @include bp.phone {
      .bar {
        flex-wrap: nowrap;
        overflow-x: auto;
      }
    }
  `,
})
export class AccountingTabs {
  private readonly currentUser = inject(CurrentUserService);
  private readonly router = inject(Router);
  private readonly url = toSignal(
    this.router.events.pipe(
      filter((event) => event instanceof NavigationEnd),
      map(() => this.router.url),
    ),
    { initialValue: this.router.url },
  );

  /** The order of the pages inside their area (decision 565). */
  private static readonly ORDER = [
    '/accounting',
    '/accounting/direct-debits',
    '/accounting/dunning',
    '/accounting/deposits',
    '/accounting/bills',
    '/accounting/loans',
    '/accounting/statements',
    '/accounting/owner-statements',
    '/accounting/owner-reports',
    '/accounting/tax-overview',
    '/accounting/datev',
  ];

  /** The area of the open page: the tab whose address is the longest start of the current one. */
  protected readonly activeGroup = computed<AccountingGroup>(() => {
    const path = this.url().split(/[?#]/)[0];
    const match = [...this.tabs()]
      .filter((tab) => path === tab.link || path.startsWith(tab.link + '/'))
      .sort((a, b) => b.link.length - a.link.length)[0];
    return match?.group ?? 'income';
  });

  protected readonly groups = computed(() =>
    GROUPS.map((group) => ({
      ...group,
      link: this.sorted().find((tab) => tab.group === group.key)?.link,
    })).filter((group) => group.link !== undefined),
  );

  protected readonly activeTabs = computed(() =>
    this.sorted().filter((tab) => tab.group === this.activeGroup()),
  );

  private readonly sorted = computed(() =>
    [...this.tabs()].sort(
      (a, b) => AccountingTabs.ORDER.indexOf(a.link) - AccountingTabs.ORDER.indexOf(b.link),
    ),
  );

  protected readonly tabs = computed<readonly AccountingTab[]>(() => [
    {
      group: 'income' as const,
      link: '/accounting',
      label: 'payments.title',
      icon: 'payments',
      testId: 'to-payments',
      exact: true,
    },
    {
      group: 'income' as const,
      link: '/accounting/dunning',
      label: 'dunning.title',
      icon: 'notification_important',
      testId: 'to-dunning',
    },
    {
      group: 'income' as const,
      link: '/accounting/direct-debits',
      label: 'directDebit.title',
      icon: 'account_balance',
      testId: 'to-direct-debits',
    },
    {
      group: 'expenses' as const,
      link: '/accounting/bills',
      label: 'bills.title',
      icon: 'receipt_long',
      testId: 'to-bills',
    },
    {
      group: 'statements' as const,
      link: '/accounting/statements',
      label: 'statements.title',
      icon: 'request_quote',
      testId: 'to-statements',
    },
    {
      group: 'statements' as const,
      link: '/accounting/owner-statements',
      label: 'ownerStatements.title',
      icon: 'summarize',
      testId: 'to-owner-statements',
    },
    ...(this.currentUser.canEditMasterData()
      ? [
          {
            group: 'statements' as const,
            link: '/accounting/owner-reports',
            label: 'ownerReports.title',
            icon: 'mark_email_read',
            testId: 'to-owner-reports',
          },
        ]
      : []),
    {
      group: 'income' as const,
      link: '/accounting/deposits',
      label: 'deposits.title',
      icon: 'savings',
      testId: 'to-deposits',
    },
    ...(this.currentUser.canReadFinances()
      ? [
          {
            group: 'expenses' as const,
            link: '/accounting/loans',
            label: 'loans.title',
            icon: 'account_balance_wallet',
            testId: 'to-loans',
          },
          {
            group: 'tax' as const,
            link: '/accounting/tax-overview',
            label: 'taxOverview.title',
            icon: 'calculate',
            testId: 'to-tax-overview',
          },
        ]
      : []),
    ...(this.currentUser.canExportDatev()
      ? [
          {
            group: 'tax' as const,
            link: '/accounting/datev',
            label: 'datev.title',
            icon: 'file_export',
            testId: 'to-datev',
          },
        ]
      : []),
  ]);
}
