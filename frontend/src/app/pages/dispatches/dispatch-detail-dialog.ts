import { ChangeDetectionStrategy, Component, inject, resource, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatChipsModule } from '@angular/material/chips';
import { MAT_DIALOG_DATA, MatDialog, MatDialogModule } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatTableModule } from '@angular/material/table';
import { RouterLink } from '@angular/router';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import {
  Api,
  DispatchDocumentResponse,
  downloadDocument,
  getDispatch,
  withdrawDispatch,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { confirm } from '../../core/dialog/confirm-dialog';
import { saveFile } from '../../core/files/save-file';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { formatInstant } from '../documents/document-files';
import { Notify } from '../../core/notify';
import { Notice } from '../../core/layout/notice';

/**
 * A dispatch with its note, documents and the read state per recipient (requirement 092); withdrawal hides it in
 * the portals. Closes with true when it was withdrawn.
 */
@Component({
  selector: 'ot-dispatch-detail-dialog',
  imports: [
    Notice,
    MatButtonModule,
    MatChipsModule,
    MatDialogModule,
    MatIconModule,
    MatProgressBarModule,
    MatTableModule,
    RouterLink,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; currentLang as lang">
      @if (details.hasValue()) {
        @let d = details.value().dispatch;
        <h2 mat-dialog-title data-testid="dispatch-title">{{ d.subject }}</h2>
        <mat-dialog-content class="content">
          <p class="meta">
            {{
              t('dispatches.sentBy', {
                date: formatInstant(d.sentAt, lang),
                name: d.sentByName ?? '–',
              })
            }}
            @if (d.propertyName) {
              · {{ d.propertyName }}
            }
          </p>
          @if (d.status === 'WITHDRAWN') {
            <p class="withdrawn" data-testid="dispatch-withdrawn">
              {{
                t('dispatches.withdrawnBy', {
                  date: formatInstant(d.withdrawnAt!, lang),
                  name: d.withdrawnByName ?? '–',
                })
              }}
            </p>
          }
          @if (d.tags.length > 0) {
            <mat-chip-set [attr.aria-label]="t('dispatches.fields.tags')">
              @for (tag of d.tags; track tag) {
                <mat-chip>{{ tag }}</mat-chip>
              }
            </mat-chip-set>
          }
          @if (d.note) {
            <p class="note">{{ d.note }}</p>
          }

          <h3>{{ t('dispatches.dialog.documents') }}</h3>
          <ul class="documents">
            @for (doc of details.value().documents; track doc.documentId) {
              <li>
                <button type="button" class="file-link" (click)="open(doc)">
                  {{ doc.fileName }}
                </button>
              </li>
            }
            @if (d.documentsPresent < d.documentsSent) {
              <li class="hint" data-testid="dispatch-documents-deleted">
                {{
                  t('dispatches.documentsDeleted', { count: d.documentsSent - d.documentsPresent })
                }}
              </li>
            }
          </ul>

          <h3>
            {{ t('dispatches.readState', { read: d.readers, total: d.recipients }) }}
          </h3>
          @if (currentUser.canSeePersonalData()) {
            <table
              mat-table
              class="table"
              [dataSource]="details.value().recipients"
              data-testid="dispatch-recipient-table"
            >
              <ng-container matColumnDef="name">
                <th mat-header-cell *matHeaderCellDef>{{ t('dispatches.fields.recipient') }}</th>
                <td mat-cell *matCellDef="let r">
                  <a [routerLink]="['/contacts', r.contactId]" mat-dialog-close>{{ r.name }}</a>
                  @if (r.leaseReference) {
                    <div class="hint">{{ r.leaseReference }}</div>
                  }
                </td>
              </ng-container>
              <ng-container matColumnDef="notice">
                <th mat-header-cell *matHeaderCellDef>{{ t('dispatches.fields.notice') }}</th>
                <td mat-cell *matCellDef="let r">
                  @if (!r.portalAccess) {
                    {{ t('dispatches.noPortalAccess') }}
                  } @else if (r.notifiedAt) {
                    {{ formatInstant(r.notifiedAt, lang) }}
                  } @else {
                    {{ t('dispatches.notNotified') }}
                  }
                </td>
              </ng-container>
              <ng-container matColumnDef="read">
                <th mat-header-cell *matHeaderCellDef>{{ t('dispatches.fields.readAt') }}</th>
                <td
                  mat-cell
                  *matCellDef="let r"
                  [attr.data-testid]="'dispatch-read-' + r.contactId"
                >
                  {{ r.readAt ? formatInstant(r.readAt, lang) : t('dispatches.notRead') }}
                </td>
              </ng-container>
              <tr mat-header-row *matHeaderRowDef="columns"></tr>
              <tr mat-row *matRowDef="let r; columns: columns"></tr>
            </table>
          } @else {
            <p class="hint">{{ t('dispatches.namesHidden') }}</p>
          }
          <p class="hint legal">{{ t('dispatches.readHint') }}</p>
        </mat-dialog-content>
        <mat-dialog-actions align="end">
          @if (d.status === 'ACTIVE' && currentUser.canInvitePortal()) {
            <button
              matButton
              type="button"
              class="danger"
              [disabled]="busy()"
              data-testid="dispatch-withdraw"
              (click)="withdraw(d.id, d.version)"
            >
              <mat-icon>undo</mat-icon>
              {{ t('dispatches.withdraw.action') }}
            </button>
          }
          <button matButton type="button" [mat-dialog-close]="changed()">
            {{ t('dispatches.close') }}
          </button>
        </mat-dialog-actions>
      } @else {
        <mat-dialog-content>
          @if (details.error()) {
            <ot-notice tone="error" role="alert">{{ t('common.errors.loadFailed') }}</ot-notice>
          } @else {
            <mat-progress-bar mode="indeterminate" />
          }
        </mat-dialog-content>
      }
    </ng-container>
  `,
  styles: `
    .content {
      min-width: min(40rem, 80vw);
    }
    h3 {
      margin: var(--ot-space-4) 0 var(--ot-space-1);
      font: var(--mat-sys-title-small);
    }
    .meta,
    .hint {
      color: var(--mat-sys-on-surface-variant);
    }
    .withdrawn,
    .note {
      white-space: pre-line;
    }
    .documents {
      padding-left: 1.25rem;
    }
    .file-link {
      background: none;
      border: none;
      padding: 0;
      color: var(--mat-sys-primary);
      cursor: pointer;
      text-align: left;
      font: inherit;
      text-decoration: underline;
    }
    .table {
      width: 100%;
    }
    .legal {
      margin-top: var(--ot-space-4);
      font: var(--mat-sys-body-small);
    }
    .danger {
      color: var(--mat-sys-error);
    }
  `,
})
export class DispatchDetailDialog {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly feedback = inject(SaveFeedback);
  private readonly notify = inject(Notify);
  private readonly transloco = inject(TranslocoService);
  protected readonly currentUser = inject(CurrentUserService);
  private readonly id = inject<number>(MAT_DIALOG_DATA);

  protected readonly details = resource({
    loader: () => this.api.invoke(getDispatch, { id: this.id }),
  });
  protected readonly busy = signal(false);
  protected readonly changed = signal(false);
  protected readonly columns = ['name', 'notice', 'read'];
  protected readonly formatInstant = formatInstant;

  protected async withdraw(id: number, version: number): Promise<void> {
    const confirmed = await confirm(this.dialog, {
      titleKey: 'dispatches.withdraw.title',
      messageKey: 'dispatches.withdraw.message',
      confirmKey: 'dispatches.withdraw.action',
    });
    if (!confirmed) {
      return;
    }
    this.busy.set(true);
    try {
      await this.api.invoke(withdrawDispatch, { id, body: { version } });
      this.feedback.saved();
      this.changed.set(true);
      this.details.reload();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.details.reload());
    } finally {
      this.busy.set(false);
    }
  }

  protected async open(document: DispatchDocumentResponse): Promise<void> {
    try {
      const content = await this.api.invoke(downloadDocument, { id: document.documentId });
      saveFile(new Blob([content], { type: document.mimeType }), document.fileName);
    } catch {
      this.notify.error(this.transloco.translate('common.errors.loadFailed'));
    }
  }
}
