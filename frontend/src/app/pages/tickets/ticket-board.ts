import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  resource,
  signal,
} from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { Router } from '@angular/router';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import {
  Api,
  ListTickets$Params,
  TicketResponse,
  changeTicketStatus,
  listTickets,
} from '../../api';
import { BoardColumn, BoardMove, KanbanBoard } from '../../core/board/kanban-board';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { formatDate } from '../../core/format';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { TicketStatus, priorityIcon, ticketPlace } from './tickets';

/** The columns of the ticket board (decision 269); cancelled tickets are not on it. */
export const TICKET_BOARD_STATUSES: readonly TicketStatus[] = [
  'NEW',
  'IN_PROGRESS',
  'WAITING',
  'DONE',
];
const PER_COLUMN = 100;
const DONE_DAYS = 30;

/** The transitions of a ticket (backend `TicketStatus.next`): nothing goes back to new, done only reopens. */
const NEXT: Readonly<Record<TicketStatus, readonly TicketStatus[]>> = {
  NEW: ['IN_PROGRESS', 'WAITING', 'DONE', 'CANCELLED'],
  IN_PROGRESS: ['WAITING', 'DONE', 'CANCELLED'],
  WAITING: ['IN_PROGRESS', 'DONE', 'CANCELLED'],
  DONE: ['IN_PROGRESS'],
  CANCELLED: ['IN_PROGRESS'],
};

export function ticketMoveAllowed(from: string, to: string): boolean {
  return NEXT[from as TicketStatus]?.includes(to as TicketStatus) ?? false;
}

/** The filters of the ticket page that apply to the board. */
export type TicketBoardFilter = Pick<
  ListTickets$Params,
  'priority' | 'propertyId' | 'q' | 'assigneeId' | 'unassigned'
>;

/** Tickets as a board with the columns new, in progress, waiting and done (requirement 094). */
@Component({
  selector: 'ot-ticket-board',
  imports: [KanbanBoard, MatIconModule, TranslocoDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: './ticket-status.scss',
  template: `
    <ng-container *transloco="let t; currentLang as lang">
      <ot-kanban-board
        testId="ticket-board"
        [columns]="columns()"
        [idOf]="idOf"
        [allowed]="allowed"
        [canMove]="currentUser.canEditMasterData()"
        (moved)="move($event)"
      >
        <ng-template let-ticket>
          <button type="button" class="title" (click)="open(ticket)">
            {{ ticket.reference }} · {{ ticket.title }}
          </button>
          <div class="meta">
            <span [class]="'priority priority-' + ticket.priority">
              <mat-icon inline>{{ priorityIcon(ticket.priority) }}</mat-icon>
              {{ t('tickets.priorities.' + ticket.priority) }}
            </span>
            <span>{{ formatDate(ticket.reportedAt, lang) }}</span>
          </div>
          <div class="object">
            {{ ticket.propertyName }}
            @if (ticketPlace(ticket); as place) {
              · {{ place }}
            }
          </div>
        </ng-template>
      </ot-kanban-board>
    </ng-container>
  `,
  styles: `
    .title {
      padding: 0;
      border: none;
      background: none;
      color: var(--mat-sys-on-surface);
      font: var(--mat-sys-title-small);
      text-align: left;
      cursor: pointer;
      overflow-wrap: anywhere;
    }
    .title:hover,
    .title:focus-visible {
      text-decoration: underline;
    }
    .meta,
    .object {
      display: flex;
      flex-wrap: wrap;
      gap: var(--ot-space-1) var(--ot-space-3);
      align-items: center;
      margin-top: var(--ot-space-1);
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
    }
  `,
})
export class TicketBoard {
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly feedback = inject(SaveFeedback);
  private readonly transloco = inject(TranslocoService);
  protected readonly currentUser = inject(CurrentUserService);

  readonly filter = input<TicketBoardFilter>({});

  protected readonly formatDate = formatDate;
  protected readonly priorityIcon = priorityIcon;
  protected readonly ticketPlace = ticketPlace;
  protected readonly idOf = (ticket: TicketResponse) => ticket.id;
  protected readonly allowed = (_: TicketResponse, from: string, to: string) =>
    ticketMoveAllowed(from, to);
  private readonly tick = signal(0);

  private readonly data = resource({
    params: () => ({ filter: this.filter(), tick: this.tick() }),
    loader: ({ params }) =>
      Promise.all(
        TICKET_BOARD_STATUSES.map((status) =>
          this.api.invoke(listTickets, {
            ...params.filter,
            status,
            ...(status === 'DONE' ? { doneWithinDays: DONE_DAYS } : {}),
            size: PER_COLUMN,
          }),
        ),
      ),
  });

  protected readonly columns = computed<readonly BoardColumn<TicketResponse>[]>(() => {
    const pages = this.data.hasValue() ? this.data.value() : undefined;
    return TICKET_BOARD_STATUSES.map((status, index) => ({
      key: status,
      label: this.transloco.translate(
        status === 'DONE' ? 'tickets.board.doneColumn' : `tickets.statuses.${status}`,
      ),
      items: pages?.[index].items ?? [],
      total: pages?.[index].totalItems ?? 0,
      loading: this.data.isLoading(),
    }));
  });

  protected open(ticket: TicketResponse): void {
    void this.router.navigate(['/tickets', ticket.id]);
  }

  /** The status change of the ticket page without a note; the reporter is informed as there. */
  protected async move(event: BoardMove<TicketResponse>): Promise<void> {
    try {
      await this.api.invoke(changeTicketStatus, {
        id: event.item.id,
        body: { status: event.to as TicketStatus, version: event.item.version },
      });
    } catch (error) {
      this.feedback.failed(error, undefined, () => undefined);
    } finally {
      this.tick.update((n) => n + 1);
    }
  }
}
