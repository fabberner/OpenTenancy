import { ChangeDetectionStrategy, Component, computed, inject, resource } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';

import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import { Api, BackupStatusResponse, getBackupStatus } from '../../api';
import { formatDate, formatDateTime, formatDecimal } from '../../core/format';
import { HelpLink } from '../../help/help-link';
import { DEVICE_SETUP_PATH, deviceSetupAvailable } from '../../core/pwa/device-setup';
import { Notice } from '../../core/layout/notice';
import { EmptyState } from '../../core/layout/empty-state';
import { PageHeader } from '../../core/layout/page-header';

type Level = BackupStatusResponse['level'];

/** Sizes in bytes as B, KB, MB, GB or TB with one decimal (1 KB = 1024 B). */
export function formatBytes(value: number | null | undefined, language: string): string {
  if (value == null) {
    return '–';
  }
  const units = ['B', 'KB', 'MB', 'GB', 'TB'];
  let size = value;
  let unit = 0;
  while (size >= 1024 && unit < units.length - 1) {
    size /= 1024;
    unit++;
  }
  return `${formatDecimal(size, language, unit === 0 ? 0 : 1)} ${units[unit]}`;
}

/** How long ago, in minutes, hours or days; null without a time. */
export function ago(
  value: string | null | undefined,
  now: Date,
): { key: string; count: number } | null {
  if (!value) {
    return null;
  }
  const minutes = Math.max(0, Math.round((now.getTime() - new Date(value).getTime()) / 60_000));
  if (minutes < 60) {
    return { key: minutes === 1 ? 'backup.ago.minute' : 'backup.ago.minutes', count: minutes };
  }
  const hours = Math.round(minutes / 60);
  if (hours < 48) {
    return { key: hours === 1 ? 'backup.ago.hour' : 'backup.ago.hours', count: hours };
  }
  return { key: 'backup.ago.days', count: Math.round(hours / 24) };
}

/**
 * Settings › Backup (requirement 083): whether the data of the self-hosted installation is safe – a traffic light,
 * the open problems with what to do, and the cards database backup, restore test, documents, storage and version.
 * Administrators only; nothing can be started here.
 */
