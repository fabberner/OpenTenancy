import { ChangeDetectionStrategy, Component, inject, input, resource } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatTableModule } from '@angular/material/table';
import { Router, RouterLink } from '@angular/router';
import { TranslocoDirective } from '@jsverse/transloco';

import { Api, listTickets } from '../../api';
import { formatDate } from '../../core/format';
import { TicketActions } from './ticket-actions.service';
import { priorityIcon, ticketPlace } from './tickets';
import { SectionHeader } from '../../core/layout/section-header';
import { Status } from '../../core/status/status';

const SECTION_SIZE = 50;

/** Open tickets of a property, newest reports of the highest priority first (requirement 018). */
@Component({
  selector: 'ot-ticket-section',
  imports: [
    Status,
    SectionHeader,
    MatButtonModule,
    MatIconModule,
    MatTableModule,
    RouterLink,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrls: ['../properties/property-detail-page.scss', './ticket-status.scss'],
  template: `
    <section class="card" data-testid="ticket-section" *transloco="let t; currentLang as lang">
      <ot-section-header>
        <h2>{{ t('tickets.openTickets') }}</h2>
        @if (canCreate()) {
          <button matButton type="button" data-testid="section-ticket-add" (click)="add()">
            <mat-icon>add</mat-icon>
            {{ t('tickets.add') }}
          </button>
        }
      </ot-section-header>
      <table
        mat-table
        class="table"
        [dataSource]="tickets.hasValue() ? tickets.value().items : []"
        data-testid="section-tickets"
      >
        <ng-container matColumnDef="reference">
          <th mat-header-cell *matHeaderCellDef>{{ t('tickets.fields.reference') }}</th>
          <td mat-cell *matCellDef="let ticket">
            <a [routerLink]="['/tickets', ticket.id]">{{ ticket.reference }}</a>
          </td>
        </ng-container>
        <ng-container matColumnDef="title">
          <th mat-header-cell *matHeaderCellDef>{{ t('tickets.fields.title') }}</th>
          <td mat-cell *matCellDef="let ticket">
            {{ ticket.title }}
            @if (ticketPlace(ticket); as place) {
              <div class="hint">{{ place }}</div>
            }
          </td>
        </ng-container>
        <ng-container matColumnDef="priority">
          <th mat-header-cell *matHeaderCellDef>{{ t('tickets.fields.priority') }}</th>
          <td mat-cell *matCellDef="let ticket" [class]="'priority priority-' + ticket.priority">
            <mat-icon inline>{{ priorityIcon(ticket.priority) }}</mat-icon>
            {{ t('tickets.priorities.' + ticket.priority) }}
          </td>
        </ng-container>
        <ng-container matColumnDef="status">
          <th mat-header-cell *matHeaderCellDef>{{ t('tickets.fields.status') }}</th>
          <td mat-cell *matCellDef="let ticket">
            <ot-status [value]="ticket.status" [hint]="t('tickets.statusHints.' + ticket.status)">
              {{ t('tickets.statuses.' + ticket.status) }}
            </ot-status>
          </td>
        </ng-container>
        <ng-container matColumnDef="reportedAt">
          <th mat-header-cell *matHeaderCellDef>{{ t('tickets.fields.reportedAt') }}</th>
          <td mat-cell *matCellDef="let ticket">{{ formatDate(ticket.reportedAt, lang) }}</td>
        </ng-container>
        <tr mat-header-row *matHeaderRowDef="columns"></tr>
        <tr
          mat-row
          otRowLink
          *matRowDef="let ticket; columns: columns"
          [attr.data-testid]="'section-ticket-' + ticket.id"
        ></tr>
        <tr class="mat-row" *matNoDataRow>
          <td class="mat-cell empty" [attr.colspan]="columns.length">{{ t('tickets.noOpen') }}</td>
        </tr>
      </table>
    </section>
  `,
})
export class TicketSection {
  private readonly api = inject(Api);
  private readonly actions = inject(TicketActions);
  private readonly router = inject(Router);

  readonly propertyId = input.required<number>();
  /** Only the tickets of this unit (unit page, requirement 058). */
  readonly unitId = input<number | undefined>(undefined);
  /** Editors of a property that is not archived. */
  readonly canCreate = input.required<boolean>();

  protected readonly tickets = resource({
    params: () => ({ propertyId: this.propertyId(), unitId: this.unitId() }),
    loader: ({ params }) =>
      this.api.invoke(listTickets, {
        propertyId: params.propertyId,
        ...(params.unitId === undefined ? {} : { unitId: params.unitId }),
        open: true,
        size: SECTION_SIZE,
      }),
  });
  protected readonly columns = ['reference', 'title', 'priority', 'status', 'reportedAt'];
  protected readonly formatDate = formatDate;
  protected readonly priorityIcon = priorityIcon;
  protected readonly ticketPlace = ticketPlace;

  protected async add(): Promise<void> {
    const unitId = this.unitId();
    const result = await this.actions.edit({
      propertyId: this.propertyId(),
      ...(unitId === undefined ? {} : { unitId }),
    });
    if (result && result !== 'reload') {
      void this.router.navigate(['/tickets', result.id]);
    }
  }
}
