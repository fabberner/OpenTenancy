import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  resource,
  signal,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialog, MatDialogModule } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatTooltipModule } from '@angular/material/tooltip';
import { RouterLink } from '@angular/router';
import { TranslocoDirective } from '@jsverse/transloco';

import {
  Api,
  CircularResponse,
  downloadCircularLetters,
  downloadCircularNotice,
  getCircular,
  listCircularRecipients,
  withdrawCircular,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { confirm } from '../../core/dialog/confirm-dialog';
import { saveFile } from '../../core/files/save-file';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { formatInstant } from '../documents/document-files';
import { CHANNEL_ICONS, noticeParagraphs } from './circulars';

export interface CircularDetailData {
  readonly id: number;
}

/**
 * A sent circular (requirement 178, decision 491): the text, each household with channel and status (read in the
 * portal, email sent or failed, letter), the PDFs and "Withdraw".
 */
@Component({
  selector: 'ot-circular-detail-dialog',
  imports: [
    MatButtonModule,
    MatDialogModule,
    MatIconModule,
    MatTooltipModule,
    RouterLink,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styles: `
    .circular-facts {
      color: var(--mat-sys-on-surface-variant);
      white-space: normal;
    }
    .text {
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: 8px;
      padding: var(--ot-space-2) var(--ot-space-4);
      margin: var(--ot-space-2) 0 var(--ot-space-4);
    }
    .text p {
      white-space: pre-line;
    }
    table {
      width: 100%;
      border-collapse: collapse;
    }
    td {
      padding: var(--ot-space-1) var(--ot-space-2) var(--ot-space-1) 0;
      border-bottom: 1px solid var(--mat-sys-outline-variant);
      vertical-align: top;
    }
    .channel-icon {
      font-size: 18px;
      width: 18px;
      height: 18px;
      vertical-align: middle;
      margin-right: var(--ot-space-1);
    }
    .FAILED {
      color: var(--mat-sys-error);
    }
  `,
  template: `
    <ng-container *transloco="let t; currentLang as lang">
      @if (circular.hasValue()) {
        @let c = circular.value();
        <h2 mat-dialog-title>{{ c.subject }}</h2>
        <mat-dialog-content>
          <p class="circular-facts" data-testid="circular-facts">
            {{ c.propertyName }} · {{ formatInstant(c.createdAt, lang) }} ·
            {{
              t('circulars.visible', { from: day(c.visibleFrom, lang), to: day(c.visibleTo, lang) })
            }}
            @if (c.status === 'WITHDRAWN') {
              ·
              <strong data-testid="circular-withdrawn">{{
                t('circulars.statuses.WITHDRAWN')
              }}</strong>
            }
          </p>
          <div class="text">
            @for (paragraph of paragraphs(); track $index) {
              <p>
                @for (span of paragraph; track $index) {
                  @if (span.bold) {
                    <strong>{{ span.text }}</strong>
                  } @else {
                    {{ span.text }}
                  }
                }
              </p>
            }
          </div>
          <h3>{{ t('circulars.recipientsCount', { read: c.read, count: c.recipients }) }}</h3>
          <table data-testid="circular-recipients">
            @for (r of recipients.hasValue() ? recipients.value() : []; track r.id) {
              <tr [attr.data-testid]="'circular-recipient-' + r.id">
                <td>
                  @if (r.leaseId) {
                    <a [routerLink]="['/leases', r.leaseId]" mat-dialog-close>{{ r.name }}</a>
                  } @else {
                    <a [routerLink]="['/contacts', r.contactId]" mat-dialog-close>{{ r.name }}</a>
                  }
                </td>
                <td>
                  <mat-icon class="channel-icon">{{ icons[r.channel] }}</mat-icon>
                  {{ t('circulars.channels.' + r.channel) }}
                </td>
                <td [class]="r.emailStatus ?? ''">
                  @switch (r.channel) {
                    @case ('PORTAL') {
                      {{
                        r.readAt
                          ? t('circulars.readAt', { at: formatInstant(r.readAt, lang) })
                          : t('circulars.unread')
                      }}
                    }
                    @case ('EMAIL') {
                      {{ t('letters.emailStatuses.' + (r.emailStatus ?? 'QUEUED')) }}
                    }
                    @default {
                      {{ t('circulars.inPdf') }}
                    }
                  }
                </td>
              </tr>
            } @empty {
              <tr>
                <td>{{ t('circulars.noRecipients') }}</td>
              </tr>
            }
          </table>
        </mat-dialog-content>
        <mat-dialog-actions align="end">
          @if (currentUser.canWriteLetters() && c.status === 'SENT') {
            <button
              matButton
              type="button"
              data-testid="circular-withdraw"
              [disabled]="busy()"
              (click)="withdraw(c)"
            >
              <mat-icon>unpublished</mat-icon>
              {{ t('circulars.withdraw') }}
            </button>
          }
          @if (c.hasLetters) {
            <button
              matButton
              type="button"
              data-testid="circular-letters"
              (click)="download(c, false)"
            >
              <mat-icon>print</mat-icon>
              {{ t('circulars.letters') }}
            </button>
          }
          @if (c.hasNotice) {
            <button
              matButton
              type="button"
              data-testid="circular-notice"
              (click)="download(c, true)"
            >
              <mat-icon>sticky_note_2</mat-icon>
              {{ t('circulars.notice') }}
            </button>
          }
          <button matButton="filled" type="button" mat-dialog-close>{{ t('common.close') }}</button>
        </mat-dialog-actions>
      }
    </ng-container>
  `,
})
export class CircularDetailDialog {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly feedback = inject(SaveFeedback);
  protected readonly currentUser = inject(CurrentUserService);
  private readonly data = inject<CircularDetailData>(MAT_DIALOG_DATA);

  protected readonly icons = CHANNEL_ICONS;
  protected readonly busy = signal(false);
  protected readonly formatInstant = formatInstant;
  protected readonly circular = resource({
    loader: () => this.api.invoke(getCircular, { id: this.data.id }),
  });
  protected readonly recipients = resource({
    loader: () => this.api.invoke(listCircularRecipients, { id: this.data.id }),
  });
  protected readonly paragraphs = computed(() =>
    this.circular.hasValue() ? noticeParagraphs(this.circular.value().body) : [],
  );

  protected day(iso: string, lang: string): string {
    return new Date(iso + 'T00:00:00').toLocaleDateString(lang === 'de' ? 'de-DE' : 'en-GB');
  }

  protected async download(c: CircularResponse, notice: boolean): Promise<void> {
    try {
      const file = await this.api.invoke(
        notice ? downloadCircularNotice : downloadCircularLetters,
        {
          id: c.id,
        },
      );
      saveFile(
        new Blob([file], { type: 'application/pdf' }),
        `${notice ? 'Aushang' : 'Rundschreiben-Briefe'}-${c.id}.pdf`,
      );
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.circular.reload());
    }
  }

  protected async withdraw(c: CircularResponse): Promise<void> {
    const confirmed = await confirm(this.dialog, {
      titleKey: 'circulars.withdrawTitle',
      messageKey: 'circulars.withdrawMessage',
      confirmKey: 'circulars.withdraw',
    });
    if (!confirmed) {
      return;
    }
    this.busy.set(true);
    try {
      await this.api.invoke(withdrawCircular, { id: c.id, body: { version: c.version } });
      this.feedback.saved();
      this.circular.reload();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.circular.reload());
    } finally {
      this.busy.set(false);
    }
  }
}
