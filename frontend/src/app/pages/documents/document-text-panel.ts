import { Clipboard } from '@angular/cdk/clipboard';
import { ChangeDetectionStrategy, Component, inject, input, resource, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatExpansionModule } from '@angular/material/expansion';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import { Api, DocumentTextResponse, getDocumentText, retryDocumentText } from '../../api';

/** Where the text of a document is in its processing (requirements 167, 168). */
export type DocumentTextStatus = DocumentTextResponse['status'];
import { CurrentUserService } from '../../core/auth/current-user.service';
import { Notify } from '../../core/notify';
import { EmptyState } from '../../core/layout/empty-state';

/** Still waiting for or in processing (requirements 167, 168). */
export function textWorking(status: DocumentTextStatus | undefined | null): boolean {
  return status === 'PENDING' || status === 'OCR_PENDING' || status === 'OCR_RUNNING';
}

/**
 * The text of a document (requirement 167, decision 444): collapsed, read-only, with "Copy"; loaded when opened. While
 * the text is read it says so; a failed document offers "Try again" to users who may change documents.
 */
@Component({
  selector: 'ot-document-text-panel',
  imports: [
    EmptyState,
    MatButtonModule,
    MatExpansionModule,
    MatIconModule,
    MatProgressBarModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; read: 'documents.text'">
      <mat-expansion-panel
        class="panel"
        data-testid="document-text-panel"
        (opened)="opened.set(true)"
      >
        <mat-expansion-panel-header>
          <mat-panel-title>{{ t('title') }}</mat-panel-title>
          <mat-panel-description data-testid="document-text-status">
            {{ t('status.' + (text.hasValue() ? text.value().status : status())) }}
          </mat-panel-description>
        </mat-expansion-panel-header>
        @if (text.isLoading()) {
          <mat-progress-bar mode="indeterminate" />
        }
        @if (text.hasValue() && text.value(); as value) {
          @if (value.status === 'FAILED') {
            <p class="hint" data-testid="document-text-failed">{{ t('failed') }}</p>
            @if (currentUser.canEditMasterData()) {
              <button
                matButton="outlined"
                type="button"
                data-testid="document-text-retry"
                [disabled]="retrying()"
                (click)="retry()"
              >
                <mat-icon>refresh</mat-icon>{{ t('retry') }}
              </button>
            }
          } @else if (working(value.status)) {
            <p class="hint">{{ t('working') }}</p>
          } @else if (value.content) {
            <pre class="content" data-testid="document-text-content">{{ value.content }}</pre>
            <div class="actions">
              @if (value.truncated) {
                <span class="hint">{{ t('truncated') }}</span>
              }
              <button
                matButton
                type="button"
                data-testid="document-text-copy"
                (click)="copy(value.content)"
              >
                <mat-icon>content_copy</mat-icon>{{ t('copy') }}
              </button>
            </div>
          } @else {
            <ot-empty-state [text]="t('empty')" data-testid="document-text-empty" />
          }
        }
        @if (text.error()) {
          <p class="hint" role="alert">{{ t('loadFailed') }}</p>
        }
      </mat-expansion-panel>
    </ng-container>
  `,
  styles: `
    .panel {
      margin-top: var(--ot-space-2);
    }
    .content {
      max-height: 16rem;
      overflow: auto;
      white-space: pre-wrap;
      overflow-wrap: anywhere;
      font: var(--mat-sys-body-small);
      margin: 0;
      padding: var(--ot-space-2);
      border-radius: 8px;
      background: var(--mat-sys-surface-container);
    }
    .actions {
      display: flex;
      align-items: center;
      justify-content: flex-end;
      gap: var(--ot-space-2);
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
    }
  `,
})
export class DocumentTextPanel {
  private readonly api = inject(Api);
  private readonly clipboard = inject(Clipboard);
  private readonly notify = inject(Notify);
  private readonly transloco = inject(TranslocoService);
  protected readonly currentUser = inject(CurrentUserService);

  readonly documentId = input.required<number>();
  readonly status = input<DocumentTextStatus>('PENDING');

  protected readonly opened = signal(false);
  protected readonly retrying = signal(false);
  protected readonly working = textWorking;
  protected readonly text = resource({
    params: () => (this.opened() ? { id: this.documentId() } : undefined),
    loader: ({ params }) => this.api.invoke(getDocumentText, { id: params.id }),
  });

  protected copy(content: string): void {
    this.clipboard.copy(content);
    this.notify.confirm(this.transloco.translate('documents.text.copied'));
  }

  protected async retry(): Promise<void> {
    this.retrying.set(true);
    try {
      await this.api.invoke(retryDocumentText, { id: this.documentId() });
      this.text.reload();
    } catch {
      this.notify.error(this.transloco.translate('common.errors.saveFailed'));
    } finally {
      this.retrying.set(false);
    }
  }
}
