import { Injectable, inject } from '@angular/core';
import { MatDialog } from '@angular/material/dialog';
import { TranslocoService } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';

import { ConfirmationLinkResponse, LeaseResponse } from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import {
  CONFIRMATION_KINDS,
  ConfirmationDialog,
  ConfirmationDialogData,
  ConfirmationKind,
} from './confirmation-dialog';
import { ConfirmationEvents } from './confirmation-events';
import { Notify } from '../../core/notify';
import { dialogSize } from '../../core/dialog/dialog-size';

/** The kinds the user may send (requirement 185): protocols, letters and documents, mandates. */
export function sendableKinds(
  user: Pick<CurrentUserService, 'canEditMasterData' | 'canWriteLetters' | 'canEditAccounting'>,
  kinds: readonly ConfirmationKind[],
): ConfirmationKind[] {
  return kinds.filter((k) =>
    k === 'HANDOVER' || k === 'KEY_RECEIPT' || k === 'HOUSE_RULES'
      ? user.canEditMasterData()
      : k === 'SEPA_MANDATE'
        ? user.canEditAccounting()
        : user.canWriteLetters(),
  );
}

/** Opens the dialog, tells how the links went out and refreshes the confirmation sections. */
@Injectable({ providedIn: 'root' })
export class ConfirmationLauncher {
  private readonly dialog = inject(MatDialog);
  private readonly notify = inject(Notify);
  private readonly transloco = inject(TranslocoService);
  private readonly events = inject(ConfirmationEvents);
  private readonly user = inject(CurrentUserService);

  /** Whether the user may send the kind. */
  may(kind: ConfirmationKind): boolean {
    return sendableKinds(this.user, [kind]).length > 0;
  }

  /** Sends a document of the lease, preset to the kind (handover protocol, rent increase, mandate). */
  forLease(
    lease: LeaseResponse,
    preset: Pick<ConfirmationDialogData, 'kind' | 'documentId' | 'subjectId'>,
  ): Promise<ConfirmationLinkResponse | undefined> {
    return this.open({
      leaseId: lease.id,
      propertyId: lease.propertyId,
      parties: lease.parties,
      kinds: sendableKinds(this.user, CONFIRMATION_KINDS),
      ...preset,
    });
  }

  async open(data: ConfirmationDialogData): Promise<ConfirmationLinkResponse | undefined> {
    const sent = await firstValueFrom(
      this.dialog
        .open<ConfirmationDialog, ConfirmationDialogData, ConfirmationLinkResponse>(
          ConfirmationDialog,
          { data, ...dialogSize('m') },
        )
        .afterClosed(),
    );
    if (sent) {
      const withoutEmail = sent.recipients.filter((r) => !r.emailed).length;
      this.notify.error(
        this.transloco.translate(
          withoutEmail ? 'confirmations.sentWithoutEmail' : 'confirmations.sent',
          { count: sent.recipients.length - withoutEmail, without: withoutEmail },
        ),
      );
      this.events.sent();
    }
    return sent;
  }
}
