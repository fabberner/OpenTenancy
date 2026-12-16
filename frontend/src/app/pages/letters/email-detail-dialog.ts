import { ChangeDetectionStrategy, Component, inject, resource } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { TranslocoDirective } from '@jsverse/transloco';

import { Api, getEmail } from '../../api';
import { formatInstant, openDocumentFile } from '../documents/document-files';
import { emailError } from './email-errors';

/** One email of the outbox: recipients, subject, text, attachments and delivery state (requirement 134). */
@Component({
  selector: 'ot-email-detail-dialog',
  imports: [
    MatButtonModule,
    MatDialogModule,
    MatIconModule,
    MatProgressBarModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; currentLang as lang">
      @if (email.isLoading()) {
        <mat-progress-bar mode="indeterminate" />
      }
      @if (email.hasValue()) {
        @let d = email.value();
        <h2 mat-dialog-title data-testid="email-detail-subject">{{ d.email.subject }}</h2>
        <mat-dialog-content>
          <dl class="facts">
            <dt>{{ t('letters.fields.recipients') }}</dt>
            <dd>{{ d.email.recipients.join(', ') }}</dd>
            <dt>{{ t('letters.fields.createdAt') }}</dt>
            <dd>
              {{ formatInstant(d.email.createdAt, lang) }} ·
              {{ t('letters.sources.' + d.email.source) }}
            </dd>
            <dt>{{ t('letters.fields.status') }}</dt>
            <dd data-testid="email-detail-status">
              {{ t('letters.emailStatuses.' + d.email.status) }}
              @if (d.email.sentAt) {
                · {{ formatInstant(d.email.sentAt, lang) }}
              } @else if (d.email.lastError) {
                ·
                {{
                  t('letters.lastError', {
                    error: t(
                      emailError(d.email.lastError).key,
                      emailError(d.email.lastError).params
                    ),
                    attempts: d.email.attempts,
                  })
                }}
              }
            </dd>
          </dl>
          <pre class="text" data-testid="email-detail-text">{{ d.text }}</pre>
          @if (d.attachments.length) {
            <h3>{{ t('letters.attachments') }}</h3>
            <ul class="attachments">
              @for (a of d.attachments; track a.documentId) {
                <li>
                  @if (a.fileName) {
                    <button
                      matButton
                      type="button"
                      [attr.data-testid]="'email-attachment-' + a.documentId"
                      (click)="download(a.documentId, a.fileName)"
                    >
                      <mat-icon>attach_file</mat-icon>{{ a.fileName }}
                    </button>
                  } @else {
                    <span class="hint">{{ t('letters.attachmentDeleted') }}</span>
                  }
                </li>
              }
            </ul>
          }
        </mat-dialog-content>
      }
      <mat-dialog-actions align="end">
        <button matButton type="button" mat-dialog-close data-testid="email-detail-close">
          {{ t('common.close') }}
        </button>
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .text {
      margin: var(--ot-space-4) 0;
      padding: var(--ot-space-3) var(--ot-space-4);
      border-radius: 8px;
      background: var(--mat-sys-surface-container);
      font: var(--mat-sys-body-medium);
      white-space: pre-wrap;
      overflow-wrap: anywhere;
    }
    .attachments {
      margin: 0;
      padding: 0;
      list-style: none;
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class EmailDetailDialog {
  private readonly api = inject(Api);
  private readonly data = inject<{ id: number }>(MAT_DIALOG_DATA);

  protected readonly email = resource({
    loader: () => this.api.invoke(getEmail, { id: this.data.id }),
  });
  protected readonly formatInstant = formatInstant;
  protected readonly emailError = emailError;

  /** PDFs open in a new tab (attachments are PDFs: letters, statements, notices). */
  protected download(documentId: number, fileName: string): void {
    void openDocumentFile(this.api, { id: documentId, fileName, mimeType: 'application/pdf' });
  }
}
