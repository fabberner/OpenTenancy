import { ChangeDetectionStrategy, Component, inject, resource } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatChipsModule } from '@angular/material/chips';
import { MatIconModule } from '@angular/material/icon';
import { MatTableModule } from '@angular/material/table';
import { RouterLink } from '@angular/router';
import { TranslocoDirective } from '@jsverse/transloco';
import { AccountingTabs } from '../accounting/accounting-tabs';

import { Api, listStatementDeadlines } from '../../api';
import { formatDate, formatPeriod } from '../../core/format';
import { HelpLink } from '../../help/help-link';
import { Status } from '../../core/status/status';
import { PageHeader } from '../../core/layout/page-header';

/** The statement period due next per property with deadline and state (requirement 016, decision 48). */
@Component({
  selector: 'ot-statement-deadlines-page',
  imports: [
    PageHeader,
    Status,
    AccountingTabs,
    HelpLink,
    MatButtonModule,
    MatChipsModule,
    MatIconModule,
    MatTableModule,
    RouterLink,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrls: ['../properties/property-detail-page.scss', '../accounting/payments-page.scss'],
  styles: `
    .late {
      color: var(--mat-sys-error);
      font: var(--mat-sys-body-small);
    }
  `,
  template: `
    <ng-container *transloco="let t; currentLang as lang">
      <ot-accounting-tabs />
      <ot-page-header
        ><div class="ot-title">
          <h1>{{ t('statements.deadlines.title') }}</h1>
          <ot-help-link chapter="utility-statements" anchor="deadlines" /></div
      ></ot-page-header>
      <p class="hint">{{ t('statements.deadlines.hint') }}</p>
      <table
        mat-table
        class="table"
        [dataSource]="deadlines.hasValue() ? deadlines.value() : []"
        data-testid="deadlines"
      >
        <ng-container matColumnDef="property">
          <th mat-header-cell *matHeaderCellDef>{{ t('statements.fields.property') }}</th>
          <td mat-cell *matCellDef="let d">{{ d.propertyName }}</td>
        </ng-container>
        <ng-container matColumnDef="period">
          <th mat-header-cell *matHeaderCellDef>{{ t('statements.fields.period') }}</th>
          <td mat-cell *matCellDef="let d">{{ formatPeriod(d.periodFrom, d.periodTo, lang) }}</td>
        </ng-container>
        <ng-container matColumnDef="deadline">
          <th mat-header-cell *matHeaderCellDef>{{ t('statements.fields.deadline') }}</th>
          <td mat-cell *matCellDef="let d">{{ formatDate(d.deadline, lang) }}</td>
        </ng-container>
        <ng-container matColumnDef="progress">
          <th mat-header-cell *matHeaderCellDef>{{ t('statements.fields.status') }}</th>
          <td mat-cell *matCellDef="let d">
            @if (d.runId) {
              <a [routerLink]="['/accounting/statements', d.runId]">
                {{ t('statements.runStatuses.' + d.runStatus) }}
              </a>
              <div class="hint">
                {{ t('statements.deadlines.sent', { sent: d.sent, total: d.statements }) }}
              </div>
              @if (d.undelivered > 0) {
                <div class="late" [attr.data-testid]="'deadline-undelivered-' + d.propertyId">
                  {{ t('statements.deadlines.undelivered', { count: d.undelivered }) }}
                </div>
              }
            } @else {
              <span class="hint">{{ t('statements.deadlines.noRun') }}</span>
            }
          </td>
        </ng-container>
        <ng-container matColumnDef="state">
          <th mat-header-cell *matHeaderCellDef></th>
          <td mat-cell *matCellDef="let d">
            <ot-status
              [value]="d.state"
              [hint]="t('statements.deadlines.stateHints.' + d.state)"
              [attr.data-testid]="'deadline-state-' + d.propertyId"
            >
              {{ t('statements.deadlines.states.' + d.state) }}
            </ot-status>
          </td>
        </ng-container>
        <tr mat-header-row *matHeaderRowDef="columns"></tr>
        <tr
          mat-row
          otRowLink
          *matRowDef="let d; columns: columns"
          [attr.data-testid]="'deadline-' + d.propertyId"
        ></tr>
        <tr class="mat-row" *matNoDataRow>
          <td class="mat-cell empty" [attr.colspan]="columns.length">
            {{ t('statements.deadlines.empty') }}
          </td>
        </tr>
      </table>
    </ng-container>
  `,
})
export class StatementDeadlinesPage {
  private readonly api = inject(Api);

  protected readonly deadlines = resource({
    loader: () => this.api.invoke(listStatementDeadlines),
  });
  protected readonly columns = ['property', 'period', 'deadline', 'progress', 'state'];
  protected readonly formatDate = formatDate;
  protected readonly formatPeriod = formatPeriod;
}
