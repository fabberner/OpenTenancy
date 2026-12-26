import { TextFieldModule } from '@angular/cdk/text-field';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  resource,
  signal,
} from '@angular/core';
import { FormControl, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatCardModule } from '@angular/material/card';
import { MatMenuModule } from '@angular/material/menu';
import { MatTooltipModule } from '@angular/material/tooltip';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatTableModule } from '@angular/material/table';
import { RouterLink } from '@angular/router';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { PageHeader } from '../../core/layout/page-header';
import { firstValueFrom } from 'rxjs';
import { LinkedPictureGroups } from '../documents/linked-picture-groups';

import {
  Api,
  TicketEventResponse,
  TicketResponse,
  commentTicket,
  getTicket,
  listBills,
  listCostTypes,
  listTicketEvents,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { ChangeInfo } from '../audit/change-info';
import { formatDate, formatMoney } from '../../core/format';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { BillDialog, BillDialogData, BillDialogResult } from '../bills/bill-dialog';
import { formatInstant } from '../documents/document-files';
import { DocumentSection } from '../documents/document-section';
import { DocumentOwner } from '../documents/document-upload-dialog';
import { LetterActions } from '../letters/letter-actions.service';
import { TaskSection } from '../tasks/task-section';
import { ContractorOrderSection } from './contractor-order-section';
import { TicketActions } from './ticket-actions.service';
import { TicketDialogResult } from './ticket-dialog';
import { TicketStatus, eventText, priorityIcon, statusAction, ticketPlace } from './tickets';
import { HelpLink } from '../../help/help-link';

const BILLS_SHOWN = 50;

/** One ticket with data, history, bills, follow-up tasks and photos (requirement 018). */
import { ProcessSection } from '../processes/process-section';
import { dialogSize } from '../../core/dialog/dialog-size';
import { SectionHeader } from '../../core/layout/section-header';
import { Status } from '../../core/status/status';
import { Avatar } from '../../core/avatar/avatar';
import { Notice } from '../../core/layout/notice';
@Component({
  selector: 'ot-ticket-detail-page',
  imports: [
    Avatar,
    Notice,
    Status,
    SectionHeader,
    TextFieldModule,
    PageHeader,
    LinkedPictureGroups,
    ChangeInfo,
    ProcessSection,
    HelpLink,
    ReactiveFormsModule,
    RouterLink,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatCardModule,
    MatMenuModule,
    MatTooltipModule,
    MatProgressBarModule,
    MatTableModule,
    TranslocoDirective,
    DocumentSection,
    TaskSection,
    ContractorOrderSection,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './ticket-detail-page.html',
  styleUrls: ['../properties/property-detail-page.scss', './ticket-status.scss'],
  styles: `
    .events {
      list-style: none;
      padding: 0;
      margin: 0;
    }
    .events li {
      padding: var(--ot-space-2) 0;
      border-bottom: 1px solid var(--mat-sys-outline-variant);
    }
    .events .meta {
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
    }
    .events .text {
      white-space: pre-line;
      margin-top: var(--ot-space-1);
    }
    .source,
    .visible {
      color: var(--mat-sys-primary);
    }
    .comment {
      display: flex;
      gap: var(--ot-space-2);
      align-items: flex-start;
    }
    .comment mat-form-field {
      flex: 1;
    }
    .total {
      font-weight: 500;
    }
  `,
})
export class TicketDetailPage {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly actions = inject(TicketActions);
  private readonly feedback = inject(SaveFeedback);
  private readonly transloco = inject(TranslocoService);
  private readonly letters = inject(LetterActions);
  protected readonly currentUser = inject(CurrentUserService);

  /** Route parameter, bound via withComponentInputBinding(). */
  readonly id = input.required<string>();

  protected readonly ticket = resource({
    params: () => ({ id: Number(this.id()) }),
    loader: ({ params }) => this.api.invoke(getTicket, params),
  });
  protected readonly events = resource({
    params: () => ({ id: Number(this.id()), version: this.ticket.value()?.version }),
    loader: ({ params }) => this.api.invoke(listTicketEvents, { id: params.id }),
  });
  /** The course of the ticket, newest first (requirement 134). */
  protected readonly newestFirst = computed(() =>
    this.events.hasValue() ? [...this.events.value()].reverse() : [],
  );
  protected readonly bills = resource({
    params: () => ({ ticketId: Number(this.id()), version: this.ticket.value()?.version }),
    loader: async ({ params }) =>
      (
        await this.api.invoke(listBills, {
          ticketId: params.ticketId,
          size: BILLS_SHOWN,
          sort: 'invoiceDate,desc',
        })
      ).items,
  });
  protected readonly costTypes = resource({ loader: () => this.api.invoke(listCostTypes) });

  protected readonly busy = signal(false);
  /** Tickets of archived properties are read-only. */
  protected readonly canEdit = computed(
    () =>
      this.currentUser.canEditMasterData() &&
      this.ticket.hasValue() &&
      !this.ticket.value().propertyArchived,
  );
  protected readonly canRecordBill = computed(
    () =>
      this.currentUser.canEditAccounting() &&
      this.ticket.hasValue() &&
      !this.ticket.value().propertyArchived,
  );
  protected readonly documentOwner = computed<DocumentOwner>(() => ({
    kind: 'ticket',
    ticketId: Number(this.id()),
  }));
  protected readonly taskContext = computed(() => ({ ticketId: Number(this.id()) }));
  /** The reporter sees the comment in the portal (requirement 027). */
  protected readonly visibleToReporter = new FormControl(false, { nonNullable: true });
  protected readonly comment = new FormControl('', {
    nonNullable: true,
    validators: [Validators.required, Validators.maxLength(4000)],
  });
  protected readonly billColumns = ['invoiceDate', 'invoiceNumber', 'vendor', 'grossAmount'];
  protected readonly formatDate = formatDate;
  protected readonly formatMoney = formatMoney;
  protected readonly formatInstant = formatInstant;
  protected readonly priorityIcon = priorityIcon;
  protected readonly ticketPlace = ticketPlace;
  protected readonly statusAction = statusAction;

  protected eventText(event: TicketEventResponse, lang: string) {
    return eventText(event, {
      status: (status) => this.transloco.translate(`tickets.statuses.${status}`),
      money: (amount) => formatMoney(amount, lang),
    });
  }

  protected async edit(ticket: TicketResponse): Promise<void> {
    this.apply(await this.actions.edit({ ticket }));
  }

  protected async changeStatus(ticket: TicketResponse, status: TicketStatus): Promise<void> {
    this.apply(await this.actions.changeStatus(ticket, status));
  }

  /** Requirement 177: an appointment of the ticket, the contractor invited. */
  protected async planAppointment(ticket: TicketResponse): Promise<void> {
    const { openAppointmentDialog } = await import('../calendar/appointment-dialog');
    openAppointmentDialog(this.dialog, {
      title: `${ticket.reference}: ${ticket.title}`,
      place: ticket.propertyName,
      links: {
        ticketId: ticket.id,
        propertyId: ticket.propertyId,
        ...(ticket.unitId ? { unitId: ticket.unitId } : {}),
      },
      contacts: ticket.vendorContactId
        ? [{ id: ticket.vendorContactId, displayName: ticket.vendorName ?? '' }]
        : [],
    });
  }

  /** Requirement 177: time slots the tenant chooses from in the portal. */
  protected async offerSlots(ticket: TicketResponse): Promise<void> {
    const { OfferDialog } = await import('../calendar/offer-dialog');
    this.dialog.open(OfferDialog, {
      ...dialogSize('m'),
      data: {
        propertyId: ticket.propertyId,
        ticketId: ticket.id,
        title: ticket.title,
        place: ticket.propertyName,
      },
    });
  }

  /** The contractor link changed the ticket or its history (requirement 184). */
  protected refresh(): void {
    this.ticket.reload();
    this.events.reload();
  }

  protected async order(ticket: TicketResponse): Promise<void> {
    this.apply(await this.actions.order(ticket));
  }

  /** The order letter to the contractor (requirement 019); it appears in the history. */
  protected async orderLetter(ticket: TicketResponse): Promise<void> {
    if (await this.letters.write({ ticketId: ticket.id }, 'CONTRACTOR_ORDER')) {
      this.events.reload();
    }
  }

  protected async addComment(ticket: TicketResponse): Promise<void> {
    const text = this.comment.value.trim();
    if (!text) {
      return;
    }
    this.busy.set(true);
    try {
      this.ticket.set(
        await this.api.invoke(commentTicket, {
          id: ticket.id,
          body: { text, visibleToReporter: this.visibleToReporter.value },
        }),
      );
      this.comment.reset();
      this.visibleToReporter.reset();
      this.events.reload();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.ticket.reload());
    } finally {
      this.busy.set(false);
    }
  }

  /** Records the contractor's invoice as bill of the ticket's property. */
  protected async recordBill(ticket: TicketResponse): Promise<void> {
    const result = await firstValueFrom(
      this.dialog
        .open<BillDialog, BillDialogData, BillDialogResult>(BillDialog, {
          data: {
            properties: [{ id: ticket.propertyId, name: ticket.propertyName }],
            costTypes: this.costTypes.hasValue() ? this.costTypes.value() : [],
            ticket: {
              id: ticket.id,
              ...(ticket.vendorContactId
                ? {
                    vendor: { id: ticket.vendorContactId, displayName: ticket.vendorName ?? '' },
                  }
                : {}),
            },
          },
        })
        .afterClosed(),
    );
    if (result) {
      this.ticket.reload();
      this.bills.reload();
      this.events.reload();
    }
  }

  private apply(result: TicketDialogResult): void {
    if (result === 'reload') {
      this.ticket.reload();
    } else if (result) {
      this.ticket.set(result);
    }
  }
}