@Component({
  selector: 'ot-backup-status-page',
  imports: [
    PageHeader,
    EmptyState,
    Notice,
    HelpLink,
    MatButtonModule,
    MatCardModule,
    MatIconModule,
    MatProgressBarModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      <ot-page-header>
        <div class="ot-title">
          <h1>{{ t('backup.title') }}</h1>
          <ot-help-link chapter="installation-and-operation" anchor="backup-status" />
        </div>
      </ot-page-header>
      @if (status.isLoading()) {
        <mat-progress-bar mode="indeterminate" />
      }
      @if (status.error()) {
        <ot-notice tone="error" role="alert">{{ t('backup.loadFailed') }}</ot-notice>
      }
      @if (status.hasValue()) {
        @let s = status.value();
        @if (!s.monitored) {
          <mat-card appearance="outlined" data-testid="backup-development">
            <mat-card-content>
              <p>{{ t('backup.development') }}</p>
              <p class="hint">{{ t('backup.version', { version: s.version }) }}</p>
            </mat-card-content>
          </mat-card>
        } @else {
          <div
            class="light"
            [class]="'light level-' + s.level"
            data-testid="backup-level"
            [attr.data-level]="s.level"
          >
            <mat-icon>{{ icon(s.level) }}</mat-icon>
            <span>{{ t('backup.level.' + s.level) }}</span>
          </div>

          @if (s.problems.length > 0) {
            <section class="problems" data-testid="backup-problems">
              <h2>{{ t('backup.whatToDo') }}</h2>
              @for (p of s.problems; track p.code) {
                <div class="problem" [attr.data-testid]="'backup-problem-' + p.code">
                  <mat-icon [class]="'level-' + p.level">{{ icon(p.level) }}</mat-icon>
                  <div>
                    <strong>{{ t('backup.problems.' + p.code + '.title') }}</strong>
                    @if (p.since) {
                      <span class="hint">
                        – {{ t('backup.since', { time: dateTime(p.since) }) }}</span
                      >
                    }
                    <p>{{ t('backup.problems.' + p.code + '.action') }}</p>
                  </div>
                </div>
              }
              <ot-help-link chapter="installation-and-operation" anchor="backup-problems" />
            </section>
          }

          <div class="cards">
            <mat-card appearance="outlined" data-testid="backup-card-database">
              <mat-card-header>
                <mat-card-title>{{ t('backup.database.title') }}</mat-card-title>
              </mat-card-header>
              <mat-card-content>
                <dl>
                  <dt>{{ t('backup.database.full') }}</dt>
                  <dd>{{ backupText(s.fullBackup) }}</dd>
                  <dt>{{ t('backup.database.diff') }}</dt>
                  <dd>{{ backupText(s.diffBackup) }}</dd>
                  <dt>{{ t('backup.database.wal') }}</dt>
                  <dd data-testid="backup-wal">{{ agoText(s.walArchivedAt) }}</dd>
                </dl>
              </mat-card-content>
            </mat-card>

            <mat-card appearance="outlined" data-testid="backup-card-restore-test">
              <mat-card-header>
                <mat-card-title>{{ t('backup.restoreTest.title') }}</mat-card-title>
              </mat-card-header>
              <mat-card-content>
                @if (s.restoreTest; as test) {
                  <p>
                    <mat-icon [class]="test.ok ? 'level-GREEN' : 'level-RED'">{{
                      test.ok ? 'check_circle' : 'error'
                    }}</mat-icon>
                    {{
                      t(test.ok ? 'backup.restoreTest.ok' : 'backup.restoreTest.failed', {
                        date: dateTime(test.at),
                      })
                    }}
                  </p>
                  <p class="hint">
                    {{
                      t('backup.restoreTest.checks', {
                        ok: passed(test.checks),
                        all: test.checks.length,
                      })
                    }}
                  </p>
                } @else {
                  <ot-empty-state [text]="t('backup.restoreTest.none')" />
                }
                @if (s.nextRestoreTest) {
                  <p class="hint">
                    {{ t('backup.restoreTest.next', { date: date(s.nextRestoreTest) }) }}
                  </p>
                }
              </mat-card-content>
            </mat-card>

            <mat-card appearance="outlined" data-testid="backup-card-documents">
              <mat-card-header>
                <mat-card-title>{{ t('backup.documents.title') }}</mat-card-title>
              </mat-card-header>
              <mat-card-content>
                @if (s.documents; as d) {
                  <p>{{ t('backup.documents.last', { time: agoText(d.lastCopyAt) }) }}</p>
                  <p class="hint">{{ t('backup.documents.files', { count: d.files ?? 0 }) }}</p>
                } @else {
                  <ot-empty-state [text]="t('backup.documents.none')" />
                }
              </mat-card-content>
            </mat-card>

            <mat-card appearance="outlined" data-testid="backup-card-storage">
              <mat-card-header>
                <mat-card-title>{{ t('backup.storage.title') }}</mat-card-title>
              </mat-card-header>
              <mat-card-content>
                @if (s.disk; as disk) {
                  <div
                    class="disk"
                    role="meter"
                    aria-valuemin="0"
                    aria-valuemax="100"
                    [attr.aria-valuenow]="disk.usedPercent ?? 0"
                    [attr.aria-label]="t('backup.storage.used', { percent: disk.usedPercent ?? 0 })"
                  >
                    <div
                      [class]="'used level-' + diskLevel(disk.usedPercent)"
                      [style.width.%]="disk.usedPercent ?? 0"
                    ></div>
                  </div>
                  <p>
                    {{
                      t('backup.storage.free', {
                        free: bytes(disk.freeBytes),
                        total: bytes(disk.totalBytes),
                      })
                    }}
                  </p>
                }
                <p>
                  {{
                    t('backup.storage.target', {
                      target: t('backup.targets.' + (s.target ?? 'none')),
                    })
                  }}
                </p>
                @if (s.oldestRestorePoint) {
                  <p class="hint">
                    {{
                      t('backup.storage.retention', {
                        date: date(s.oldestRestorePoint),
                        count: s.retentionFull ?? 0,
                      })
                    }}
                  </p>
                }
              </mat-card-content>
            </mat-card>

            <!-- Requirement 119: in TLS mode lan, phones and tablets need the installation's root certificate. -->
            @if (deviceSetup.value()) {
              <mat-card appearance="outlined" data-testid="backup-card-devices">
                <mat-card-header>
                  <mat-card-title>{{ t('deviceSetup.title') }}</mat-card-title>
                </mat-card-header>
                <mat-card-content>
                  <p>{{ t('deviceSetup.text') }}</p>
                  <a
                    matButton="outlined"
                    [href]="deviceSetupPath"
                    target="_blank"
                    rel="noopener"
                    data-testid="device-setup-link"
                  >
                    <mat-icon>mobile</mat-icon>
                    {{ t('deviceSetup.open') }}
                  </a>
                </mat-card-content>
              </mat-card>
            }

            <mat-card appearance="outlined" data-testid="backup-card-version">
              <mat-card-header>
                <mat-card-title>{{ t('backup.versionTitle') }}</mat-card-title>
              </mat-card-header>
              <mat-card-content>
                <p data-testid="backup-version">{{ s.version }}</p>
                @if (s.statusUpdatedAt) {
                  <p class="hint">
                    {{ t('backup.updated', { time: agoText(s.statusUpdatedAt) }) }}
                  </p>
                }
              </mat-card-content>
            </mat-card>
          </div>
        }
      }
    </ng-container>
  `,
  styles: `
    .spacer {
      flex: 1;
    }
    .light {
      display: flex;
      align-items: center;
      gap: var(--ot-space-3);
      padding: var(--ot-space-3) var(--ot-space-4);
      border-radius: 8px;
      margin: var(--ot-space-2) 0 var(--ot-space-4);
      font-weight: 500;
    }
    .light.level-GREEN {
      background: var(--ot-tone-success-bg);
    }
    .light.level-YELLOW {
      background: var(--ot-tone-warning-bg);
    }
    .light.level-RED {
      background: color-mix(in srgb, var(--mat-sys-error) 16%, transparent);
    }
    mat-icon.level-GREEN,
    .light.level-GREEN mat-icon {
      color: var(--ot-tone-success-fg);
    }
    mat-icon.level-YELLOW,
    .light.level-YELLOW mat-icon {
      color: var(--ot-tone-warning-fg);
    }
    mat-icon.level-RED,
    .light.level-RED mat-icon {
      color: var(--mat-sys-error);
    }
    .problems {
      margin-bottom: var(--ot-space-4);
    }
    .disk {
      height: 8px;
      border-radius: 4px;
      background: var(--mat-sys-surface-variant);
      overflow: hidden;
      margin-bottom: var(--ot-space-2);
    }
    .disk .used {
      height: 100%;
      background: var(--ot-tone-success-fg);
    }
    .disk .used.level-YELLOW {
      background: var(--ot-tone-warning-fg);
    }
    .disk .used.level-RED {
      background: var(--mat-sys-error);
    }
    .problem {
      display: flex;
      gap: var(--ot-space-3);
      align-items: flex-start;
    }
    .problem p {
      margin: var(--ot-space-1) 0 var(--ot-space-3);
    }
    .cards {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(280px, 1fr));
      gap: var(--ot-space-4);
    }
    dl {
      display: grid;
      grid-template-columns: auto 1fr;
      gap: var(--ot-space-1) var(--ot-space-3);
      margin: 0;
    }
    dt {
      color: var(--mat-sys-on-surface-variant);
    }
    dd {
      margin: 0;
    }
    mat-card-content p mat-icon {
      vertical-align: middle;
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class BackupStatusPage {
  private readonly api = inject(Api);
  private readonly transloco = inject(TranslocoService);

  protected readonly status = resource({
    loader: () => this.api.invoke(getBackupStatus),
  });
  /** Requirement 119: only installations in TLS mode lan offer the page for phones and tablets. */
  protected readonly deviceSetup = resource({ loader: () => deviceSetupAvailable() });
  protected readonly deviceSetupPath = DEVICE_SETUP_PATH;

  private readonly language = computed(() => this.transloco.getActiveLang());

  protected icon(level: Level): string {
    return level === 'GREEN' ? 'check_circle' : level === 'YELLOW' ? 'warning' : 'error';
  }

  protected diskLevel(used: number | null | undefined): Level {
    if (used == null || used <= 85) {
      return 'GREEN';
    }
    return used > 95 ? 'RED' : 'YELLOW';
  }

  protected passed(checks: { ok: boolean }[]): number {
    return checks.filter((c) => c.ok).length;
  }

  protected date(value: string | null | undefined): string {
    return formatDate(value?.substring(0, 10), this.language());
  }

  protected dateTime(value: string | null | undefined): string {
    return formatDateTime(value, this.language());
  }

  protected bytes(value: number | null | undefined): string {
    return formatBytes(value, this.language());
  }

  protected agoText(value: string | null | undefined): string {
    const a = ago(value, new Date());
    return a ? this.transloco.translate(a.key, { count: a.count }) : '–';
  }

  protected backupText(
    backup: { at?: string; sizeBytes?: number; ok: boolean } | null | undefined,
  ): string {
    if (!backup?.at) {
      return this.transloco.translate('backup.database.none');
    }
    const text = this.transloco.translate('backup.database.entry', {
      time: this.dateTime(backup.at),
      size: this.bytes(backup.sizeBytes),
    });
    return backup.ok ? text : `${text} – ${this.transloco.translate('backup.database.lastFailed')}`;
  }
}
