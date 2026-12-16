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
import { MatMenuModule } from '@angular/material/menu';
import { MatTooltipModule } from '@angular/material/tooltip';
import { Router } from '@angular/router';
import { TranslocoDirective } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';

import {
  Api,
  ProcessResponse,
  ProcessStepResponse,
  completeProcessStep,
  listUsers,
  reassignProcessStep,
  skipProcessStep,
} from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { formatDate, formatInstantDate } from '../../core/format';
import { LetterActions } from '../letters/letter-actions.service';
import { today } from '../tasks/tasks';
import { ProcessReasonDialog, ProcessReasonDialogData } from './process-reason-dialog';
import { overdue, stepAction } from './processes';
import { dialogSize } from '../../core/dialog/dialog-size';
import { HeldKeys } from '../keys/lease-keys';

/** The steps of a process with deadline, assignee and the actions of requirement 062. */
@Component({
  selector: 'ot-process-steps',
  imports: [
    HeldKeys,
    MatTooltipModule,
    MatButtonModule,
    MatIconModule,
    MatMenuModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ol class="steps" *transloco="let t; currentLang as lang" data-testid="process-steps">
      @for (s of process().steps; track s.id) {
        <li
          class="step"
          [class]="'step-' + s.status"
          [class.overdue]="isOverdue(s)"
          [attr.data-testid]="'process-step-' + s.position"
        >
          <mat-icon class="state">{{ icon(s) }}</mat-icon>
          <div class="body">
            <div class="title">
              {{ s.title }}
              @if (s.optional) {
                <span class="tag">{{ t('processes.optional') }}</span>
              }
            </div>
            @if (s.description) {
              <div class="description">{{ s.description }}</div>
            }
            @if (s.status === 'OPEN' && s.actionKind === 'RETURN_KEYS' && process().leaseId) {
              <!-- Requirement 216: the keys still issued to the lease. -->
              <ot-held-keys
                [leaseId]="process().leaseId"
                [attr.data-testid]="'process-step-keys-' + s.position"
              />
            }
            <div class="meta">
              @switch (s.status) {
                @case ('DONE') {
                  {{
                    t(
                      s.completion === 'AUTOMATIC'
                        ? 'processes.completedAutomatically'
                        : 'processes.completedBy',
                      {
                        date: formatInstantDate(s.completedAt, lang),
                        name: s.completedBy ?? '–',
                        result: s.resultType ? t('processes.results.' + s.resultType) : '',
                      }
                    )
                  }}
                }
                @case ('SKIPPED') {
                  {{ t('processes.skippedBecause', { reason: s.skipReason ?? '' }) }}
                }
                @default {
                  <span [class.late]="isOverdue(s)">
                    {{ t('processes.due', { date: formatDate(s.dueDate, lang) }) }}
                  </span>
                  · {{ s.assigneeName ?? t('processes.nobody') }}
                  @if (s.status === 'WAITING') {
                    · {{ t('processes.waiting') }}
                  }
                }
              }
            </div>
          </div>
          @if (s.status === 'OPEN' && process().status === 'RUNNING') {
            <div class="actions">
              @if (action(s); as a) {
                <button
                  matButton="tonal"
                  type="button"
                  [attr.data-testid]="'process-step-action-' + s.position"
                  (click)="run(s)"
                >
                  {{ t('processes.actions.' + s.actionKind) }}
                </button>
              }
              @if (canRun()) {
                <button
                  matButton
                  type="button"
                  [disabled]="busy()"
                  [attr.data-testid]="'process-step-done-' + s.position"
                  (click)="complete(s)"
                >
                  <mat-icon>check</mat-icon>{{ t('processes.done') }}
                </button>
                <button
                  matIconButton
                  type="button"
                  [matMenuTriggerFor]="more"
                  [attr.aria-label]="t('processes.more')"
                  [matTooltip]="t('processes.more')"
                  [attr.data-testid]="'process-step-more-' + s.position"
                >
                  <mat-icon>more_vert</mat-icon>
                </button>
                <mat-menu #more="matMenu">
                  @if (s.optional) {
                    <button
                      mat-menu-item
                      type="button"
                      [attr.data-testid]="'process-step-skip-' + s.position"
                      (click)="skip(s)"
                    >
                      <mat-icon>redo</mat-icon>{{ t('processes.skip') }}
                    </button>
                  }
                  <button mat-menu-item type="button" (click)="reassign(s, null)">
                    <mat-icon>person_off</mat-icon>{{ t('processes.nobody') }}
                  </button>
                  @for (u of users.hasValue() ? users.value() : []; track u.id) {
                    <button
                      mat-menu-item
                      type="button"
                      [attr.data-testid]="'process-step-assign-' + s.position + '-' + u.id"
                      (click)="reassign(s, u.id)"
                    >
                      <mat-icon>person</mat-icon>{{ u.displayName }}
                    </button>
                  }
                </mat-menu>
              }
            </div>
          }
        </li>
      }
    </ol>
  `,
  styles: `
    .steps {
      list-style: none;
      margin: 0;
      padding: 0;
      display: flex;
      flex-direction: column;
      gap: var(--ot-space-1);
    }
    .step {
      display: flex;
      align-items: flex-start;
      gap: var(--ot-space-3);
      padding: var(--ot-space-2) 0;
      border-bottom: 1px solid var(--mat-sys-outline-variant);
      flex-wrap: wrap;
    }
    .body {
      flex: 1;
      min-width: 12rem;
    }
    .title {
      font-weight: 500;
    }
    .description,
    .meta {
      color: var(--mat-sys-on-surface-variant);
      font-size: 0.875rem;
      white-space: pre-line;
    }
    .tag {
      font-size: 0.75rem;
      font-weight: 400;
      margin-left: var(--ot-space-2);
      color: var(--mat-sys-on-surface-variant);
    }
    .state {
      color: var(--mat-sys-on-surface-variant);
    }
    .step-DONE .state {
      color: var(--mat-sys-primary);
    }
    .step-DONE .title,
    .step-SKIPPED .title {
      text-decoration: line-through;
      color: var(--mat-sys-on-surface-variant);
    }
    .late {
      color: var(--mat-sys-error);
      font-weight: 500;
    }
    .actions {
      display: flex;
      align-items: center;
      gap: var(--ot-space-1);
      flex-wrap: wrap;
    }
  `,
})
export class ProcessSteps {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly feedback = inject(SaveFeedback);
  private readonly letters = inject(LetterActions);
  private readonly router = inject(Router);

  readonly process = input.required<ProcessResponse>();
  readonly canRun = input(false);
  /** The process after a change (or after a function that may have completed a step). */
  readonly changed = output<ProcessResponse | null>();

  protected readonly busy = signal(false);
  protected readonly users = resource({ loader: () => this.api.invoke(listUsers) });
  protected readonly formatDate = formatDate;
  protected readonly formatInstantDate = formatInstantDate;
  private readonly today = today();

  protected isOverdue(step: ProcessStepResponse): boolean {
    return overdue(step, this.today);
  }

  protected icon(step: ProcessStepResponse): string {
    switch (step.status) {
      case 'DONE':
        return 'check_circle';
      case 'SKIPPED':
        return 'do_not_disturb_on';
      case 'WAITING':
        return 'hourglass_empty';
      default:
        return 'radio_button_unchecked';
    }
  }

  protected action(step: ProcessStepResponse) {
    return stepAction(this.process(), step);
  }

  /** Opens the function of the step: the letter dialog here, other functions on their page. */
  protected async run(step: ProcessStepResponse): Promise<void> {
    const action = stepAction(this.process(), step);
    if (!action) {
      return;
    }
    if ('letter' in action) {
      if (await this.letters.write(action.letter, action.templateCode)) {
        this.changed.emit(null);
      }
    } else if ('serialLetter' in action) {
      if (await this.letters.serial(action.serialLetter)) {
        this.changed.emit(null);
      }
    } else {
      await this.router.navigate(action.link, {
        queryParams: action.queryParams,
        fragment: action.fragment,
      });
    }
  }

  protected complete(step: ProcessStepResponse): Promise<void> {
    return this.change(() =>
      this.api.invoke(completeProcessStep, { id: this.process().id, stepId: step.id }),
    );
  }

  protected async skip(step: ProcessStepResponse): Promise<void> {
    const reason = await firstValueFrom(
      this.dialog
        .open<ProcessReasonDialog, ProcessReasonDialogData, string | undefined>(
          ProcessReasonDialog,
          { data: { titleKey: 'processes.skipTitle', subject: step.title }, ...dialogSize('s') },
        )
        .afterClosed(),
    );
    if (reason) {
      await this.change(() =>
        this.api.invoke(skipProcessStep, {
          id: this.process().id,
          stepId: step.id,
          body: { reason },
        }),
      );
    }
  }

  protected reassign(step: ProcessStepResponse, assigneeId: number | null): Promise<void> {
    return this.change(() =>
      this.api.invoke(reassignProcessStep, {
        id: this.process().id,
        stepId: step.id,
        body: assigneeId === null ? {} : { assigneeId },
      }),
    );
  }

  private async change(call: () => Promise<ProcessResponse>): Promise<void> {
    this.busy.set(true);
    try {
      this.changed.emit(await call());
      this.feedback.saved();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.changed.emit(null));
    } finally {
      this.busy.set(false);
    }
  }
}
