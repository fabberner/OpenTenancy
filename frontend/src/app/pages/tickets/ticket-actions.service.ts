import { Injectable, inject } from '@angular/core';
import { MatDialog } from '@angular/material/dialog';
import { firstValueFrom } from 'rxjs';

import { TicketResponse } from '../../api';
import { TicketDialog, TicketDialogData, TicketDialogResult } from './ticket-dialog';
import { TicketOrderDialog } from './ticket-order-dialog';
import { TicketStatusDialog, TicketStatusDialogData } from './ticket-status-dialog';
import { TicketStatus } from './tickets';
import { dialogSize } from '../../core/dialog/dialog-size';

/**
 * Dialogs on tickets shared by the ticket list, the ticket page and the property page; each resolves
 * to the saved ticket, 'reload' after a conflict, or undefined if cancelled.
 */
@Injectable({ providedIn: 'root' })
export class TicketActions {
  private readonly dialog = inject(MatDialog);

  edit(data: TicketDialogData): Promise<TicketDialogResult> {
    return firstValueFrom(
      this.dialog
        .open<TicketDialog, TicketDialogData, TicketDialogResult>(TicketDialog, {
          data,
          ...dialogSize('m'),
        })
        .afterClosed(),
    );
  }

  changeStatus(ticket: TicketResponse, status: TicketStatus): Promise<TicketDialogResult> {
    return firstValueFrom(
      this.dialog
        .open<TicketStatusDialog, TicketStatusDialogData, TicketDialogResult>(TicketStatusDialog, {
          data: { ticket, status },
        })
        .afterClosed(),
    );
  }

  order(ticket: TicketResponse): Promise<TicketDialogResult> {
    return firstValueFrom(
      this.dialog
        .open<TicketOrderDialog, TicketResponse, TicketDialogResult>(TicketOrderDialog, {
          data: ticket,
        })
        .afterClosed(),
    );
  }
}
