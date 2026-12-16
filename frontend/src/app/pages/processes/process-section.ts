import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  resource,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { RouterLink } from '@angular/router';
import { TranslocoDirective } from '@jsverse/transloco';
import { EmptyState } from '../../core/layout/empty-state';
import { firstValueFrom } from 'rxjs';

import { Api, ProcessResponse, listProcesses } from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { formatDate } from '../../core/format';
import { HelpLink } from '../../help/help-link';
import { ProcessStartDialog, ProcessStartDialogData } from './process-start-dialog';
import { ProcessSteps } from './process-steps';
import { ProcessObject, objectFilter, progress } from './processes';
import { dialogSize } from '../../core/dialog/dialog-size';
import { SectionHeader } from '../../core/layout/section-header';
import { Status } from '../../core/status/status';
import { Notice } from '../../core/layout/notice';

const SECTION_SIZE = 50;

/**
 * The processes of a lease, unit, property or ticket (requirement 062): running ones with their steps, finished ones
 * as a line; "Start process", and a suggestion that starts nothing by itself.
 */
@Component({
  selector: 'ot-process-section',
  imports: [
    Notice,
    Status,
    SectionHeader,
    EmptyState,
    HelpLink,
    MatButtonModule,
    MatIconModule,
    ProcessSteps,
    RouterLink,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrls: ['../properties/property-detail-page.scss'],
  template: `
    <section class="card" data-testid="process-section" *transloco="let t; currentLang as lang">
      <ot-section-header>
        <div class="ot-title">
          <h2>{{ t('processes.title') }}</h2>
          <ot-help-link chapter="processes" anchor="section" />
        </div>
        @if (canStart()) {
          <button matButton="tonal" type="button" data-testid="process-start" (click)="start()">
            <mat-icon>play_arrow</mat-icon>{{ t('processes.start') }}
          </button>
        }
      </ot-section-header>
      @if (showSuggestion()) {
        <p class="suggestion" data-testid="process-suggestion">
          <mat-icon>lightbulb</mat-icon>
          <span>{{ t('processes.suggestions.' + suggestion()) }}</span>
          <button
            matButton
            type="button"
            data-testid="process-suggestion-start"
            (click)="start(suggestion()!)"
          >
            {{ t('processes.startButton') }}
          </button>
        </p>
      }
      @if (processes.error()) {
        <ot-notice tone="error" role="alert">{{ t('common.errors.loadFailed') }}</ot-notice>
      } @else if (processes.hasValue()) {
        @for (p of running(); track p.id) {
          <article class="process" [attr.data-testid]="'process-' + p.id">
            <header class="process-header">
              <a [routerLink]="['/processes', p.id]" class="name">{{ p.name }}</a>
              @if (inherited(p)) {
                <span class="hint">{{ objectLabel(p) }}</span>
              }
              <span class="spacer"></span>
              <span class="hint" data-testid="process-progress">
                {{ t('processes.progress', { done: p.done, total: p.total }) }}
              </span>
            </header>
            <div
              class="bar"
              role="progressbar"
              [attr.aria-label]="t('processes.progress', { done: p.done, total: p.total })"
              aria-valuemin="0"
              aria-valuemax="100"
              [attr.aria-valuenow]="progress(p)"
            >
              <span [style.width.%]="progress(p)"></span>
            </div>
            @if (inherited(p)) {
              @if (p.nextDue) {
                <p class="hint">
                  {{ t('processes.nextDue', { date: formatDate(p.nextDue, lang) }) }}
                </p>
              }
            } @else {
              <ot-process-steps
                [process]="p"
                [canRun]="currentUser.canRunProcesses()"
                (changed)="processes.reload()"
              />
            }
          </article>
        } @empty {
          <ot-empty-state icon="account_tree" [text]="t('processes.noneRunning')" />
        }
        @if (finished().length) {
          <h3>{{ t('processes.finished') }}</h3>
          <ul class="finished">
            @for (p of finished(); track p.id) {
              <li>
                <a [routerLink]="['/processes', p.id]">{{ p.name }}</a>
                <ot-status [value]="p.status" [hint]="t('processes.statusHints.' + p.status)">
                  {{ t('processes.statuses.' + p.status) }}
                </ot-status>
                <span class="hint">{{ formatInstant(p.finishedAt, lang) }}</span>
              </li>
            }
          </ul>
        }
      }
    </section>
  `,
  styles: `
    .process {
      padding: var(--ot-space-2) 0 var(--ot-space-4);
    }
    .process-header {
      display: flex;
      align-items: baseline;
      gap: var(--ot-space-3);
      flex-wrap: wrap;
      margin-bottom: var(--ot-space-1);
    }
    .name {
      font-weight: 500;
    }
    .spacer {
      flex: 1;
    }
    .suggestion {
      display: flex;
      align-items: center;
      gap: var(--ot-space-2);
      flex-wrap: wrap;
      padding: var(--ot-space-2) var(--ot-space-3);
      border-radius: 8px;
      background: var(--mat-sys-secondary-container);
      color: var(--mat-sys-on-secondary-container);
    }
    .finished {
      margin: 0;
      padding-left: 1.25rem;
    }
    .finished li {
      display: flex;
      gap: var(--ot-space-3);
      align-items: baseline;
      flex-wrap: wrap;
    }
  `,
})
export class ProcessSection {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  protected readonly currentUser = inject(CurrentUserService);

  readonly object = input.required<ProcessObject>();
  /** Archived properties allow no new processes. */
  readonly archived = input(false);
  /** False where processes start by themselves, e.g. on a sale. */
  readonly startable = input(true);
  /** Changed by the page after a function that may have completed a step, to load the steps again. */
  readonly refresh = input(0);
  /** A template to suggest (requirement 062, Q20), shown while no such process ran on the object. */
  readonly suggestion = input<string | null>(null);

  protected readonly processes = resource({
    params: () => {
      // Reading the counter loads again when the page asks for it.
      this.refresh();
      return objectFilter(this.object());
    },
    loader: ({ params }) => this.api.invoke(listProcesses, { ...params, size: SECTION_SIZE }),
  });
  protected readonly running = computed(() =>
    this.processes.hasValue()
      ? this.processes.value().items.filter((p) => p.status === 'RUNNING')
      : [],
  );
  protected readonly finished = computed(() =>
    this.processes.hasValue()
      ? this.processes.value().items.filter((p) => p.status !== 'RUNNING')
      : [],
  );
  protected readonly canStart = computed(
    () => this.currentUser.canRunProcesses() && !this.archived() && this.startable(),
  );
  protected readonly showSuggestion = computed(() => {
    const code = this.suggestion();
    return (
      !!code &&
      this.canStart() &&
      this.processes.hasValue() &&
      !this.processes.value().items.some((p) => p.templateCode === code && p.status !== 'CANCELLED')
    );
  });
  protected readonly progress = progress;
  protected readonly formatDate = formatDate;

  protected formatInstant(value: string | undefined, language: string): string {
    return value ? formatDate(value.slice(0, 10), language) : '';
  }

  /** On a property page, processes of its leases, units and tickets are shown as a line with their object. */
  protected inherited(process: ProcessResponse): boolean {
    return this.object().type === 'PROPERTY' && process.objectType !== 'PROPERTY';
  }

  protected objectLabel(process: ProcessResponse): string {
    return (
      process.leaseReference ??
      (process.ticketNumber ? `T-${String(process.ticketNumber).padStart(6, '0')}` : null) ??
      process.unitName ??
      ''
    );
  }

  protected async start(templateCode?: string): Promise<void> {
    const started = await firstValueFrom(
      this.dialog
        .open<ProcessStartDialog, ProcessStartDialogData, ProcessResponse | undefined>(
          ProcessStartDialog,
          { data: { object: this.object(), templateCode }, ...dialogSize('m') },
        )
        .afterClosed(),
    );
    if (started) {
      this.processes.reload();
    }
  }
}
