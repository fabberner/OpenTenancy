import { ChangeDetectionStrategy, Component, inject, resource, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { MatTableModule } from '@angular/material/table';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import {
  Api,
  OwnerReportCandidateResponse,
  createOwnerReports,
  listOwnerReports,
  setOwnerMonthlyReport,
  setOwnerReportsEnabled,
} from '../../api';
import { confirm } from '../../core/dialog/confirm-dialog';
import { formatDateTime } from '../../core/format';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { HelpLink } from '../../help/help-link';
import { AccountingTabs } from '../accounting/accounting-tabs';
import { openDocumentFile } from '../documents/document-files';
import { OwnerReportDialog, OwnerReportDialogData } from './owner-report-dialog';
import { Notify } from '../../core/notify';
import { dialogSize } from '../../core/dialog/dialog-size';
import { PageHeader } from '../../core/layout/page-header';

/** "2026-11" of the month before the given date. */
export function previousMonth(today: Date = new Date()): string {
  const d = new Date(today.getFullYear(), today.getMonth() - 1, 1);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`;
}

/** The month moved by the given number of months. */
export function shiftMonth(period: string, months: number): string {
  const [y, m] = period.split('-').map(Number);
  const d = new Date(y, m - 1 + months, 1);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`;
}

/**
 * The monthly owner reports (requirement 186, decisions 536–539): the owners of a month with the state of their report,
 * the preview, creating the missing reports now, and the switches per owner and for the organization.
 */
@Component({
  selector: 'ot-owner-reports-page',
  imports: [
    PageHeader,
    AccountingTabs,
    HelpLink,
    MatButtonModule,
    MatIconModule,
    MatProgressBarModule,
    MatSlideToggleModule,
    MatTableModule,
    MatTooltipModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styles: `
    .header .ot-title {
      flex: 1;
    }
    .month {
      display: flex;
      align-items: center;
      gap: var(--ot-space-1);
      font: var(--mat-sys-title-medium);
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
    }
    table {
      width: 100%;
    }
  `,
  template: `
    <ng-container *transloco="let t; read: 'ownerReports'">
      <ot-accounting-tabs />
      <ot-page-header>
        <div class="ot-title">
          <h1>{{ t('title') }}</h1>
          <ot-help-link chapter="owner-statements" anchor="monthly-report" />
        </div>
        <ng-container ngProjectAs="[pageHeaderActions]">
          <div class="month" data-testid="owner-report-month">
            <button
              matIconButton
              type="button"
              [attr.aria-label]="t('previous')"
              [matTooltip]="t('previous')"
              data-testid="owner-report-previous"
              (click)="move(-1)"
            >
              <mat-icon>chevron_left</mat-icon>
            </button>
            <span>{{ monthLabel() }}</span>
            <button
              matIconButton
              type="button"
              [attr.aria-label]="t('next')"
              [matTooltip]="t('next')"
              data-testid="owner-report-next"
              (click)="move(1)"
            >
              <mat-icon>chevron_right</mat-icon>
            </button>
          </div>
        </ng-container>
      </ot-page-header>
      <p class="hint">{{ t('intro') }}</p>
      @if (reports.isLoading()) {
        <mat-progress-bar mode="indeterminate" />
      }
      @if (reports.hasValue() && reports.value(); as r) {
        <p>
          <mat-slide-toggle
            [checked]="r.enabled"
            [disabled]="busy()"
            data-testid="owner-report-enabled"
            (change)="setEnabled($event.checked)"
            >{{ t('enabled') }}</mat-slide-toggle
          >
        </p>
        <p>
          <button
            matButton="tonal"
            type="button"
            [disabled]="busy()"
            data-testid="owner-report-create"
            (click)="create()"
          >
            <mat-icon>send</mat-icon>{{ t('create', { month: monthLabel() }) }}
          </button>
        </p>
        <table mat-table [dataSource]="r.owners" data-testid="owner-report-table">
          <ng-container matColumnDef="owner">
            <th mat-header-cell *matHeaderCellDef>{{ t('owner') }}</th>
            <td mat-cell *matCellDef="let o">
              {{ o.ownerName }}
              <div class="hint">{{ o.properties.join(', ') }}</div>
            </td>
          </ng-container>
          <ng-container matColumnDef="state">
            <th mat-header-cell *matHeaderCellDef>{{ t('state') }}</th>
            <td
              mat-cell
              *matCellDef="let o"
              [attr.data-testid]="'owner-report-state-' + o.contactId"
            >
              {{ state(o) }}
            </td>
          </ng-container>
          <ng-container matColumnDef="report">
            <th mat-header-cell *matHeaderCellDef>{{ t('monthly') }}</th>
            <td mat-cell *matCellDef="let o">
              <mat-slide-toggle
                [checked]="!o.switchedOff"
                [disabled]="busy()"
                [attr.aria-label]="t('monthlyFor', { name: o.ownerName })"
                [attr.data-testid]="'owner-report-switch-' + o.contactId"
                (change)="setOwner(o, $event.checked)"
              />
            </td>
          </ng-container>
          <ng-container matColumnDef="actions">
            <th mat-header-cell *matHeaderCellDef></th>
            <td mat-cell *matCellDef="let o" class="row-actions">
              <button
                matButton
                type="button"
                [attr.data-testid]="'owner-report-preview-' + o.contactId"
                (click)="preview(o)"
              >
                {{ t('preview') }}
              </button>
              @if (o.documentId) {
                <button
                  matIconButton
                  type="button"
                  [attr.aria-label]="t('open')"
                  [matTooltip]="t('open')"
                  [attr.data-testid]="'owner-report-open-' + o.contactId"
                  (click)="open(o)"
                >
                  <mat-icon>picture_as_pdf</mat-icon>
                </button>
              }
            </td>
          </ng-container>
          <tr mat-header-row *matHeaderRowDef="columns"></tr>
          <tr mat-row *matRowDef="let o; columns: columns"></tr>
          <tr class="mat-row" *matNoDataRow>
            <td class="mat-cell" [attr.colspan]="columns.length">{{ t('empty') }}</td>
          </tr>
        </table>
      }
    </ng-container>
  `,
})
export class OwnerReportsPage {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly notify = inject(Notify);
  private readonly transloco = inject(TranslocoService);
  private readonly feedback = inject(SaveFeedback);

  protected readonly columns = ['owner', 'state', 'report', 'actions'];
  protected readonly period = signal(previousMonth());
  protected readonly busy = signal(false);
  protected readonly reports = resource({
    params: () => ({ period: this.period() }),
    loader: ({ params }) => this.api.invoke(listOwnerReports, params),
  });

  protected monthLabel(): string {
    const [y, m] = this.period().split('-').map(Number);
    return new Intl.DateTimeFormat(this.transloco.getActiveLang(), {
      month: 'long',
      year: 'numeric',
    }).format(new Date(y, m - 1, 1));
  }

  protected move(months: number): void {
    this.period.set(shiftMonth(this.period(), months));
  }

  protected state(owner: OwnerReportCandidateResponse): string {
    const t = (key: string, params?: object) =>
      this.transloco.translate('ownerReports.states.' + key, params);
    if (owner.createdAt) {
      const when = formatDateTime(owner.createdAt, this.transloco.getActiveLang());
      return t(owner.delivery ?? 'NONE', { date: when });
    }
    return t(owner.switchedOff ? 'off' : owner.portalAccess ? 'pendingPortal' : 'pending');
  }

  protected preview(owner: OwnerReportCandidateResponse): void {
    this.dialog.open<OwnerReportDialog, OwnerReportDialogData>(OwnerReportDialog, {
      data: { contactId: owner.contactId, ownerName: owner.ownerName, period: this.period() },
      ...dialogSize('m'),
    });
  }

  protected async open(owner: OwnerReportCandidateResponse): Promise<void> {
    try {
      await openDocumentFile(this.api, {
        id: owner.documentId!,
        mimeType: 'application/pdf',
        fileName: `owner-report-${this.period()}.pdf`,
      });
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.reports.reload());
    }
  }

  protected async setEnabled(enabled: boolean): Promise<void> {
    await this.run(() => this.api.invoke(setOwnerReportsEnabled, { body: { enabled } }));
  }

  protected async setOwner(owner: OwnerReportCandidateResponse, enabled: boolean): Promise<void> {
    await this.run(() =>
      this.api.invoke(setOwnerMonthlyReport, { contactId: owner.contactId, body: { enabled } }),
    );
  }

  protected async create(): Promise<void> {
    const confirmed = await confirm(this.dialog, {
      titleKey: 'ownerReports.createTitle',
      messageKey: 'ownerReports.createMessage',
      confirmKey: 'ownerReports.createConfirm',
    });
    if (!confirmed) {
      return;
    }
    await this.run(async () => {
      const result = await this.api.invoke(createOwnerReports, { period: this.period() });
      this.notify.confirm(
        this.transloco.translate('ownerReports.created', { count: result.created }),
      );
    });
  }

  private async run(work: () => Promise<unknown>): Promise<void> {
    this.busy.set(true);
    try {
      await work();
      this.reports.reload();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.reports.reload());
    } finally {
      this.busy.set(false);
    }
  }
}
