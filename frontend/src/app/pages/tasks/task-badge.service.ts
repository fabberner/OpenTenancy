import { Injectable, inject, resource, signal } from '@angular/core';

import { Api } from '../../api/api';
import { countOpenRequests } from '../../api/fn/requests/count-open-requests';
import { countPaperlessInbox } from '../../api/fn/paperless/count-paperless-inbox';
import { getPortalDispatchSummary } from '../../api/fn/portal/get-portal-dispatch-summary';
import { getTaskSummary } from '../../api/fn/tasks/get-task-summary';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { SessionService } from '../../core/auth/session.service';
import { PaperlessStatus } from '../paperless/paperless-status';

/** Text of a count badge: the number, or "99+" above 99. */
export function badgeLabel(count: number): string {
  return count > 99 ? '99+' : String(count);
}

/** Number of my due tasks for the navigation (requirement 017); refreshed after changes and navigation. */
@Injectable({ providedIn: 'root' })
export class TaskBadgeService {
  private readonly api = inject(Api);
  private readonly session = inject(SessionService);
  private readonly currentUser = inject(CurrentUserService);
  private readonly paperless = inject(PaperlessStatus);
  private readonly tick = signal(0);
  /** Changes whenever tasks may have changed; task lists reload on it. */
  readonly changes = this.tick.asReadonly();

  private readonly summary = resource({
    // Only staff have tasks; portal users (ADR-019) would get 403.
    params: () => (this.session.kind() === 'staff' ? { tick: this.tick() } : undefined),
    loader: () => this.api.invoke(getTaskSummary),
  });

  /** Open requests from the portal (requirement 059), for the navigation. */
  private readonly requests = resource({
    params: () => (this.session.kind() === 'staff' ? { tick: this.tick() } : undefined),
    loader: () => this.api.invoke(countOpenRequests),
  });

  /** Documents waiting in the document inbox from Paperless-ngx (requirement 164). */
  private readonly paperlessInbox = resource({
    params: () =>
      this.session.kind() === 'staff' &&
      this.paperless.connected() &&
      this.currentUser.canUseDocumentInbox()
        ? { tick: this.tick() }
        : undefined,
    loader: () => this.api.invoke(countPaperlessInbox),
  });

  /** Documents in the Paperless inbox; 0 while loading, without a connection or on errors. */
  readonly documentInbox = () =>
    this.paperlessInbox.hasValue() ? (this.paperlessInbox.value()?.count ?? 0) : 0;

  readonly documentInboxLabel = () => badgeLabel(this.documentInbox());

  /** Unread documents sent to the portal user (requirement 092). */
  private readonly dispatches = resource({
    params: () => (this.session.kind() === 'portal' ? { tick: this.tick() } : undefined),
    loader: () => this.api.invoke(getPortalDispatchSummary),
  });

  /** Unread dispatches of the portal user; 0 while loading or on errors. */
  readonly unreadDispatches = () =>
    this.dispatches.hasValue() ? this.dispatches.value().unread : 0;

  readonly dispatchLabel = () => badgeLabel(this.unreadDispatches());

  /** Open requests; 0 while loading or on errors. */
  readonly openRequests = () => (this.requests.hasValue() ? this.requests.value().open : 0);

  readonly requestLabel = () => badgeLabel(this.openRequests());

  /** My open tasks due today or overdue; 0 while loading or on errors. */
  readonly dueForMe = () => (this.summary.hasValue() ? this.summary.value().dueForMe : 0);

  /** Text of the badge: the number, above 99 "99+" so that the badge keeps its size. */
  readonly label = () => badgeLabel(this.dueForMe());

  constructor() {
    void this.session.load();
  }

  refresh(): void {
    this.tick.update((n) => n + 1);
  }
}
