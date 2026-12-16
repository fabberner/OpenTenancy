import { Injectable, computed, inject, resource } from '@angular/core';

import { Api } from '../../api/api';
import { getPaperlessStatus } from '../../api/fn/paperless/get-paperless-status';
import { SessionService } from '../../core/auth/session.service';

/**
 * Whether the organization connected Paperless-ngx (requirement 163, decision 420): without a connection nothing of
 * Paperless is shown. Only staff ask; portal users never see Paperless.
 */
@Injectable({ providedIn: 'root' })
export class PaperlessStatus {
  private readonly api = inject(Api);
  private readonly session = inject(SessionService);
  private readonly status = resource({
    params: () => (this.session.kind() === 'staff' ? {} : undefined),
    loader: () => this.api.invoke(getPaperlessStatus),
  });

  /** True only when the organization has a connection; false while loading or on errors. */
  readonly connected = computed(
    () => this.status.hasValue() && this.status.value()?.connected === true,
  );

  /** The last successful fetch of the inbox and the problem of the last one (requirement 164). */
  readonly lastFetchAt = computed(() =>
    this.status.hasValue() ? (this.status.value()?.lastFetchAt ?? null) : null,
  );
  readonly lastProblem = computed(() =>
    this.status.hasValue() ? (this.status.value()?.lastProblem ?? null) : null,
  );

  /** The page of a document in Paperless-ngx; null without a connection. */
  readonly documentLink = (paperlessId: number): string | null => {
    const url = this.status.hasValue() ? this.status.value()?.webUrl : undefined;
    return url ? `${url}/documents/${paperlessId}/details` : null;
  };

  reload(): void {
    this.status.reload();
  }
}
