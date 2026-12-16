import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatPaginatorModule } from '@angular/material/paginator';
import { Router } from '@angular/router';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import {
  Api,
  NotificationResponse,
  listNotifications,
  markAllNotificationsRead,
  markNotificationRead,
} from '../../api';
import { formatDateTime } from '../../core/format';
import { EmptyState } from '../../core/layout/empty-state';
import { translatedOptions } from '../../core/list/filter-options';
import { LIST_TOOLBAR } from '../../core/list/list-toolbar';
import { PAGE_SIZE_OPTIONS, PagedList, single } from '../../core/list/paged-list';
import { NotificationBellService } from '../../core/notifications/notification-bell.service';
import {
  NOTIFICATION_ICONS,
  NOTIFICATION_KINDS,
  availableKinds,
  NotificationKind,
  notificationLink,
} from '../../core/notifications/notification-kinds';
import { PaperlessStatus } from '../paperless/paperless-status';
import { HelpLink } from '../../help/help-link';
import { NotificationPreferences } from './notification-preferences';
import { PaginatorVisibility } from '../../core/list/paginator-visibility';
import { PageHeader } from '../../core/layout/page-header';

const SHOW = ['UNREAD'] as const;

/** All own notifications with the filters unread and kind (requirement 143). */
@Component({
  selector: 'ot-notifications-page',
  imports: [
    PageHeader,
    PaginatorVisibility,
    EmptyState,
    HelpLink,
    LIST_TOOLBAR,
    MatButtonModule,
    MatIconModule,
    MatPaginatorModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      <ot-page-header>
        <div class="ot-title">
          <h1>{{ t('notifications.title') }}</h1>
          <ot-help-link chapter="notifications" anchor="bell" />
        </div>
        <ng-container ngProjectAs="[pageHeaderActions]">
          <div class="actions">
            <button
              matButton
              type="button"
              data-testid="notification-settings"
              (click)="settings()"
            >
              <mat-icon>tune</mat-icon>{{ t('notifications.preferences.action') }}
            </button>
            <button
              matButton
              type="button"
              data-testid="notifications-read-all"
              (click)="readAll()"
            >
              <mat-icon>done_all</mat-icon>{{ t('notifications.readAll') }}
            </button>
          </div>
        </ng-container>
      </ot-page-header>
      <ot-list-toolbar [list]="list">
        <ot-filter-chip
          [list]="list"
          name="show"
          [label]="t('notifications.show')"
          [options]="showOptions()"
          testId="notifications-show"
        />
        <ot-filter-chip
          [list]="list"
          name="kind"
          [label]="t('notifications.kind')"
          [options]="kindOptions()"
          testId="notifications-kind"
        />
      </ot-list-toolbar>
      <ul class="notifications" data-testid="notifications">
        @for (n of list.items(); track n.id) {
          <li>
            <button
              type="button"
              class="row"
              [class.unread]="!n.readAt"
              [attr.data-testid]="'notifications-row-' + n.id"
              (click)="open(n)"
            >
              <mat-icon aria-hidden="true">{{ icons[n.kind] }}</mat-icon>
              <span class="line">{{ t('notifications.kinds.' + n.kind, n.params) }}</span>
              <span class="time">{{ time(n.createdAt) }}</span>
              @if (!n.readAt) {
                <span class="dot" [attr.aria-label]="t('notifications.unread')"></span>
              }
            </button>
          </li>
        }
      </ul>
      @if (!list.isLoading() && list.items().length === 0) {
        <ot-empty-state icon="notifications_off" [text]="t('notifications.empty')" />
      }
      <mat-paginator
        [length]="list.totalItems()"
        [pageIndex]="list.pageIndex()"
        [pageSize]="list.pageSize()"
        [pageSizeOptions]="pageSizes"
        (page)="list.onPage($event)"
      />
    </ng-container>
  `,
  styles: `
    .notifications {
      list-style: none;
      margin: 0 0 var(--ot-space-4);
      padding: 0;
      max-width: 52rem;
    }
    .row {
      display: flex;
      align-items: center;
      gap: var(--ot-space-3);
      width: 100%;
      min-height: 48px;
      padding: var(--ot-space-2) var(--ot-space-3);
      border: 0;
      border-bottom: 1px solid var(--mat-sys-outline-variant);
      background: transparent;
      color: inherit;
      font: var(--mat-sys-body-large);
      text-align: left;
      cursor: pointer;
    }
    .row:hover,
    .row:focus-visible {
      background: var(--mat-sys-surface-container-high);
    }
    .row mat-icon {
      color: var(--mat-sys-primary);
    }
    .row.unread .line {
      font-weight: 600;
    }
    .line {
      flex: 1;
    }
    .time {
      font: var(--mat-sys-body-small);
      color: var(--mat-sys-on-surface-variant);
    }
    .dot {
      width: 10px;
      height: 10px;
      border-radius: 50%;
      background: var(--mat-sys-primary);
    }
  `,
})
export class NotificationsPage {
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly transloco = inject(TranslocoService);
  private readonly bell = inject(NotificationBellService);
  private readonly preferences = inject(NotificationPreferences);
  protected readonly icons = NOTIFICATION_ICONS;
  protected readonly pageSizes = PAGE_SIZE_OPTIONS;
  protected readonly showOptions = translatedOptions(this.transloco, SHOW, 'notifications.shows.');
  private readonly paperless = inject(PaperlessStatus);
  protected readonly kindOptions = translatedOptions(
    this.transloco,
    () => availableKinds(this.paperless.connected()),
    'notifications.kindNames.',
  );

  protected readonly list = new PagedList<NotificationResponse>(
    ({ filters, page, size }) =>
      this.api.invoke(listNotifications, {
        page,
        size,
        unread: single(filters?.['show']) === 'UNREAD',
        kind: single(filters?.['kind']) as NotificationKind | undefined,
      }),
    undefined,
    {
      filters: ['show', 'kind'],
      url: true,
      allowed: { show: SHOW, kind: NOTIFICATION_KINDS },
    },
  );

  protected async open(n: NotificationResponse): Promise<void> {
    if (!n.readAt) {
      await this.api.invoke(markNotificationRead, { id: n.id });
      this.bell.refresh();
    }
    void this.router.navigateByUrl(notificationLink(n));
  }

  protected async readAll(): Promise<void> {
    await this.api.invoke(markAllNotificationsRead);
    this.bell.refresh();
    this.list.reload();
  }

  protected settings(): void {
    void this.preferences.edit('own');
  }

  protected time(value: string): string {
    return formatDateTime(value, this.transloco.getActiveLang());
  }
}
