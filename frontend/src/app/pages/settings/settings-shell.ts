import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { MatIconModule } from '@angular/material/icon';
import { MatTabsModule } from '@angular/material/tabs';
import { NavigationEnd, Router, RouterLink, RouterOutlet } from '@angular/router';
import { TranslocoDirective } from '@jsverse/transloco';
import { filter, map } from 'rxjs';

import { CurrentUserService } from '../../core/auth/current-user.service';

/** A page of the settings with the paths that belong to it (its own and those of its detail pages). */
export interface SettingsPage {
  readonly path: string;
  readonly label: string;
  readonly testId: string;
  readonly prefixes?: readonly string[];
}

/** A tab of the settings (requirement 109, decision 329): one or more pages of a group. */
export interface SettingsTab {
  readonly key: string;
  readonly icon: string;
  readonly label: string;
  readonly pages: readonly SettingsPage[];
}

/** The tabs a user sees: a tab without a visible page is left out. */
export function settingsTabs(can: {
  administerUsers: boolean;
  seeInstallationStatus: boolean;
  readAuditLog: boolean;
  /** Metering services (requirement 183): ADMIN and MANAGER. */
  editMasterData?: boolean;
}): SettingsTab[] {
  const tabs: SettingsTab[] = [
    {
      key: 'organization',
      icon: 'domain',
      label: 'settings.tabs.organization',
      pages: [
        { path: '/settings', label: 'settings.tabs.organization', testId: 'organization' },
        ...(can.editMasterData
          ? [{ path: '/settings/metering', label: 'metering.title', testId: 'metering' }]
          : []),
      ],
    },
    {
      key: 'users',
      icon: 'group',
      label: 'settings.tabs.users',
      pages: can.administerUsers
        ? [{ path: '/settings/users', label: 'settings.tabs.users', testId: 'users' }]
        : [],
    },
    {
      key: 'templates',
      icon: 'description',
      label: 'settings.tabs.templates',
      pages: [
        {
          path: '/settings/letter-layout',
          label: 'templates.layout.title',
          testId: 'letter-layout',
        },
        {
          path: '/settings/templates',
          label: 'templates.documents.title',
          testId: 'document-templates',
        },
        {
          path: '/settings/process-templates',
          label: 'processes.templates.title',
          testId: 'process-templates',
        },
        {
          path: '/settings/checklists',
          label: 'checklists.title',
          testId: 'checklists',
        },
      ],
    },
    {
      key: 'lists',
      icon: 'list',
      label: 'settings.tabs.lists',
      pages: [
        {
          path: '/settings/selection-lists',
          label: 'selectionLists.title',
          testId: 'selection-lists',
        },
        {
          path: '/settings/cost-types',
          label: 'settings.organization.costTypesLink',
          testId: 'cost-types',
        },
      ],
    },
    {
      key: 'operation',
      icon: 'dns',
      label: 'settings.tabs.operation',
      pages: [
        ...(can.seeInstallationStatus
          ? [{ path: '/settings/backup', label: 'backup.title', testId: 'backup' }]
          : []),
        ...(can.readAuditLog
          ? [{ path: '/settings/audit-log', label: 'audit.title', testId: 'audit-log' }]
          : []),
      ],
    },
  ];
  return tabs.filter((tab) => tab.pages.length > 0);
}

/** The page an address belongs to: the longest matching path (/settings/templates/X belongs to the templates). */
export function pageOf(tabs: readonly SettingsTab[], url: string): SettingsPage | undefined {
  const path = url.split(/[?#]/)[0].replace(/\/$/, '');
  const pages = tabs.flatMap((tab) => tab.pages);
  return pages
    .filter(
      (page) =>
        path === page.path || (page.path !== '/settings' && path.startsWith(page.path + '/')),
    )
    .sort((a, b) => b.path.length - a.path.length)[0];
}

/**
 * The settings as tabs (requirement 109): Organization, Users & access, Templates, Lists and Operation, each with its
 * own address; a tab with several pages shows them as a second row. The pages keep their addresses, so links in help,
 * emails and bookmarks keep working.
 */
@Component({
  selector: 'ot-settings-shell',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [MatIconModule, MatTabsModule, RouterLink, RouterOutlet, TranslocoDirective],
  styles: `
    .title {
      display: flex;
      align-items: center;
      gap: var(--ot-space-1);
    }
    .area {
      font: var(--mat-sys-title-medium);
      color: var(--mat-sys-on-surface-variant);
    }
    nav.tabs {
      margin-top: var(--ot-space-2);
    }
    nav.pages {
      margin-block: var(--ot-space-3) var(--ot-space-2);
    }
    .content {
      padding-top: var(--ot-space-4);
    }
  `,
  template: `
    <ng-container *transloco="let t">
      <nav
        mat-tab-nav-bar
        class="tabs"
        [tabPanel]="panel"
        mat-stretch-tabs="false"
        [attr.aria-label]="t('settings.title')"
        data-testid="settings-tabs"
      >
        @for (tab of tabs(); track tab.key) {
          <a
            mat-tab-link
            [routerLink]="tab.pages[0].path"
            [active]="activeTab()?.key === tab.key"
            [attr.data-testid]="'settings-tab-' + tab.key"
          >
            <mat-icon class="ot-tab-icon">{{ tab.icon }}</mat-icon>
            {{ t(tab.label) }}
          </a>
        }
      </nav>
      @if (activeTab(); as tab) {
        @if (tab.pages.length > 1) {
          <!-- Requirement 193: the pages of a group as segments instead of a second tab bar. -->
          <nav
            class="ot-segments pages"
            [attr.aria-label]="t(tab.label)"
            data-testid="settings-pages"
          >
            @for (page of tab.pages; track page.path) {
              <a
                class="ot-segment"
                [class.active]="activePage()?.path === page.path"
                [attr.aria-current]="activePage()?.path === page.path ? 'page' : null"
                [routerLink]="page.path"
                [attr.data-testid]="'settings-page-' + page.testId"
              >
                @if (activePage()?.path === page.path) {
                  <mat-icon aria-hidden="true">check</mat-icon>
                }
                {{ t(page.label) }}
              </a>
            }
          </nav>
        }
      }
      <mat-tab-nav-panel #panel class="content">
        <router-outlet />
      </mat-tab-nav-panel>
    </ng-container>
  `,
})
export class SettingsShell {
  private readonly router = inject(Router);
  private readonly currentUser = inject(CurrentUserService);

  private readonly url = toSignal(
    this.router.events.pipe(
      filter((event) => event instanceof NavigationEnd),
      map((event) => event.urlAfterRedirects),
    ),
    { initialValue: this.router.url },
  );

  protected readonly tabs = computed(() =>
    settingsTabs({
      administerUsers: this.currentUser.canAdministerUsers(),
      seeInstallationStatus: this.currentUser.canSeeInstallationStatus(),
      readAuditLog: this.currentUser.canReadAuditLog(),
      editMasterData: this.currentUser.canEditMasterData(),
    }),
  );
  protected readonly activePage = computed(() => pageOf(this.tabs(), this.url()));
  protected readonly activeTab = computed(() => {
    const page = this.activePage();
    return this.tabs().find((tab) => tab.pages.some((p) => p === page)) ?? this.tabs()[0];
  });
}
