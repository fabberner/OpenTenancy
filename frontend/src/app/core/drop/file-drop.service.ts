import { DestroyRef, Injectable, inject, signal } from '@angular/core';
import { MatDialog } from '@angular/material/dialog';
import { Router } from '@angular/router';
import { firstValueFrom } from 'rxjs';

import { Api } from '../../api/api';
import { listCostTypes } from '../../api/fn/cost-types/list-cost-types';
import { listProperties } from '../../api/fn/properties/list-properties';
import { CurrentUserService } from '../auth/current-user.service';
import type { DropAction, DropContext } from '../../pages/documents/drop-files-dialog';
import { dialogSize } from '../dialog/dialog-size';

/** The record of a page, from its address (requirement 157). */
export function dropContext(url: string): DropContext {
  const path = url.split(/[?#]/)[0];
  const match = /^\/(properties|units|leases|contacts)\/(\d+)/.exec(path);
  if (!match) {
    return {};
  }
  const id = Number(match[2]);
  switch (match[1]) {
    case 'properties':
      return { propertyId: id };
    case 'units':
      return { unitId: id };
    case 'leases':
      return { leaseId: id };
    default:
      return { contactId: id };
  }
}

/**
 * Drop files anywhere in the staff area (requirement 157, decision 412): while files are dragged over the window an
 * overlay says "drop to file"; dropping asks where they belong and hands them to the dialog of documents, bills or
 * imports. Inactive while a dialog is open (dialogs have their own drop zones) and for users who may not write
 * documents. Phones have no drag and drop; the upload buttons stay.
 */
@Injectable({ providedIn: 'root' })
export class FileDrop {
  private readonly dialog = inject(MatDialog);
  private readonly router = inject(Router);
  private readonly currentUser = inject(CurrentUserService);
  private readonly api = inject(Api);
  private depth = 0;

  /** Files are dragged over the window. */
  readonly active = signal(false);

  /** Starts listening on the document; called by the staff shell. */
  start(destroyRef: DestroyRef): void {
    const enter = (event: DragEvent) => this.enter(event);
    const over = (event: DragEvent) => this.over(event);
    const leave = () => this.leave();
    const drop = (event: DragEvent) => void this.drop(event);
    document.addEventListener('dragenter', enter);
    document.addEventListener('dragover', over);
    document.addEventListener('dragleave', leave);
    document.addEventListener('drop', drop);
    destroyRef.onDestroy(() => {
      document.removeEventListener('dragenter', enter);
      document.removeEventListener('dragover', over);
      document.removeEventListener('dragleave', leave);
      document.removeEventListener('drop', drop);
    });
  }

  private usable(event: DragEvent): boolean {
    return (
      !!event.dataTransfer &&
      Array.from(event.dataTransfer.types).includes('Files') &&
      this.dialog.openDialogs.length === 0 &&
      this.currentUser.canEditMasterData()
    );
  }

  private enter(event: DragEvent): void {
    if (!this.usable(event)) {
      return;
    }
    this.depth++;
    this.active.set(true);
  }

  private over(event: DragEvent): void {
    if (this.usable(event)) {
      // Without this the browser opens the file instead of dropping it here.
      event.preventDefault();
      event.dataTransfer!.dropEffect = 'copy';
    }
  }

  private leave(): void {
    this.depth = Math.max(0, this.depth - 1);
    if (this.depth === 0) {
      this.active.set(false);
    }
  }

  private async drop(event: DragEvent): Promise<void> {
    const usable = this.usable(event);
    this.depth = 0;
    this.active.set(false);
    if (!usable) {
      return;
    }
    event.preventDefault();
    const files = Array.from(event.dataTransfer?.files ?? []);
    if (files.length > 0) {
      await this.handle(files);
    }
  }

  /** Asks where the files belong and opens the matching dialog. */
  async handle(files: readonly File[]): Promise<void> {
    const { DropFilesDialog } = await import('../../pages/documents/drop-files-dialog');
    const action = await firstValueFrom(
      this.dialog
        .open<unknown, unknown, DropAction>(DropFilesDialog, {
          data: { files, context: dropContext(this.router.url) },
          ...dialogSize('m'),
        })
        .afterClosed(),
    );
    if (!action) {
      return;
    }
    switch (action.kind) {
      case 'document': {
        const { DocumentUploadDialog } =
          await import('../../pages/documents/document-upload-dialog');
        this.dialog.open(DocumentUploadDialog, {
          data: { ...action.owner, files },
          ...dialogSize('m'),
        });
        break;
      }
      case 'bill': {
        const [{ BillDialog }, eInvoices, api] = await Promise.all([
          import('../../pages/bills/bill-dialog'),
          import('../../pages/bills/e-invoice'),
          this.billChoices(),
        ]);
        // Requirement 182: an e-invoice prefills the bill.
        const proposal = eInvoices.maybeEInvoice(files[0])
          ? await eInvoices.readEInvoiceFile(this.api, files[0])
          : null;
        this.dialog.open(BillDialog, {
          data: {
            ...api,
            propertyId: action.propertyId,
            file: files[0],
            ...(proposal
              ? { prefill: eInvoices.eInvoicePrefill(proposal), eInvoice: proposal }
              : {}),
          },
          ...dialogSize('l'),
        });
        break;
      }
      case 'workbook': {
        const { PropertyWorkbookDialog } =
          await import('../../pages/properties/property-workbook-dialog');
        this.dialog.open(PropertyWorkbookDialog, { data: { file: files[0] }, ...dialogSize('l') });
        break;
      }
      case 'propertyImport': {
        const { PropertyImportDialog } =
          await import('../../pages/properties/property-import-dialog');
        this.dialog.open(PropertyImportDialog, { data: { file: files[0] }, ...dialogSize('l') });
        break;
      }
    }
  }

  /** The properties and cost types the bill dialog offers. */
  private async billChoices() {
    const [properties, costTypes] = await Promise.all([
      this.api.invoke(listProperties, { size: 100, sort: 'name' }),
      this.api.invoke(listCostTypes),
    ]);
    return { properties: properties.items.map(({ id, name }) => ({ id, name })), costTypes };
  }
}
