import { ChangeDetectionStrategy, Component, inject, input, resource, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { RouterLink } from '@angular/router';
import { TranslocoDirective } from '@jsverse/transloco';
import { PageHeader } from '../../core/layout/page-header';
import { firstValueFrom } from 'rxjs';

import { Api, ProcessResponse, cancelProcess, getProcess } from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { formatDate, formatInstantDate } from '../../core/format';
import { HelpLink } from '../../help/help-link';
import { ProcessReasonDialog, ProcessReasonDialogData } from './process-reason-dialog';
import { ProcessSteps } from './process-steps';
import { objectLink, progress } from './processes';
import { dialogSize } from '../../core/dialog/dialog-size';
import { Status } from '../../core/status/status';
import { Notice } from '../../core/layout/notice';

/** One process with its steps (requirement 062); the target of the step tasks' links. */
@Component({
  selector: 'ot-process-detail-page',
  imports: [
    Notice,
    Status,
    PageHeader,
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
    <ng-container *transloco="let t; currentLang as lang">
      @if (process.error()) {
        <ot-notice tone="error" role="alert">{{ t('common.errors.loadFailed') }}</ot-notice>
      } @else if (process.hasValue()) {
        @let p = process.value();
        <div class="header">
          <!-- Requirement 133: the common page header. -->
          <ot-page-header [crumbs]="[{ label: t('processes.title'), link: '/processes' }]">
            <div class="ot-title">
              <h1 data-testid="process-name">{{ p.name }}</h1>
              <ot-help-link chapter="processes" anchor="section" />
            </div>
          </ot-page-header>
          <ot-status
            [value]="p.status"
            [hint]="t('processes.statusHints.' + p.status)"
            data-testid="process-status"
          >
            {{ t('processes.statuses.' + p.status) }}
          </ot-status>
          <span class="spacer"></span>
          @if (p.status === 'RUNNING' && currentUser.canRunProcesses()) {
            <button
              matButton
              type="button"
              [disabled]="busy()"
              data-testid="process-cancel"
              (click)="cancel(p)"
            >
              <mat-icon>cancel</mat-icon>{{ t('processes.cancel') }}
            </button>
          }
        </div>
        <section class="card">
          <dl class="facts">
            <dt>{{ t('processes.fields.object') }}</dt>
            <dd>
              <a [routerLink]="objectLink(p)" data-testid="process-object">
                {{ p.propertyName }}
                @if (p.unitName) {
                  · {{ p.unitName }}
                }
                @if (p.leaseReference) {
                  · {{ p.leaseReference }}
                }
                @if (p.ticketNumber) {
                  · {{ t('processes.ticket', { number: p.ticketNumber }) }}
                }
              </a>
            </dd>
            <dt>{{ t('processes.fields.referenceDate') }}</dt>
            <dd>{{ formatDate(p.referenceDate, lang) }}</dd>
            <dt>{{ t('processes.fields.started') }}</dt>
            <dd>{{ formatInstantDate(p.startedAt, lang) }} · {{ p.startedBy ?? '–' }}</dd>
            @if (p.cancelReason) {
              <dt>{{ t('processes.fields.cancelReason') }}</dt>
              <dd>{{ p.cancelReason }}</dd>
            }
          </dl>
          <p class="hint">{{ t('processes.progress', { done: p.done, total: p.total }) }}</p>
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
        </section>
        <section class="card">
          <ot-process-steps
            [process]="p"
            [canRun]="currentUser.canRunProcesses()"
            (changed)="changed($event)"
          />
        </section>
      }
    </ng-container>
  `,
  styles: `
    .header {
      display: flex;
      align-items: center;
      gap: var(--ot-space-4);
      flex-wrap: wrap;
    }
    .spacer {
      flex: 1;
    }
    .facts {
      display: grid;
      grid-template-columns: max-content 1fr;
      gap: var(--ot-space-1) var(--ot-space-4);
    }
    .facts dd {
      margin: 0;
    }
    .facts dt {
      font-weight: 500;
    }
  `,
})
export class ProcessDetailPage {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly feedback = inject(SaveFeedback);
  protected readonly currentUser = inject(CurrentUserService);

  readonly id = input.required<string>();

  protected readonly process = resource({
    params: () => ({ id: Number(this.id()) }),
    loader: ({ params }) => this.api.invoke(getProcess, params),
  });
  protected readonly busy = signal(false);
  protected readonly objectLink = objectLink;
  protected readonly progress = progress;
  protected readonly formatDate = formatDate;
  protected readonly formatInstantDate = formatInstantDate;

  protected changed(process: ProcessResponse | null): void {
    if (process) {
      this.process.set(process);
    } else {
      this.process.reload();
    }
  }

  protected async cancel(process: ProcessResponse): Promise<void> {
    const reason = await firstValueFrom(
      this.dialog
        .open<ProcessReasonDialog, ProcessReasonDialogData, string | undefined>(
          ProcessReasonDialog,
          {
            data: { titleKey: 'processes.cancelTitle', subject: process.name },
            ...dialogSize('s'),
          },
        )
        .afterClosed(),
    );
    if (!reason) {
      return;
    }
    this.busy.set(true);
    try {
      this.process.set(await this.api.invoke(cancelProcess, { id: process.id, body: { reason } }));
      this.feedback.saved();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.process.reload());
    } finally {
      this.busy.set(false);
    }
  }
}
