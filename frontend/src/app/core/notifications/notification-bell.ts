import { ChangeDetectionStrategy, Component, inject, input, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatMenuModule } from '@angular/material/menu';
import { MatTooltipModule } from '@angular/material/tooltip';
import { Router, RouterLink } from '@angular/router';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import { Api } from '../../api/api';
import type { NotificationResponse } from '../../api/models/notification-response';
import { listNotifications } from '../../api/fn/notifications/list-notifications';
import { listPortalNotifications } from '../../api/fn/portal/list-portal-notifications';
import { markAllNotificationsRead } from '../../api/fn/notifications/mark-all-notifications-read';
import { markAllPortalNotificationsRead } from '../../api/fn/portal/mark-all-portal-notifications-read';
import { markNotificationRead } from '../../api/fn/notifications/mark-notification-read';
import { markPortalNotificationRead } from '../../api/fn/portal/mark-portal-notification-read';
import { formatDateTime } from '../format';
import { badgeLabel } from '../../pages/tasks/task-badge.service';
import { NotificationBellService } from './notification-bell.service';
import { NOTIFICATION_ICONS, notificationLink } from './notification-kinds';
import { EmptyState } from '../layout/empty-state';

const LATEST = 8;

/**
 * The bell in the header (requirement 143, decision 384): the number of unread notifications; the panel lists the
 * latest, a click opens the record and marks it read.
 */
@Component({
  selector: 'ot-notification-bell',
  imports: [
    EmptyState,
    MatButtonModule,
    MatIconModule,
    MatMenuModule,
    MatTooltipModule,
    RouterLink,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      <button
        matIconButton
        type="button"
        class="bell"
        data-testid="notification-bell"
        [matMenuTriggerFor]="panel"
        (menuOpened)="load()"
        [attr.aria-label]="
          bell.unread()
            ? t('notifications.bellUnread', { count: bell.unread() })
            : t('notifications.bell')
        "
        [matTooltip]="t('notifications.bell')"
      >
        <mat-icon>{{ bell.unread() ? 'notifications_active' : 'notifications' }}</mat-icon>
        @if (bell.unread()) {
          <span class="count" data-testid="notification-count" aria-hidden="true">{{
            label(bell.unread())
          }}</span>
        }
      </button>
      <mat-menu #panel="matMenu" xPosition="before" class="ot-notification-panel">
        <div class="head" role="presentation">{{ t('notifications.title') }}</div>
        @for (n of latest(); track n.id) {
          <button
            mat-menu-item
            type="button"
            class="item"
            [class.unread]="!n.readAt"
            [attr.data-testid]="'notification-' + n.id"
            (click)="open(n)"
          >
            <mat-icon>{{ icons[n.kind] }}</mat-icon>
            <span class="text">
              <span class="line">{{ t('notifications.kinds.' + n.kind, n.params) }}</span>
              <span class="time">{{ time(n.createdAt) }}</span>
            </span>
          </button>
        } @empty {
          <ot-empty-state [text]="t('notifications.empty')" />
        }
        @if (bell.unread()) {
          <button
            mat-menu-item
            type="button"
            data-testid="notification-read-all"
            (click)="$event.stopPropagation(); readAll()"
          >
            <mat-icon>done_all</mat-icon>{{ t('notifications.readAll') }}
          </button>
        }
        @if (!portal()) {
          <a mat-menu-item routerLink="/notifications" data-testid="notification-all">
            <mat-icon>list</mat-icon>{{ t('notifications.showAll') }}
          </a>
        }
      </mat-menu>
    </ng-container>
  `,
  styles: `
    .bell {
      position: relative;
    }
    /* The number lies in front of the bell (decision 508): above the icon and its state layer, with a ring in the
       colour of the header so it stands out from the bell. */
    .count {
      position: absolute;
      z-index: 1;
      top: 2px;
      right: 0;
      box-shadow: 0 0 0 2px var(--mat-toolbar-container-background-color, var(--mat-sys-surface));
      pointer-events: none;
      min-width: 18px;
      height: 18px;
      padding: 0 var(--ot-space-1);
      border-radius: 9px;
      background: var(--mat-sys-error);
      color: var(--mat-sys-on-error);
      font: var(--mat-sys-label-small);
      line-height: 18px;
      text-align: center;
      box-sizing: border-box;
    }
  `,
})
export class NotificationBell {
  /** The bell of the portal (requirement 145): the portal user's notifications. */
  readonly portal = input(false);
  protected readonly bell = inject(NotificationBellService);
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly transloco = inject(TranslocoService);
  protected readonly icons = NOTIFICATION_ICONS;
  protected readonly latest = signal<readonly NotificationResponse[]>([]);
  protected readonly label = badgeLabel;

  async load(): Promise<void> {
    const page = await this.api.invoke(
      this.portal() ? listPortalNotifications : listNotifications,
      {
        page: 0,
        size: LATEST,
      },
    );
    this.latest.set(page.items);
  }

  protected async open(n: NotificationResponse): Promise<void> {
    if (!n.readAt) {
      await this.api.invoke(this.portal() ? markPortalNotificationRead : markNotificationRead, {
        id: n.id,
      });
      this.bell.refresh();
    }
    void this.router.navigateByUrl(notificationLink(n));
  }

  protected async readAll(): Promise<void> {
    await this.api.invoke(
      this.portal() ? markAllPortalNotificationsRead : markAllNotificationsRead,
    );
    this.bell.refresh();
    await this.load();
  }

  protected time(value: string): string {
    return formatDateTime(value, this.transloco.getActiveLang());
  }
}
