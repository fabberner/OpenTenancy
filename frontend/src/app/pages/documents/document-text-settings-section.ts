import { ChangeDetectionStrategy, Component, inject, resource } from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import { Api, getDocumentTextProgress } from '../../api';
import { formatDateTime } from '../../core/format';
import { HelpLink } from '../../help/help-link';
import { Notice } from '../../core/layout/notice';

/**
 * The full-text search of documents in the organization settings (requirements 167, 168), for administrators: how
 * many documents are read, which failed, and whether this installation recognizes text in scans.
 */
@Component({
  selector: 'ot-document-text-settings-section',
  imports: [Notice, HelpLink, MatIconModule, MatProgressBarModule, TranslocoDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section
      data-testid="document-text-settings"
      *transloco="let t; read: 'documents.text.settings'"
    >
      <h2 id="full-text">
        {{ t('title') }}
        <ot-help-link chapter="documents" anchor="full-text" />
      </h2>
      <p class="hint">{{ t('hint') }}</p>
      @if (progress.hasValue() && progress.value(); as p) {
        @if (p.working > 0) {
          <p data-testid="document-text-progress">
            {{ t('progress', { done: p.done + p.failed, total: p.total - p.skipped }) }}
          </p>
          <mat-progress-bar
            mode="determinate"
            [value]="(100 * (p.done + p.failed)) / Math.max(1, p.total - p.skipped)"
          />
        } @else {
          <p data-testid="document-text-progress">{{ t('allRead', { count: p.done }) }}</p>
        }
        @if (p.failed > 0) {
          <ot-notice tone="warning" data-testid="document-text-failed-count">
            {{ t('failed', { count: p.failed }) }}
          </ot-notice>
        }
        <p class="state" data-testid="document-text-ocr">
          <mat-icon>{{ p.ocrAvailable ? 'document_scanner' : 'info' }}</mat-icon>
          <span>{{ p.ocrAvailable ? t('ocrAvailable') : t('ocrMissing') }}</span>
        </p>
        @if (p.ocrUnreachableSince; as since) {
          <ot-notice tone="warning" role="status" data-testid="document-text-ocr-unreachable">
            {{ t('ocrUnreachable', { since: dateTime(since) }) }}
          </ot-notice>
        }
      }
    </section>
  `,
  styles: `
    .state {
      display: flex;
      align-items: center;
      gap: var(--ot-space-2);
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class DocumentTextSettingsSection {
  private readonly api = inject(Api);
  private readonly transloco = inject(TranslocoService);
  protected readonly Math = Math;
  protected readonly progress = resource({
    loader: () => this.api.invoke(getDocumentTextProgress),
  });

  protected dateTime(value: string): string {
    return formatDateTime(value, this.transloco.getActiveLang());
  }
}
