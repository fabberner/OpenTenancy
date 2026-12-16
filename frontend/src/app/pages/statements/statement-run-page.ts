import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  resource,
  signal,
} from '@angular/core';
import { NgTemplateOutlet } from '@angular/common';
import { MatButtonModule } from '@angular/material/button';
import { MatChipsModule } from '@angular/material/chips';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatMenuModule } from '@angular/material/menu';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatTableModule } from '@angular/material/table';
import { MatTooltipModule } from '@angular/material/tooltip';
import { Router, RouterLink } from '@angular/router';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { PageHeader } from '../../core/layout/page-header';
import { firstValueFrom } from 'rxjs';

import {
  Api,
  StatementRunResponse,
  StatementSummaryResponse,
  StatementWarningResponse,
  CompletenessFindingResponse,
  acknowledgeStatementCheck,
  createReadingRequest,
  getStatementCompleteness,
  advanceStatementRunStep,
  calculateStatementRun,
  correctStatement,
  deleteStatementRun,
  downloadStatementLetter,
  emailStatement,
  downloadStatementLetters,
  finalizeStatementRun,
  getStatementRun,
  listMeters,
  listStatementRunCosts,
  listStatements,
  unacknowledgeStatementCheck,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { confirm } from '../../core/dialog/confirm-dialog';
import { saveFile } from '../../core/files/save-file';
import { formatDate, formatDecimal, formatMoney, formatPeriod } from '../../core/format';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { ExternalSharesTab } from './external-shares-tab';
import { StatementDialog, StatementDialogData } from './statement-dialog';
import { StatementSendData, StatementSendDialog } from './statement-send-dialog';
import { EmailFeedback } from '../letters/letters';
import { HelpLink } from '../../help/help-link';
import { positionName } from '../utility/statement-positions';
import { CheckNoteData, CheckNoteDialog } from './check-note-dialog';
import { plausibilityParams, warningGroups } from './plausibility';
import { dialogSize } from '../../core/dialog/dialog-size';
import { Notice } from '../../core/layout/notice';
import { EmptyState } from '../../core/layout/empty-state';
import { Truncated } from '../../core/layout/truncated';
import { MeterReadingsDialog, MeterReadingsDialogData } from '../meters/meter-readings-dialog';

/** The steps of the flow (requirement 147, decision 387). */
export const FLOW_STEPS = [1, 2, 3, 4, 5, 6] as const;
export type FlowStepState = 'done' | 'current' | 'warning' | 'recalculate' | 'open';

/**
 * One run as a flow of six steps (requirement 147): property and period, completeness, costs and keys, calculate and
 * check, letter and preview, send. The run remembers the furthest step; finished steps stay clickable.
 */
@Component({
  selector: 'ot-statement-run-page',
  imports: [
    Truncated,
    EmptyState,
    Notice,
    PageHeader,
    MatTooltipModule,
    HelpLink,
    RouterLink,
    MatButtonModule,
    MatChipsModule,
    MatIconModule,
    MatMenuModule,
    MatProgressBarModule,
    MatTableModule,
    NgTemplateOutlet,
    TranslocoDirective,
    ExternalSharesTab,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './statement-run-page.html',
  styleUrls: [
    '../properties/property-detail-page.scss',
    '../accounting/payments-page.scss',
    './statement-run-page.scss',
  ],
})
export class StatementRunPage {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly router = inject(Router);
  private readonly feedback = inject(SaveFeedback);
  private readonly emails = inject(EmailFeedback);
  private readonly transloco = inject(TranslocoService);
  protected readonly currentUser = inject(CurrentUserService);

  readonly id = input.required<string>();
  private readonly runId = computed(() => Number(this.id()));

  protected readonly run = resource({
    params: () => ({ id: this.runId() }),
    loader: ({ params }) => this.api.invoke(getStatementRun, params),
  });
  protected readonly costs = resource({
    params: () => ({ id: this.runId() }),
    loader: ({ params }) => this.api.invoke(listStatementRunCosts, params),
  });
  /**
   * Rows are kept by statement when the list reloads (after a letter or a sending), so an open action menu stays
   * attached to its row.
   */
  protected readonly trackStatement = (_: number, statement: StatementSummaryResponse) =>
    statement.id;
  protected readonly statements = resource({
    params: () => ({ id: this.runId(), calculated: this.run.value()?.calculatedAt }),
    loader: ({ params }) => this.api.invoke(listStatements, { id: params.id }),
  });
  protected readonly busy = signal(false);
  /** Draft runs are prepared by clerks and accounting users; finalizing is an approval (requirement 022). */
  protected readonly editable = computed(
    () =>
      this.currentUser.canPrepareStatements() &&
      this.run.hasValue() &&
      this.run.value().status === 'DRAFT',
  );

  protected readonly steps = FLOW_STEPS;
  /** The step the user chose; until then the furthest step of the run. */
  private readonly selected = signal<number | null>(null);
  protected readonly step = computed(() => {
    const chosen = this.selected();
    if (chosen !== null) {
      return chosen;
    }
    const r = this.run.value();
    return r ? (r.status === 'FINAL' ? 6 : Math.max(1, r.currentStep)) : 1;
  });
  /** Requirement 148: the completeness check of step 2, reloaded with the run. */
  protected readonly completeness = resource({
    params: () =>
      this.run.hasValue() ? { id: this.runId(), version: this.run.value().version } : undefined,
    loader: ({ params }) => this.api.invoke(getStatementCompleteness, { id: params.id }),
  });
  protected readonly completenessGroups = [
    'BILLS',
    'READINGS',
    'PERSONS',
    'HEATING',
    'KEYS',
  ] as const;
  protected readonly severityIcon: Record<CompletenessFindingResponse['severity'], string> = {
    ERROR: 'error',
    WARNING: 'warning',
    HINT: 'info',
  };
  /** An error neither fixed nor accepted: the flow does not continue from step 2. */
  protected readonly blocking = computed(
    () => this.completeness.hasValue() && this.completeness.value().some((f) => f.blocking),
  );
  protected readonly acceptedFindings = computed(() =>
    this.completeness.hasValue() ? this.completeness.value().filter((f) => f.accepted) : [],
  );

  protected findingsOf(
    findings: readonly CompletenessFindingResponse[],
    group: CompletenessFindingResponse['group'],
  ): CompletenessFindingResponse[] {
    return findings.filter((f) => f.group === group);
  }

  protected groupIcon(findings: readonly CompletenessFindingResponse[]): string {
    if (findings.some((f) => f.blocking)) {
      return 'error';
    }
    return findings.some((f) => f.severity === 'WARNING' && !f.accepted)
      ? 'warning'
      : 'check_circle';
  }

  protected findingText(f: CompletenessFindingResponse, lang: string): string {
    if (f.code.startsWith('PLAUSIBILITY')) {
      return this.transloco.translate(
        'statements.plausibility.' + f.code,
        this.plausibilityParams(f as unknown as StatementWarningResponse, lang),
      );
    }
    return this.transloco.translate('statements.warnings.' + f.code, this.warningParams(f, lang));
  }

  /** The parameters of a completeness warning or finding for its text. */
  protected warningParams(
    w: Pick<StatementWarningResponse, 'unitName' | 'leaseReference' | 'costTypeName' | 'params'>,
    lang: string,
  ): Record<string, string> {
    const kind = w.params['kind'];
    return {
      unit: w.unitName ?? '',
      lease: w.leaseReference ?? '',
      costType: w.costTypeName ?? '',
      // Requirement 174: the contract and its service provider.
      contract: w.params['contract'] ?? '',
      vendor: w.params['vendor'] ?? '',
      // Requirement 213: the meter, date and occasion of a missing reading.
      meter: w.params['meter'] ?? '',
      date: w.params['date'] ? formatDate(w.params['date'], lang) : '',
      kind: kind ? this.transloco.translate('statements.readingKinds.' + kind) : '',
    };
  }

  /**
   * Requirement 213: the readings of the meter of a missing reading, with its date filled in; the check runs again
   * when a reading was recorded.
   */
  protected async recordReading(
    run: StatementRunResponse,
    f: CompletenessFindingResponse,
  ): Promise<void> {
    const meters = await this.api.invoke(listMeters, { propertyId: run.propertyId });
    const meter = meters.find((m) => String(m.id) === f.params['meterId']);
    if (!meter) {
      return;
    }
    const changed = await firstValueFrom(
      this.dialog
        .open<MeterReadingsDialog, MeterReadingsDialogData, boolean>(MeterReadingsDialog, {
          data: {
            meter,
            canRecord: this.currentUser.canEditMeterReadings(),
            readingDate: f.params['date'],
          },
        })
        .afterClosed(),
    );
    if (changed) {
      this.completeness.reload();
    }
  }

  /** Accepts an error with a note (requirement 148): it no longer stops the flow and shows in step 4. */
  protected async accept(run: StatementRunResponse, subject: string): Promise<void> {
    const result = await firstValueFrom(
      this.dialog
        .open<CheckNoteDialog, CheckNoteData, { note: string }>(CheckNoteDialog, {
          data: { accept: true },
        })
        .afterClosed(),
    );
    if (!result?.note.trim()) {
      return;
    }
    await this.act(() =>
      this.api.invoke(acknowledgeStatementCheck, {
        id: run.id,
        subject,
        body: { note: result.note.trim() },
      }),
    );
    this.completeness.reload();
  }

  /** Asks the tenants for their readings at the end of the period through the portal (requirement 060). */
  protected async requestReadings(run: StatementRunResponse): Promise<void> {
    const deadline = new Date(Date.now() + 14 * 24 * 3600 * 1000).toISOString().slice(0, 10);
    this.busy.set(true);
    try {
      await this.api.invoke(createReadingRequest, {
        propertyId: run.propertyId,
        body: { readingDate: run.periodTo, deadline, reason: 'REGULAR' },
      });
      this.feedback.saved();
    } catch (error) {
      this.feedback.failed(error, undefined, () => undefined);
    } finally {
      this.busy.set(false);
    }
  }

  /** Costs or shares changed after calculating: step 4 asks to calculate again. */
  protected readonly recalculate = signal(false);

  protected stepState(r: StatementRunResponse, s: number): FlowStepState {
    if (s === 4 && this.recalculate()) {
      return 'recalculate';
    }
    const groups = warningGroups(r.warnings);
    // Requirement 148: step 2 shows hints while the completeness check has open errors or warnings.
    if (
      s === 2 &&
      this.completeness.hasValue() &&
      this.completeness.value().some((f) => f.blocking || (f.severity === 'WARNING' && !f.accepted))
    ) {
      return 'warning';
    }
    if (
      s === 4 &&
      groups.plausibility.some((w) => !w.acknowledged && w.code !== 'PLAUSIBILITY_NO_PREVIOUS')
    ) {
      return 'warning';
    }
    if (r.status === 'FINAL' || s < r.currentStep) {
      return 'done';
    }
    return s === r.currentStep ? 'current' : 'open';
  }

  protected goTo(step: number): void {
    this.selected.set(step);
  }

  /** Continues with the next step and remembers it on the run. */
  protected async next(r: StatementRunResponse): Promise<void> {
    const target = this.step() + 1;
    if (target > r.currentStep) {
      this.busy.set(true);
      try {
        await this.api.invoke(advanceStatementRunStep, { id: r.id, body: { step: target } });
        this.run.reload();
      } catch (error) {
        this.feedback.failed(error, undefined, () => this.run.reload());
        return;
      } finally {
        this.busy.set(false);
      }
    }
    this.selected.set(target);
  }

  protected readonly costColumns = ['position', 'costType', 'key', 'scope', 'bills', 'amount'];
  protected readonly positionName = positionName;
  protected readonly warningGroups = warningGroups;
  protected readonly statementColumns = [
    'occupant',
    'period',
    'costs',
    'prepayments',
    'balance',
    'status',
    'actions',
  ];
  protected readonly formatDate = formatDate;
  protected readonly formatMoney = formatMoney;
  protected readonly formatDecimal = formatDecimal;
  protected readonly formatPeriod = formatPeriod;

  protected plausibilityParams(w: StatementWarningResponse, lang: string): Record<string, string> {
    return plausibilityParams(w, lang, (type) => this.transloco.translate('meters.types.' + type));
  }

  /** Marks a plausibility warning as checked with an optional note (requirement 076). */
  protected async acknowledge(run: StatementRunResponse, subject: string): Promise<void> {
    const result = await firstValueFrom(
      this.dialog.open<CheckNoteDialog, unknown, { note: string }>(CheckNoteDialog).afterClosed(),
    );
    if (!result) {
      return;
    }
    await this.act(() =>
      this.api.invoke(acknowledgeStatementCheck, {
        id: run.id,
        subject,
        body: result.note.trim() ? { note: result.note.trim() } : {},
      }),
    );
  }

  protected async unacknowledge(run: StatementRunResponse, subject: string): Promise<void> {
    await this.act(() => this.api.invoke(unacknowledgeStatementCheck, { id: run.id, subject }));
  }

  private async act(action: () => Promise<unknown>): Promise<void> {
    this.busy.set(true);
    try {
      await action();
      this.run.reload();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.run.reload());
    } finally {
      this.busy.set(false);
    }
  }

  protected async calculate(): Promise<void> {
    await this.action(() => this.api.invoke(calculateStatementRun, { id: this.runId() }));
    this.recalculate.set(false);
  }

  protected async finalize(run: StatementRunResponse): Promise<void> {
    const confirmed = await confirm(this.dialog, {
      titleKey: 'statements.finalize.title',
      messageKey: 'statements.finalize.message',
      confirmKey: 'statements.finalize.confirm',
    });
    if (confirmed) {
      await this.action(() =>
        this.api.invoke(finalizeStatementRun, {
          id: run.id,
          body: { version: run.version },
        }),
      );
    }
  }

  protected async remove(run: StatementRunResponse): Promise<void> {
    const confirmed = await confirm(this.dialog, {
      titleKey: 'statements.delete.title',
      messageKey: 'statements.delete.message',
      confirmKey: 'common.delete',
    });
    if (!confirmed) {
      return;
    }
    this.busy.set(true);
    try {
      await this.api.invoke(deleteStatementRun, { id: run.id, version: run.version });
      await this.router.navigate(['/accounting/statements']);
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.run.reload());
    } finally {
      this.busy.set(false);
    }
  }

  protected async open(statement: StatementSummaryResponse): Promise<void> {
    const changed = await firstValueFrom(
      this.dialog
        .open<StatementDialog, StatementDialogData, boolean>(StatementDialog, {
          data: { statementId: statement.id, canEdit: this.currentUser.canApproveAccounting() },
          ...dialogSize('l'),
        })
        .afterClosed(),
    );
    if (changed) {
      this.statements.reload();
    }
  }

  /** The letter of one statement (written if missing). */
  protected async letter(statement: StatementSummaryResponse): Promise<void> {
    await this.download(
      () => this.api.invoke(downloadStatementLetter, { id: statement.id }),
      `Nebenkostenabrechnung-${statement.leaseReference ?? statement.id}.pdf`,
    );
    this.statements.reload();
  }

  /** All letters to be sent as one PDF for printing. */
  protected async allLetters(run: StatementRunResponse): Promise<void> {
    await this.download(
      () => this.api.invoke(downloadStatementLetters, { id: run.id }),
      `Nebenkostenabrechnungen-${run.periodFrom.slice(0, 4)}.pdf`,
    );
    this.statements.reload();
  }

  protected async send(
    statement: StatementSummaryResponse,
    run: StatementRunResponse,
    posting = false,
  ): Promise<void> {
    const result = await firstValueFrom(
      this.dialog
        .open<StatementSendDialog, StatementSendData, unknown>(StatementSendDialog, {
          data: { statement, deadline: run.deadline, posting },
        })
        .afterClosed(),
    );
    if (result) {
      this.statements.reload();
    }
  }

  /**
   * Emails the letter to the tenants (decision 62); a draft is sent with today as sending date,
   * which the user confirms first.
   */
  protected async email(statement: StatementSummaryResponse): Promise<void> {
    if (statement.status === 'DRAFT') {
      const confirmed = await confirm(this.dialog, {
        titleKey: 'statements.email.title',
        messageKey: 'statements.email.message',
        confirmKey: 'statements.email.action',
      });
      if (!confirmed) {
        return;
      }
    }
    this.busy.set(true);
    try {
      const result = await this.api.invoke(emailStatement, {
        id: statement.id,
        body: { version: statement.version },
      });
      this.emails.queued(result.withoutEmail);
      this.statements.reload();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.statements.reload());
    } finally {
      this.busy.set(false);
    }
  }

  protected async correct(statement: StatementSummaryResponse): Promise<void> {
    const confirmed = await confirm(this.dialog, {
      titleKey: 'statements.correction.title',
      messageKey: 'statements.correction.message',
      confirmKey: 'statements.correct',
    });
    if (!confirmed) {
      return;
    }
    this.busy.set(true);
    try {
      await this.api.invoke(correctStatement, { id: statement.id });
      this.feedback.saved();
      this.statements.reload();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.statements.reload());
    } finally {
      this.busy.set(false);
    }
  }

  private async download(call: () => Promise<Blob>, fileName: string): Promise<void> {
    this.busy.set(true);
    try {
      saveFile(new Blob([await call()], { type: 'application/pdf' }), fileName);
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.statements.reload());
    } finally {
      this.busy.set(false);
    }
  }

  protected externalSaved(): void {
    this.costs.reload();
    this.completeness.reload();
    if (this.run.value()?.calculatedAt) {
      this.recalculate.set(true);
    }
  }

  private async action(call: () => Promise<StatementRunResponse>): Promise<void> {
    this.busy.set(true);
    try {
      await call();
      this.feedback.saved();
      this.run.reload();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.run.reload());
    } finally {
      this.busy.set(false);
    }
  }
}
