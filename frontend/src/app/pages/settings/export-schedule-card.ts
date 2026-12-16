import {
  ChangeDetectionStrategy,
  Component,
  inject,
  input,
  output,
  resource,
  signal,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';

import { Api, ExportScheduleResponse, getExportSchedule, runExportSchedule } from '../../api';
import { dialogSize } from '../../core/dialog/dialog-size';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { formatDateTime } from '../../core/format';
import { Notice } from '../../core/layout/notice';
import { DESKTOP } from '../../core/runtime-config';
import { HelpLink } from '../../help/help-link';
import { ExportScheduleDialog } from './export-schedule-dialog';

/**
 * The automatic export into the folder of the installation (requirement 206): what is set, when the next one is due and
 * what is wrong with the folder. The folder itself is set by the operator (server) or in the menu of the desktop app.
 */
@Component({
  selector: 'ot-export-schedule-card',
  imports: [HelpLink, MatButtonModule, MatIconModule, Notice, TranslocoDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (schedule.hasValue()) {
      @let s = schedule.value();
      <div data-testid="export-schedule" *transloco="let t; read: 'transfer.schedule'">
        <h3>
          {{ t('title') }}
          <ot-help-link chapter="organization-settings" anchor="automatic-export" />
        </h3>
        @if (s.folder === 'NOT_SET') {
          <p class="hint" data-testid="export-schedule-no-folder">
            {{ t(desktop ? 'noFolderDesktop' : 'noFolder') }}
          </p>
        } @else {
          @if (s.folder !== 'READY') {
            <ot-notice tone="warning" data-testid="export-schedule-folder-problem">
              {{ t('folderProblems.' + s.folder, { folder: s.folderPath ?? '' }) }}
            </ot-notice>
          }
          @if (s.enabled) {
            <dl class="facts" data-testid="export-schedule-facts">
              <dt>{{ t('frequency') }}</dt>
              <dd>{{ t('frequencies.' + s.frequency) }}</dd>
              <dt>{{ t('nextRun') }}</dt>
              <dd data-testid="export-schedule-next">{{ dateTime(s.nextRun) }}</dd>
              <dt>{{ t('folder') }}</dt>
              <dd class="path">{{ s.folderPath }}</dd>
              <dt>{{ t('content') }}</dt>
              <dd>{{ t(s.includeDocuments ? 'withDocuments' : 'withoutDocuments') }}</dd>
              <dt>{{ t('keep') }}</dt>
              <dd>{{ s.keep }}</dd>
              <dt>{{ t('protection') }}</dt>
              <dd>{{ t(s.passwordSet ? 'withPassword' : 'withoutPassword') }}</dd>
            </dl>
          } @else {
            <p class="hint">{{ t('off', { folder: s.folderPath ?? '' }) }}</p>
          }
          <div class="actions">
            <button
              matButton="outlined"
              type="button"
              data-testid="export-schedule-edit"
              (click)="edit(s)"
            >
              <mat-icon>schedule</mat-icon>{{ t(s.enabled ? 'edit' : 'setUp') }}
            </button>
            @if (s.enabled) {
              <button
                matButton
                type="button"
                data-testid="export-schedule-run"
                [disabled]="busy() || running() || s.folder !== 'READY'"
                (click)="run()"
              >
                {{ t('run') }}
              </button>
            }
          </div>
        }
      </div>
    }
  `,
  styles: `
    .hint,
    dt {
      color: var(--mat-sys-on-surface-variant);
    }
    .hint {
      max-width: 48rem;
    }
    .facts {
      display: grid;
      grid-template-columns: max-content 1fr;
      gap: var(--ot-space-1) var(--ot-space-4);
      margin: 0 0 var(--ot-space-2);
    }
    dd {
      margin: 0;
    }
    .path {
      overflow-wrap: anywhere;
    }
    .actions {
      display: flex;
      flex-wrap: wrap;
      gap: var(--ot-space-2);
    }
  `,
})
export class ExportScheduleCard {
  /** Whether an export or import is running; only one at a time. */
  readonly running = input(false);
  /** An export may have been started. */
  readonly started = output<void>();

  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly feedback = inject(SaveFeedback);
  private readonly transloco = inject(TranslocoService);
  protected readonly desktop = inject(DESKTOP);

  protected readonly schedule = resource({ loader: () => this.api.invoke(getExportSchedule) });
  protected readonly busy = signal(false);

  reload(): void {
    this.schedule.reload();
  }

  protected async edit(schedule: ExportScheduleResponse): Promise<void> {
    const ref = this.dialog.open<ExportScheduleDialog, ExportScheduleResponse, boolean>(
      ExportScheduleDialog,
      { ...dialogSize('s'), data: schedule },
    );
    if (await firstValueFrom(ref.afterClosed())) {
      this.reload();
      this.started.emit();
    }
  }

  protected async run(): Promise<void> {
    this.busy.set(true);
    try {
      await this.api.invoke(runExportSchedule);
      this.started.emit();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.reload());
      this.reload();
    } finally {
      this.busy.set(false);
    }
  }

  protected dateTime(value: string | null | undefined): string {
    return formatDateTime(value, this.transloco.getActiveLang());
  }
}
