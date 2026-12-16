import { DestroyRef, Injectable, inject, resource, signal } from '@angular/core';
import { DOCUMENT } from '@angular/common';

import { Api } from '../../api/api';
import { countUnreadNotifications } from '../../api/fn/notifications/count-unread-notifications';
import { countUnreadPortalNotifications } from '../../api/fn/portal/count-unread-portal-notifications';
import { SessionService } from '../auth/session.service';

/** How often the bell asks for new notifications while the tab is visible (requirement 143). */
export const BELL_POLL_MS = 60_000;

/** The number of unread notifications for the bell of staff or portal; polls while the tab is visible. */
@Injectable({ providedIn: 'root' })
export class NotificationBellService {
  private readonly api = inject(Api);
  private readonly session = inject(SessionService);
  private readonly document = inject(DOCUMENT);
  private readonly tick = signal(0);

  private readonly count = resource({
    params: () => {
      const kind = this.session.kind();
      return kind === 'staff' || kind === 'portal' ? { kind, tick: this.tick() } : undefined;
    },
    // Requirement 145: the portal bell counts the portal user's notifications.
    loader: ({ params }) =>
      this.api.invoke(
        params.kind === 'portal' ? countUnreadPortalNotifications : countUnreadNotifications,
      ),
  });

  /** Unread notifications; 0 while loading or on errors. */
  readonly unread = () => (this.count.hasValue() ? this.count.value().unread : 0);

  constructor() {
    const timer = setInterval(() => {
      if (this.document.visibilityState === 'visible') {
        this.refresh();
      }
    }, BELL_POLL_MS);
    const visible = () => {
      if (this.document.visibilityState === 'visible') {
        this.refresh();
      }
    };
    this.document.addEventListener('visibilitychange', visible);
    inject(DestroyRef).onDestroy(() => {
      clearInterval(timer);
      this.document.removeEventListener('visibilitychange', visible);
    });
  }

  refresh(): void {
    this.tick.update((t) => t + 1);
  }
}
