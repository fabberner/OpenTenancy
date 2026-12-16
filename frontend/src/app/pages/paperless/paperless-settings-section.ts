import { ChangeDetectionStrategy, Component, inject, resource, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';

import {
  Api,
  PaperlessConnectionResponse,
  PaperlessExportResponse,
  checkPaperlessConnection,
  getPaperlessConnection,
} from '../../api';
import { problemOf } from '../../core/forms/problem';
import { formatDateTime } from '../../core/format';
import { HelpLink } from '../../help/help-link';
import { PaperlessStatus } from './paperless-status';
import { PaperlessExportDialog, PaperlessExportDialogData } from './paperless-export-dialog';
import { PaperlessExportProgress, PaperlessExportTracker } from './paperless-export-progress';
import {
  PaperlessConnectionDialog,
  PaperlessConnectionDialogResult,
} from './paperless-connection-dialog';
import { dialogSize } from '../../core/dialog/dialog-size';
import { Notice } from '../../core/layout/notice';

/**
 * The optional Paperless-ngx connection of the organization (requirement 163, decision 420), for administrators:
 * connect, check, change, remove.
 */
@Component({
  selector: 'ot-paperless-settings-section',
  imports: [
    Notice,
    HelpLink,
    MatButtonModule,
    MatIconModule,
    PaperlessExportProgress,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section data-testid="paperless-settings" *transloco="let t; read: 'paperless.settings'">
      <h2 id="paperless">
        {{ t('title') }}
        <ot-help-link chapter="paperless" anchor="connect" />
      </h2>
      <p class="hint">{{ t('hint') }}</p>
      @if (connection(); as c) {
        @if (c.connected) {
          <p class="state" data-testid="paperless-state">
            <mat-icon>{{ c.lastProblem ? 'error' : 'link' }}</mat-icon>
            <span>
              {{ c.baseUrl }}
              <span class="hint">
                @if (c.lastProblem) {
                  · {{ t('problem.' + c.lastProblem) }}
                } @else if (c.serverVersion) {
                  · {{ t('version', { version: c.serverVersion }) }}
                }
                @if (c.lastCheckedAt) {
                  · {{ t('lastChecked', { at: dateTime(c.lastCheckedAt) }) }}
                }
              </span>
            </span>
          </p>
          @if (checkProblem(); as p) {
            <ot-notice tone="warning" role="status">{{ t('problem.' + p) }}</ot-notice>
          }
          <div class="actions">
            <button
              matButton="outlined"
              type="button"
              data-testid="paperless-check"
              [disabled]="busy()"
              (click)="checkNow()"
            >
              {{ t('check') }}
            </button>
            <button matButton type="button" data-testid="paperless-edit" (click)="open(c)">
              {{ t('edit') }}
            </button>
          </div>
          <!-- Requirement 169: the bulk export of administrators. -->
          <h3>{{ t('exportTitle') }}</h3>
          <p class="hint">{{ t('exportHint') }}</p>
          <ot-paperless-export-progress />
          <div class="actions">
            <button
              matButton="outlined"
              type="button"
              data-testid="paperless-bulk-export"
              (click)="bulkExport()"
            >
              <mat-icon>drive_folder_upload</mat-icon>{{ t('exportAction') }}
            </button>
          </div>
        } @else {
          <button
            matButton="outlined"
            type="button"
            data-testid="paperless-connect"
            (click)="open(c)"
          >
            <mat-icon>add_link</mat-icon>{{ t('connect') }}
          </button>
        }
      }
    </section>
  `,
  styles: `
    .state {
      display: flex;
      align-items: center;
      gap: var(--ot-space-2);
      overflow-wrap: anywhere;
    }
    .actions {
      display: flex;
      gap: var(--ot-space-2);
      flex-wrap: wrap;
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class PaperlessSettingsSection {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly status = inject(PaperlessStatus);
  private readonly transloco = inject(TranslocoService);
  private readonly tracker = inject(PaperlessExportTracker);

  private readonly loaded = resource({ loader: () => this.api.invoke(getPaperlessConnection) });
  protected readonly connection = () => (this.loaded.hasValue() ? this.loaded.value() : null);
  protected readonly busy = signal(false);
  protected readonly checkProblem = signal<string | null>(null);

  protected dateTime(value: string): string {
    return formatDateTime(value, this.transloco.getActiveLang());
  }

  /** All documents matching filters to Paperless-ngx (administrators, decision 449). */
  protected async bulkExport(): Promise<void> {
    const started = await firstValueFrom(
      this.dialog
        .open<PaperlessExportDialog, PaperlessExportDialogData, PaperlessExportResponse>(
          PaperlessExportDialog,
          { data: { bulk: true }, autoFocus: 'dialog', ...dialogSize('m') },
        )
        .afterClosed(),
    );
    if (started) {
      this.tracker.started(started);
    }
  }

  protected async checkNow(): Promise<void> {
    this.busy.set(true);
    this.checkProblem.set(null);
    try {
      await this.api.invoke(checkPaperlessConnection);
    } catch (error) {
      const code = problemOf(error)?.code ?? 'PAPERLESS_ERROR';
      this.checkProblem.set(code.replace(/^PAPERLESS_/, ''));
    } finally {
      this.busy.set(false);
      this.loaded.reload();
    }
  }

  protected async open(connection: PaperlessConnectionResponse): Promise<void> {
    const result = await firstValueFrom(
      this.dialog
        .open<
          PaperlessConnectionDialog,
          PaperlessConnectionResponse,
          PaperlessConnectionDialogResult
        >(PaperlessConnectionDialog, { data: connection, ...dialogSize('m') })
        .afterClosed(),
    );
    if (result) {
      this.checkProblem.set(null);
      this.loaded.reload();
      this.status.reload();
    }
  }
}
