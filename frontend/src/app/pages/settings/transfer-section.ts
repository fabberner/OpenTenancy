import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  effect,
  inject,
  resource,
  signal,
  untracked,
  viewChild,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';

import {
  Api,
  TransferResponse,
  downloadExport,
  listTransfers,
  requestExport,
  requestImport,
} from '../../api';
import { confirm } from '../../core/dialog/confirm-dialog';
import { dialogSize } from '../../core/dialog/dialog-size';
import { isProtectedZip } from '../../core/files/protected-zip';
import { saveFile } from '../../core/files/save-file';
import { formatDateTime } from '../../core/format';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { Notice } from '../../core/layout/notice';
import { Status } from '../../core/status/status';
import { ExportPasswordDialog } from './export-password-dialog';
import { ExportScheduleCard } from './export-schedule-card';
import { TransferRemark, transferRemarks } from './transfer-remarks';

/**
 * The full export and import of the organization (requirement 155, ADR-048), for administrators: start an export and
 * download it for 24 hours; import an export while the organization has no data; the automatic export into a folder
 * (requirement 206). Running transfers are polled.
 */
@Component({
  selector: 'ot-transfer-section',
  imports: [ExportScheduleCard, Notice, Status, MatButtonModule, MatIconModule, TranslocoDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="transfer" data-testid="transfer-section" *transloco="let t; read: 'transfer'">
      <h2 id="data">{{ t('title') }}</h2>
      <p class="hint">{{ t('hint') }}</p>
      <div class="actions">
        <button
          matButton="outlined"
          type="button"
          data-testid="transfer-export"
          [disabled]="busy() || running()"
          (click)="exportAll()"
        >
          <mat-icon>archive</mat-icon>{{ t('export') }}
        </button>
        @if (overview.hasValue() && overview.value().importPossible) {
          <button
            matButton="outlined"
            type="button"
            data-testid="transfer-import"
            [disabled]="busy() || running()"
            (click)="file.click()"
          >
            <mat-icon>unarchive</mat-icon>{{ t('import') }}
          </button>
          <input
            #file
            hidden
            type="file"
            accept=".zip,application/zip"
            data-testid="transfer-import-file"
            (change)="importFile(file)"
          />
        }
      </div>
      @if (overview.hasValue() && overview.value().transfers.length > 0) {
        <ul class="transfers" data-testid="transfer-list">
          @for (x of overview.value().transfers; track x.id) {
            <li [attr.data-testid]="'transfer-' + x.id">
              <mat-icon>{{ icons[x.kind] }}</mat-icon>
              <span class="what">
                {{ t('kinds.' + x.kind) }} · {{ dateTime(x.createdAt) }}
                @if (x.startedByName) {
                  · {{ x.startedByName }}
                }
              </span>
              <ot-status [value]="x.status" [hint]="t('statusHints.' + x.status)">
                {{ t('statuses.' + x.status) }}
                @if (x.status === 'DONE') {
                  · {{ t('rows', { count: rows(x) }) }}
                  @if (downloadOnly(x); as files) {
                    <span [attr.data-testid]="'transfer-download-only-' + x.id">
                      · {{ t('downloadOnly', { count: files }) }}
                    </span>
                  }
                }
                @if (x.problem) {
                  · {{ t('problems.' + x.problem) }}
                }
              </ot-status>
              @if (x.status === 'DONE' && remarks(x).length > 0) {
                <ot-notice
                  class="remarks"
                  tone="warning"
                  [attr.data-testid]="'transfer-remarks-' + x.id"
                >
                  @for (remark of remarks(x); track remark.key) {
                    <p>{{ t(remark.key, remark.params) }}</p>
                  }
                </ot-notice>
              }
              @if (x.fileName) {
                <span class="hint file">{{ x.fileName }}</span>
              }
              @if (x.downloadable) {
                <button
                  matButton
                  type="button"
                  [attr.data-testid]="'transfer-download-' + x.id"
                  (click)="download(x)"
                >
                  <mat-icon>download</mat-icon>{{ t('download') }}
                </button>
                <span class="hint">{{ t('until', { date: dateTime(x.expiresAt) }) }}</span>
              }
            </li>
          }
        </ul>
      }
      <ot-export-schedule-card [running]="running()" (started)="overview.reload()" />
    </section>
  `,
  styles: `
    .hint {
      color: var(--mat-sys-on-surface-variant);
      max-width: 48rem;
    }
    .file {
      overflow-wrap: anywhere;
    }
    .remarks {
      flex-basis: 100%;
    }
    .remarks p {
      margin: 0;
    }
    .actions {
      display: flex;
      flex-wrap: wrap;
      gap: var(--ot-space-2);
    }
    .transfers {
      list-style: none;
      margin: var(--ot-space-3) 0 0;
      padding: 0;
      display: flex;
      flex-direction: column;
      gap: 6px;
    }
    .transfers li {
      display: flex;
      align-items: center;
      flex-wrap: wrap;
      gap: var(--ot-space-2);
    }
  `,
})
export class TransferSection {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly feedback = inject(SaveFeedback);
  private readonly transloco = inject(TranslocoService);

  protected readonly overview = resource({ loader: () => this.api.invoke(listTransfers) });
  protected readonly busy = signal(false);
  protected readonly running = signal(false);
  protected readonly icons: Readonly<Record<TransferResponse['kind'], string>> = {
    EXPORT: 'archive',
    IMPORT: 'unarchive',
    AUTOMATIC: 'schedule',
  };
  private readonly schedule = viewChild(ExportScheduleCard);

  constructor() {
    // While an export or import runs, the list is refreshed every 3 seconds.
    let timer: ReturnType<typeof setTimeout> | undefined;
    effect(() => {
      const transfers = this.overview.hasValue() ? this.overview.value().transfers : [];
      const active = transfers.some((x) => x.status === 'QUEUED' || x.status === 'RUNNING');
      if (untracked(this.running) && !active) {
        // The next time depends on how the last export went.
        untracked(this.schedule)?.reload();
      }
      this.running.set(active);
      clearTimeout(timer);
      if (active) {
        timer = setTimeout(() => this.overview.reload(), 3000);
      }
    });
    inject(DestroyRef).onDestroy(() => clearTimeout(timer));
  }

  protected async exportAll(): Promise<void> {
    await this.run(async () => {
      await this.api.invoke(requestExport);
      this.overview.reload();
    });
  }

  protected async importFile(input: HTMLInputElement): Promise<void> {
    const file = input.files?.[0];
    input.value = '';
    if (
      !file ||
      !(await confirm(this.dialog, {
        titleKey: 'transfer.importTitle',
        messageKey: 'transfer.importMessage',
        messageParams: { file: file.name },
        confirmKey: 'transfer.import',
      }))
    ) {
      return;
    }
    let password: string | undefined;
    if (await isProtectedZip(file)) {
      const ref = this.dialog.open<ExportPasswordDialog, void, string>(
        ExportPasswordDialog,
        dialogSize('s'),
      );
      password = await firstValueFrom(ref.afterClosed());
      if (!password) {
        return;
      }
    }
    await this.run(async () => {
      await this.api.invoke(requestImport, {
        body: file,
        ...(password ? { 'X-Export-Password': password } : {}),
      });
      this.overview.reload();
    });
  }

  protected async download(transfer: TransferResponse): Promise<void> {
    await this.run(async () => {
      const content = await this.api.invoke(downloadExport, { id: transfer.id });
      saveFile(content, `opentenancy-export-${transfer.id}.zip`);
    });
  }

  protected rows(transfer: TransferResponse): number {
    return Object.entries(transfer.counts)
      .filter(([table]) => !table.includes('.'))
      .reduce((sum, [, count]) => sum + count, 0);
  }

  /** Imported documents whose content is no allowed file type, kept as download only (decision 545). */
  protected downloadOnly(transfer: TransferResponse): number {
    return transfer.counts['document.downloadOnly'] ?? 0;
  }

  /** What an export or import could not take along (requirement 210). */
  protected remarks(transfer: TransferResponse): readonly TransferRemark[] {
    return transferRemarks(transfer.counts);
  }

  protected dateTime(value: string | null | undefined): string {
    return formatDateTime(value, this.transloco.getActiveLang());
  }

  private async run(action: () => Promise<void>): Promise<void> {
    this.busy.set(true);
    try {
      await action();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.overview.reload());
    } finally {
      this.busy.set(false);
    }
  }
}
