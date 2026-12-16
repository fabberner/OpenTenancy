import { ChangeDetectionStrategy, Component, inject, resource } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import { Api, previewOwnerReport, previewOwnerReportPdf } from '../../api';
import { formatDate, formatMoney } from '../../core/format';
import { saveFile } from '../../core/files/save-file';

export interface OwnerReportDialogData {
  readonly contactId: number;
  readonly ownerName: string;
  /** "2026-11" */
  readonly period: string;
}

/** The figures of an owner's monthly report as of now (requirement 186, decision 538), with the PDF. */
@Component({
  selector: 'ot-owner-report-dialog',
  imports: [
    MatButtonModule,
    MatDialogModule,
    MatIconModule,
    MatProgressBarModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styles: `
    table {
      width: 100%;
      border-collapse: collapse;
      margin: var(--ot-space-1) 0 var(--ot-space-3);
    }
    th,
    td {
      text-align: left;
      padding: var(--ot-space-1) 6px;
      border-bottom: 1px solid var(--mat-sys-outline-variant);
    }
    .amount {
      text-align: right;
      white-space: nowrap;
    }
    h3 {
      margin: var(--ot-space-4) 0 var(--ot-space-1);
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
    }
  `,
  template: `
    <ng-container *transloco="let t; read: 'ownerReports'">
      <h2 mat-dialog-title>{{ t('previewTitle', { name: data.ownerName }) }}</h2>
      <mat-dialog-content>
        @if (report.isLoading()) {
          <mat-progress-bar mode="indeterminate" />
        }
        @if (report.hasValue() && report.value(); as r) {
          <table data-testid="owner-report-totals">
            <tbody>
              <tr>
                <td>{{ t('totals.target') }}</td>
                <td class="amount">{{ money(r.totals.target) }}</td>
              </tr>
              <tr>
                <td>{{ t('totals.received') }}</td>
                <td class="amount">{{ money(r.totals.received) }}</td>
              </tr>
              <tr>
                <td>{{ t('totals.arrears') }}</td>
                <td class="amount">{{ money(r.totals.arrears) }}</td>
              </tr>
              <tr>
                <td>{{ t('totals.vacancyDays') }}</td>
                <td class="amount">{{ r.totals.vacancyDays }}</td>
              </tr>
              <tr>
                <td>{{ t('totals.ticketCosts') }}</td>
                <td class="amount">{{ money(r.totals.ticketCosts) }}</td>
              </tr>
              <tr>
                <td>{{ t('totals.bills') }}</td>
                <td class="amount">{{ money(r.totals.bills) }}</td>
              </tr>
              <tr>
                <td>{{ t('totals.payouts') }}</td>
                <td class="amount">{{ money(r.totals.payouts) }}</td>
              </tr>
            </tbody>
          </table>
          @for (s of r.sections; track $index) {
            <h3>{{ s.title }}</h3>
            @if (s.shareDenominator > 1) {
              <p class="hint">
                {{ t('share', { share: s.shareNumerator + '/' + s.shareDenominator }) }}
              </p>
            }
            @if (s.leases.length) {
              <table [attr.data-testid]="'owner-report-leases-' + $index">
                <thead>
                  <tr>
                    <th>{{ t('lease') }}</th>
                    <th>{{ t('units') }}</th>
                    <th class="amount">{{ t('totals.target') }}</th>
                    <th class="amount">{{ t('totals.received') }}</th>
                    <th class="amount">{{ t('totals.arrears') }}</th>
                  </tr>
                </thead>
                <tbody>
                  @for (l of s.leases; track l.lease) {
                    <tr>
                      <td>{{ l.lease }}</td>
                      <td>{{ l.units }}</td>
                      <td class="amount">{{ money(l.target) }}</td>
                      <td class="amount">{{ money(l.received) }}</td>
                      <td class="amount">{{ l.arrears ? money(l.arrears) : '' }}</td>
                    </tr>
                  }
                </tbody>
              </table>
            }
            @for (v of s.vacancy; track v.unit) {
              <p>{{ t('vacancy', { unit: v.unit, days: v.days }) }}</p>
            }
            @for (i of s.inspections; track $index) {
              <p class="hint">{{ t('inspection', { name: i.name, date: date(i.due) }) }}</p>
            }
          }
        }
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button matButton type="button" data-testid="owner-report-pdf" (click)="pdf()">
          <mat-icon>picture_as_pdf</mat-icon>{{ t('pdf') }}
        </button>
        <button matButton="filled" type="button" mat-dialog-close>{{ t('close') }}</button>
      </mat-dialog-actions>
    </ng-container>
  `,
})
export class OwnerReportDialog {
  private readonly api = inject(Api);
  private readonly transloco = inject(TranslocoService);
  protected readonly data = inject<OwnerReportDialogData>(MAT_DIALOG_DATA);

  protected readonly report = resource({
    params: () => ({ contactId: this.data.contactId, period: this.data.period }),
    loader: ({ params }) => this.api.invoke(previewOwnerReport, params),
  });

  protected money(value: number): string {
    return formatMoney(value, this.transloco.getActiveLang());
  }

  protected date(value: string): string {
    return formatDate(value, this.transloco.getActiveLang());
  }

  protected async pdf(): Promise<void> {
    const content = await this.api.invoke(previewOwnerReportPdf, {
      contactId: this.data.contactId,
      period: this.data.period,
    });
    saveFile(content, `owner-report-${this.data.period}.pdf`);
  }
}
