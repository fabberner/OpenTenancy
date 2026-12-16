import { ChangeDetectionStrategy, Component, inject, resource } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import { Api, listPortalTickets } from '../../api';
import { formatDate } from '../../core/format';
import { isOpen, place } from './portal';
import { Notice } from '../../core/layout/notice';
import { EmptyState } from '../../core/layout/empty-state';
import { PageHeader } from '../../core/layout/page-header';
import { HelpLink } from '../../help/help-link';
import { Status } from '../../core/status/status';

/** The damage reports of the portal user, newest first (requirement 027). */
@Component({
  selector: 'ot-portal-tickets-page',
  imports: [
    Status,
    HelpLink,
    PageHeader,
    EmptyState,
    Notice,
    RouterLink,
    MatButtonModule,
    MatIconModule,
    MatProgressBarModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; read: 'portal'">
      <ot-page-header>
        <div class="ot-title">
          <h1>{{ t('tickets.title') }}</h1>
          <ot-help-link chapter="portal-tenant" anchor="damage-reports" />
        </div>
        <ng-container ngProjectAs="[pageHeaderActions]">
          <a matButton="filled" routerLink="/portal/tickets/new" data-testid="portal-report">
            <mat-icon>add</mat-icon>
            {{ t('tickets.report') }}
          </a>
        </ng-container>
      </ot-page-header>
      @if (tickets.isLoading()) {
        <mat-progress-bar mode="indeterminate" />
      }
      @if (tickets.error()) {
        <ot-notice tone="error" role="alert">{{ t('loadFailed') }}</ot-notice>
      }
      @if (tickets.hasValue()) {
        @if (tickets.value().length === 0) {
          <ot-empty-state [text]="t('tickets.empty')" />
        }
        <ul class="ot-card-list">
          @for (ticket of tickets.value(); track ticket.id) {
            <li>
              <a
                class="ot-list-card"
                [routerLink]="['/portal/tickets', ticket.id]"
                data-testid="portal-ticket"
              >
                <mat-icon aria-hidden="true">{{ open(ticket) ? 'build' : 'task_alt' }}</mat-icon>
                <span class="ot-list-card-body">
                  <span class="ot-list-card-title">{{ ticket.title }}</span>
                  <span class="ot-list-card-meta"
                    >{{ ticket.reference }} · {{ placeOf(ticket) }} ·
                    {{ date(ticket.reportedAt) }}</span
                  >
                </span>
                <span class="ot-list-card-end"
                  ><ot-status
                    [value]="ticket.status"
                    [hint]="t('ticketStatusHints.' + ticket.status)"
                    >{{ t('ticketStatuses.' + ticket.status) }}</ot-status
                  ></span
                >
              </a>
            </li>
          }
        </ul>
      }
    </ng-container>
  `,
})
export class PortalTicketsPage {
  private readonly api = inject(Api);
  private readonly transloco = inject(TranslocoService);

  protected readonly tickets = resource({ loader: () => this.api.invoke(listPortalTickets) });
  protected readonly open = isOpen;
  protected readonly placeOf = place;

  protected date(value: string): string {
    return formatDate(value, this.transloco.getActiveLang());
  }
}
