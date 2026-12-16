import { Injectable, inject } from '@angular/core';
import { MatDialog } from '@angular/material/dialog';
import { TranslocoService } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';

import {
  Api,
  DocumentResponse,
  PaperlessExportResponse,
  TicketResponse,
  getDocumentTicketProposal,
  listCostTypes,
  listProperties,
} from '../../api';
import { berlinDay } from '../../core/format';
import { TicketActions } from '../tickets/ticket-actions.service';
import {
  PaperlessExportDialog,
  PaperlessExportDialogData,
} from '../paperless/paperless-export-dialog';
import { PaperlessExportTracker } from '../paperless/paperless-export-progress';
import { Notify } from '../../core/notify';
import { dialogSize } from '../../core/dialog/dialog-size';

/**
 * What can be made of a stored document (requirements 169, 170): a ticket, a bill, or a copy in Paperless-ngx. Shared
 * by the document sections and the list of all documents.
 */
@Injectable({ providedIn: 'root' })
export class DocumentActions {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly notify = inject(Notify);
  private readonly transloco = inject(TranslocoService);
  private readonly tickets = inject(TicketActions);
  private readonly exportTracker = inject(PaperlessExportTracker);

  /** Opens the ticket dialog prefilled from the document; the saved ticket lists the document. */
  async createTicket(document: DocumentResponse): Promise<TicketResponse | undefined> {
    const proposal = await this.api.invoke(getDocumentTicketProposal, { id: document.id });
    const result = await this.tickets.edit({
      ...(proposal.propertyId ? { propertyId: proposal.propertyId } : {}),
      ...(proposal.unitId ? { unitId: proposal.unitId } : {}),
      fromDocument: {
        title: proposal.title,
        ...(proposal.description ? { description: proposal.description } : {}),
        ...(proposal.reporterContactId
          ? {
              reporter: {
                id: proposal.reporterContactId,
                displayName: proposal.reporterName ?? '',
              },
            }
          : {}),
        documentId: document.id,
        fileName: document.fileName,
        linkedTickets: proposal.linkedTickets,
      },
    });
    if (result && result !== 'reload') {
      this.notify.confirm(
        this.transloco.translate('documents.actions.ticketCreated', { ref: result.reference }),
      );
      return result;
    }
    return undefined;
  }

  /** Opens the bill dialog with the document as the bill's document (no copy); its contact is the vendor. */
  async recordBill(document: DocumentResponse): Promise<boolean> {
    const [proposal, properties, costTypes, { BillDialog }, eInvoices] = await Promise.all([
      this.api.invoke(getDocumentTicketProposal, { id: document.id }),
      this.api.invoke(listProperties, { size: 100, sort: 'name' }),
      this.api.invoke(listCostTypes),
      import('../bills/bill-dialog'),
      import('../bills/e-invoice'),
    ]);
    // Requirement 182: a stored e-invoice prefills the bill.
    const eInvoice = document.eInvoice
      ? await eInvoices.readEInvoiceDocument(this.api, document.id)
      : null;
    const vendor =
      document.contactId && proposal.reporterContactId
        ? { id: proposal.reporterContactId, displayName: proposal.reporterName ?? '' }
        : undefined;
    const result = await firstValueFrom(
      this.dialog
        .open(BillDialog, {
          ...dialogSize('l'),
          data: {
            properties: properties.items.map(({ id, name }) => ({ id, name })),
            costTypes,
            ...(proposal.propertyId
              ? { propertyId: proposal.propertyId }
              : eInvoice?.propertyId
                ? { propertyId: eInvoice.propertyId }
                : {}),
            document: { id: document.id, fileName: document.fileName },
            ...(eInvoice
              ? { prefill: eInvoices.eInvoicePrefill(eInvoice), eInvoice }
              : vendor
                ? { prefill: { vendor, sources: { vendor: 'suggested' as const } } }
                : {}),
          },
        })
        .afterClosed(),
    );
    if (result && result !== 'reload') {
      this.notify.confirm(this.transloco.translate('documents.actions.billCreated'));
      return true;
    }
    return false;
  }

  /**
   * A tenant's notice of termination (requirement 171): the dialog with the receipt date of the document; on
   * confirmation the lease ends, the process starts and the letter goes to the lease file.
   */
  async recordTermination(document: DocumentResponse): Promise<boolean> {
    const { TerminationDialog } = await import('../leases/termination-dialog');
    const recorded = await firstValueFrom(
      this.dialog
        .open(TerminationDialog, {
          ...dialogSize('m'),
          data: {
            fileName: document.fileName,
            receivedOn: berlinDay(document.createdAt),
            documentId: document.id,
            ...(document.leaseId ? { leaseId: document.leaseId } : {}),
            ...(document.contactId ? { contactId: document.contactId } : {}),
          },
        })
        .afterClosed(),
    );
    if (recorded) {
      this.notify.confirm(this.transloco.translate('leases.termination.recorded'));
      return true;
    }
    return false;
  }

  /** Sends documents to Paperless-ngx after the confirmation (requirement 169). */
  async sendToPaperless(documentIds: readonly number[]): Promise<boolean> {
    const started = await firstValueFrom(
      this.dialog
        .open<PaperlessExportDialog, PaperlessExportDialogData, PaperlessExportResponse>(
          PaperlessExportDialog,
          { data: { documentIds }, autoFocus: 'dialog' },
        )
        .afterClosed(),
    );
    if (started) {
      this.exportTracker.started(started);
      this.notify.confirm(this.transloco.translate('paperless.export.started'));
      return true;
    }
    return false;
  }
}
