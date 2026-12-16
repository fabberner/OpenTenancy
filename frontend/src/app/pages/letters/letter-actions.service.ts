import { Injectable, inject } from '@angular/core';
import { MatDialog } from '@angular/material/dialog';
import { TranslocoService } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';

import {
  Api,
  LetterWrittenResponse,
  SerialLetterResponse,
  downloadDocument,
  downloadLetters,
} from '../../api';
import { saveFile } from '../../core/files/save-file';
import { LetterDialog, LetterDialogData } from './letter-dialog';
import { EmailFeedback, LetterTarget } from './letters';
import { SerialLetterDialog, SerialLetterDialogData } from './serial-letter-dialog';
import { Notify } from '../../core/notify';
import { dialogSize } from '../../core/dialog/dialog-size';

/**
 * Opens the letter dialogs from the pages of leases, contacts, properties, tickets and rent
 * increases; a PDF is downloaded right away, an email confirmed. Resolves to "something written".
 */
@Injectable({ providedIn: 'root' })
export class LetterActions {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly emails = inject(EmailFeedback);
  private readonly notify = inject(Notify);
  private readonly transloco = inject(TranslocoService);

  async write(target: LetterTarget, templateCode?: string): Promise<boolean> {
    const written = await firstValueFrom(
      this.dialog
        .open<LetterDialog, LetterDialogData, LetterWrittenResponse | undefined>(LetterDialog, {
          data: { target, ...(templateCode ? { templateCode } : {}) },
          ...dialogSize('l'),
        })
        .afterClosed(),
    );
    if (!written) {
      return false;
    }
    if (written.letter.channel === 'EMAIL') {
      this.emails.queued(written.withoutEmail);
    } else if (written.letter.documentId) {
      await this.download(
        () => this.api.invoke(downloadDocument, { id: written.letter.documentId! }),
        `Brief-${written.letter.id}.pdf`,
      );
    }
    return true;
  }

  async serial(propertyId: number): Promise<boolean> {
    const result = await firstValueFrom(
      this.dialog
        .open<SerialLetterDialog, SerialLetterDialogData, SerialLetterResponse | undefined>(
          SerialLetterDialog,
          { data: { propertyId }, ...dialogSize('l') },
        )
        .afterClosed(),
    );
    if (!result) {
      return false;
    }
    // Requirement 217, L55: how many letters went out in which language; with emails in the same message.
    const languages = this.transloco.translate('letters.serial.languages', {
      count: result.german + result.english,
      german: result.german,
      english: result.english,
    });
    if (result.emailed > 0) {
      this.notify.error(
        `${languages} ${this.transloco.translate('letters.serial.emailed', {
          emailed: result.emailed,
          post: result.postLetterIds.length,
        })}`,
      );
    } else {
      this.notify.confirm(languages);
    }
    if (result.postLetterIds.length) {
      await this.download(
        () => this.api.invoke(downloadLetters, { ids: result.postLetterIds }),
        'Briefe.pdf',
      );
    }
    return true;
  }

  private async download(load: () => Promise<Blob>, fileName: string): Promise<void> {
    try {
      saveFile(await load(), fileName);
    } catch {
      this.notify.error(this.transloco.translate('common.errors.loadFailed'));
    }
  }
}
