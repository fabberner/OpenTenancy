import { ChangeDetectionStrategy, Component, computed, inject, resource } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { RouterLink } from '@angular/router';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import { Api, listPortalRequests } from '../../api';
import { formatInstantDate } from '../../core/format';
import { HelpLink } from '../../help/help-link';
import { SessionService } from '../../core/auth/session.service';
import { isOpen } from '../requests/requests';
import { Notice } from '../../core/layout/notice';
import { EmptyState } from '../../core/layout/empty-state';
import { PageHeader } from '../../core/layout/page-header';
import { Status } from '../../core/status/status';

/** The requests of the portal user, newest first (requirement 059). */
@Component({
  selector: 'ot-portal-requests-page',
  imports: [
    Status,
    PageHeader,
    EmptyState,
    Notice,
    HelpLink,
    MatButtonModule,
    MatIconModule,
    MatProgressBarModule,
    RouterLink,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      <ot-page-header>
        <div class="ot-title">
          <h1>{{ t('portal.requests.title') }}</h1>
          @if (helpChapter() === 'portal-owner') {
            <ot-help-link chapter="portal-owner" anchor="requests" />
          } @else {
            <ot-help-link chapter="portal-tenant" anchor="requests" />
          }
        </div>
        <ng-container ngProjectAs="[pageHeaderActions]">
          <a matButton="filled" routerLink="/portal/requests/new" data-testid="portal-request-new">
            <mat-icon>add</mat-icon>
            {{ t('portal.requests.new') }}
          </a>
        </ng-container>
      </ot-page-header>
      @if (requests.isLoading()) {
        <mat-progress-bar mode="indeterminate" />
      }
      @if (requests.error()) {
        <ot-notice tone="error" role="alert">{{ t('portal.loadFailed') }}</ot-notice>
      }
      @if (requests.hasValue()) {
        @if (requests.value().length === 0) {
          <ot-empty-state [text]="t('portal.requests.empty')" />
        }
        <ul class="ot-card-list">
          @for (r of requests.value(); track r.id) {
            <li>
              <a
                class="ot-list-card"
                [routerLink]="['/portal/requests', r.id]"
                [attr.data-testid]="'portal-request-' + r.id"
              >
                <mat-icon aria-hidden="true">{{ open(r.status) ? 'forum' : 'task_alt' }}</mat-icon>
                <span class="ot-list-card-body">
                  <span class="ot-list-card-title">{{ t('requests.types.' + r.type) }}</span>
                  <span class="ot-list-card-meta">{{ date(r.submittedAt) }}</span>
                </span>
                <span class="ot-list-card-end"
                  ><ot-status
                    [value]="r.status"
                    [hint]="t('portal.requests.statusHints.' + r.status)"
                    >{{ t('portal.requests.statuses.' + r.status) }}</ot-status
                  ></span
                >
              </a>
            </li>
          }
        </ul>
      }
    </ng-container>
  `,
  styles: ``,
})
export class PortalRequestsPage {
  private readonly api = inject(Api);
  private readonly session = inject(SessionService);
  /** Owners without lease read the owner chapter of the portal help. */
  protected readonly helpChapter = computed(() =>
    this.session.portalRole() === 'OWNER' ? 'portal-owner' : 'portal-tenant',
  );
  private readonly transloco = inject(TranslocoService);

  protected readonly requests = resource({ loader: () => this.api.invoke(listPortalRequests) });
  protected readonly open = isOpen;

  protected date(value: string): string {
    return formatInstantDate(value, this.transloco.getActiveLang());
  }
}
