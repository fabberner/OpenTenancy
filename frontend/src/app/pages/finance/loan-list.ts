import { ChangeDetectionStrategy, Component, inject, input, resource } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatTooltipModule } from '@angular/material/tooltip';
import { Router, RouterLink } from '@angular/router';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { EmptyState } from '../../core/layout/empty-state';
import { firstValueFrom } from 'rxjs';

import { Api, LoanDetailsResponse, LoanResponse, listLoans } from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { berlinDay, formatDate, formatDecimal, formatMoney } from '../../core/format';
import { HelpLink } from '../../help/help-link';
import { LoanDialog, LoanDialogData } from './loan-dialog';
import { LoanWarnings, loanWarnings } from './loan-page';
import { dialogSize } from '../../core/dialog/dialog-size';
import { PageHeader } from '../../core/layout/page-header';
import { SectionHeader } from '../../core/layout/section-header';
import { PhoneCards } from '../../core/layout/phone-cards';

/**
 * Loans of all properties or of one (requirement 070): on the page Accounting › Loans and in the property tab
 * "Financing". Only for users with FINANCE_READ; recording needs ACCOUNTING_WRITE.
 */
@Component({
  selector: 'ot-loan-list',
  imports: [
    PhoneCards,
    SectionHeader,
    PageHeader,
    EmptyState,
    HelpLink,
    MatButtonModule,
    MatIconModule,
    MatTooltipModule,
    RouterLink,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: '../reports/report-sections.scss',
  template: `
    <ng-container *transloco="let t; read: 'loans'">
      @if (propertyId()) {
        <ot-section-header>
          <h2>{{ t('title') }}</h2>
          @if (currentUser.canEditAccounting()) {
            <button matButton type="button" (click)="create()" data-testid="loan-create">
              <mat-icon>add</mat-icon>
              {{ t('create') }}
            </button>
          }
        </ot-section-header>
      } @else {
        <ot-page-header>
          <div class="ot-title">
            <h1>{{ t('title') }}</h1>
            <ot-help-link chapter="loans" anchor="record" />
          </div>
          <ng-container ngProjectAs="[pageHeaderActions]">
            @if (currentUser.canEditAccounting()) {
              <button matButton="filled" type="button" (click)="create()" data-testid="loan-create">
                <mat-icon>add</mat-icon>
                {{ t('create') }}
              </button>
            }
          </ng-container>
        </ot-page-header>
      }
      @if (loans.hasValue() && loans.value().length === 0) {
        <ot-empty-state icon="account_balance" [text]="t('empty')" data-testid="loans-empty" />
      } @else if (loans.hasValue()) {
        <div class="table-box">
          <table
            otPhoneCards="lender"
            [phoneHidden]="['type']"
            class="report-table ot-table"
            data-testid="loans"
          >
            <thead>
              <tr>
                <th data-column="lender">{{ t('fields.lender') }}</th>
                <th data-column="property">{{ t('fields.property') }}</th>
                <th data-column="type">{{ t('fields.type') }}</th>
                <th data-column="principal" class="number">{{ t('fields.principal') }}</th>
                <th data-column="interestRate" class="number">{{ t('fields.interestRate') }}</th>
                <th data-column="fixedUntil">{{ t('fields.fixedUntil') }}</th>
              </tr>
            </thead>
            <tbody>
              @for (l of loans.value(); track l.id) {
                <tr [attr.data-testid]="'loan-' + l.id">
                  <td>
                    <a [routerLink]="['/accounting/loans', l.id]">{{ l.lenderName ?? '–' }}</a>
                    @if (l.loanNumber) {
                      <div class="hint">{{ l.loanNumber }}</div>
                    }
                  </td>
                  <td>{{ propertyNames(l.properties) }}</td>
                  <td>{{ t('types.' + l.type) }}</td>
                  <td class="number">{{ money(l.principal) }}</td>
                  <td class="number">{{ rate(l.interestRate) }}</td>
                  <td>
                    {{ date(l.fixedUntil) }}
                    @let w = warnings(l);
                    @if (w.neverRepaid || w.fixedEnd) {
                      <mat-icon
                        class="warning"
                        [class.error]="w.neverRepaid"
                        [matTooltip]="warningText(w)"
                        [attr.aria-label]="warningText(w)"
                        role="img"
                        [attr.data-testid]="'loan-warning-' + l.id"
                        >{{ w.neverRepaid ? 'error' : 'warning' }}</mat-icon
                      >
                    }
                  </td>
                </tr>
              }
            </tbody>
          </table>
        </div>
      }
    </ng-container>
  `,
  styles: `
    .spacer {
      flex: 1;
    }
    mat-icon.warning {
      vertical-align: middle;
      color: var(--ot-tone-warning-fg);
    }
    mat-icon.warning.error {
      color: var(--mat-sys-error);
    }
  `,
})
export class LoanList {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly router = inject(Router);
  private readonly transloco = inject(TranslocoService);
  protected readonly currentUser = inject(CurrentUserService);

  /** Only the loans of this property; empty for all. */
  readonly propertyId = input<number>();

  protected readonly loans = resource({
    params: () => ({ propertyId: this.propertyId() }),
    loader: ({ params }) =>
      this.api.invoke(listLoans, params.propertyId ? { propertyId: params.propertyId } : {}),
  });

  private readonly today = berlinDay(new Date().toISOString());

  protected warnings(loan: LoanResponse): LoanWarnings {
    return loanWarnings(loan, this.today);
  }

  /** The texts of the loan page; the list has no events, so "never repaid" names no instalment. */
  protected warningText(w: LoanWarnings): string {
    if (w.neverRepaid) {
      return this.transloco.translate('loans.fixedEnd.neverRepaidShort');
    }
    return w.fixedEnd
      ? this.transloco.translate('loans.fixedEnd.warning', {
          date: this.date(w.fixedEnd.date),
          debt: this.money(w.fixedEnd.debt),
        })
      : '';
  }

  protected propertyNames(
    properties: readonly { propertyName: string; sharePercent: number }[],
  ): string {
    return properties
      .map((p) =>
        p.sharePercent === 100 ? p.propertyName : `${p.propertyName} (${p.sharePercent} %)`,
      )
      .join(', ');
  }

  protected money(value: number | undefined): string {
    return formatMoney(value, this.transloco.getActiveLang());
  }

  protected rate(value: number): string {
    return `${formatDecimal(value, this.transloco.getActiveLang(), 3)} %`;
  }

  protected date(value: string | undefined): string {
    return value ? formatDate(value, this.transloco.getActiveLang()) : '–';
  }

  protected async create(): Promise<void> {
    const result = await firstValueFrom(
      this.dialog
        .open<LoanDialog, LoanDialogData, LoanDetailsResponse | 'reload'>(LoanDialog, {
          data: { propertyId: this.propertyId() },
          ...dialogSize('m'),
        })
        .afterClosed(),
    );
    if (result && result !== 'reload') {
      void this.router.navigate(['/accounting/loans', result.loan.id]);
    } else if (result) {
      this.loans.reload();
    }
  }
}
