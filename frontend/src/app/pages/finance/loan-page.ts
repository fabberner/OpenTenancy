import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  resource,
  signal,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import {
  AbstractControl,
  FormControl,
  FormGroup,
  FormGroupDirective,
  ReactiveFormsModule,
  ValidatorFn,
  Validators,
} from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatTooltipModule } from '@angular/material/tooltip';
import { Router } from '@angular/router';
import { TranslocoDirective, TranslocoPipe, TranslocoService } from '@jsverse/transloco';
import { PageHeader } from '../../core/layout/page-header';
import { firstValueFrom } from 'rxjs';

import {
  Api,
  LoanDetailsResponse,
  LoanEventRequest,
  LoanPaymentCandidateResponse,
  LoanResponse,
  addLoanEvent,
  deleteLoan,
  deleteLoanEvent,
  getLoan,
  linkLoanPayment,
  suggestLoanPayments,
  unlinkLoanPayment,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { ChartSeries, OtChart } from '../../core/charts/chart';
import { confirm } from '../../core/dialog/confirm-dialog';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { ValidationMessage, validationMessage } from '../../core/forms/validation-messages';
import { berlinDay, formatDate, formatDecimal, formatMoney } from '../../core/format';
import { Notice } from '../../core/layout/notice';
import { HelpLink } from '../../help/help-link';
import { LoanDialog, LoanDialogData } from './loan-dialog';
import { dialogSize } from '../../core/dialog/dialog-size';
import { EmptyState } from '../../core/layout/empty-state';

type EventType = LoanEventRequest['type'];

/** The value each kind of change needs, as the server checks it. */
const EVENT_VALUE: Record<
  EventType,
  { readonly amount: ValidatorFn[]; readonly interestRate: ValidatorFn[] }
> = {
  SPECIAL_REPAYMENT: { amount: [Validators.required, Validators.min(0.01)], interestRate: [] },
  RATE_CHANGE: { amount: [], interestRate: [Validators.required] },
  DEBT_CORRECTION: { amount: [Validators.required, Validators.min(0)], interestRate: [] },
};

/** Years of the plan shown as chart points: the debt at the end of each year (requirement 070). */
export function debtSeries(details: LoanDetailsResponse): { labels: string[]; debt: number[] } {
  return {
    labels: details.years.map((y) => String(y.year)),
    debt: details.years.map((y) => y.debtAtYearEnd),
  };
}

/** What a loan page and the loans list warn about (requirement 214, L33; decision 607); annuities only. */
export interface LoanWarnings {
  /** The fixed interest ends today or later and debt remains then. */
  readonly fixedEnd?: { readonly date: string; readonly debt: number };
  /** The instalment does not cover the interest, the plan never repays the loan. */
  readonly neverRepaid: boolean;
}

export function loanWarnings(loan: LoanResponse, today: string): LoanWarnings {
  if (loan.type !== 'ANNUITY') {
    return { neverRepaid: false };
  }
  const debt = loan.debtAtFixedInterestEnd;
  const fixedEnd =
    loan.fixedUntil && loan.fixedUntil >= today && debt !== undefined && debt !== null && debt > 0
      ? { date: loan.fixedUntil, debt }
      : undefined;
  return { fixedEnd, neverRepaid: loan.neverRepaid };
}

/** The instalment in force at the end of the plan: the last new instalment of a rate change, else the agreed one. */
export function currentInstalment(details: LoanDetailsResponse): number | undefined {
  const changed = details.events.filter((e) => e.type === 'RATE_CHANGE' && e.instalment);
  return changed.length > 0 ? changed[changed.length - 1].instalment : details.loan.instalment;
}

/** A loan with its plan, yearly sums, changes and bank payments (requirement 070). */
@Component({
  selector: 'ot-loan-page',
  imports: [
    EmptyState,
    Notice,
    PageHeader,
    ReactiveFormsModule,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    MatTooltipModule,
    TranslocoDirective,
    TranslocoPipe,
    DATE_PICKER,
    HelpLink,
    OtChart,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: '../reports/report-sections.scss',
  template: `
    <ng-container *transloco="let t; read: 'loans'">
      @if (details.hasValue()) {
        @let d = details.value();
        <div class="section-head">
          <!-- Requirement 133: the common page header. -->
          <ot-page-header [crumbs]="[{ label: t('title'), link: '/accounting/loans' }]">
            <div class="ot-title">
              <h1 data-testid="loan-title">
                {{ d.loan.lenderName ?? t('loan') }} {{ d.loan.loanNumber ?? '' }}
              </h1>
              <ot-help-link chapter="loans" anchor="plan" />
            </div>
          </ot-page-header>
          @if (currentUser.canEditAccounting()) {
            <button matButton type="button" (click)="edit()" data-testid="loan-edit">
              <mat-icon>edit</mat-icon>{{ t('edit') }}
            </button>
            <button matButton type="button" (click)="remove()" data-testid="loan-delete">
              <mat-icon>delete</mat-icon>{{ t('delete') }}
            </button>
          }
        </div>
        @let w = warnings();
        @if (w.fixedEnd) {
          <ot-notice tone="warning" role="status" data-testid="loan-fixed-end-warning">{{
            t('fixedEnd.warning', { date: date(w.fixedEnd.date), debt: money(w.fixedEnd.debt) })
          }}</ot-notice>
        }
        @if (w.neverRepaid) {
          <ot-notice tone="error" role="alert" data-testid="loan-never-repaid">{{
            t('fixedEnd.neverRepaid', { instalment: money(currentInstalment(d)) })
          }}</ot-notice>
        }
        <div class="tiles">
          <div class="tile" data-testid="loan-debt">
            <span class="value">{{ money(d.currentDebt) }}</span>
            <span class="label">{{ t('currentDebt') }}</span>
          </div>
          <div class="tile">
            <span class="value">{{ rate(d.loan.interestRate) }}</span>
            <span class="label">{{ t('types.' + d.loan.type) }}</span>
          </div>
          <div class="tile">
            <span class="value">{{ date(d.loan.fixedUntil) }}</span>
            <span class="label">{{ t('fields.fixedUntil') }}</span>
          </div>
          <div class="tile">
            <span class="value">{{ money(d.loan.principal) }}</span>
            <span class="label">{{ t('fields.principal') }} · {{ date(d.loan.payoutDate) }}</span>
          </div>
        </div>
        <section class="section">
          <ot-chart
            type="line"
            [title]="t('debtChart')"
            [labels]="chart().labels"
            [series]="debtSeriesData()"
            testId="chart-loan-debt"
            fileName="remaining-debt"
          />
          <div class="table-box">
            <table class="report-table ot-table" data-testid="loan-years">
              <thead>
                <tr>
                  <th>{{ t('year') }}</th>
                  <th class="number">{{ t('interest') }}</th>
                  <th class="number">{{ t('repayment') }}</th>
                  <th class="number">{{ t('debtAtYearEnd') }}</th>
                </tr>
              </thead>
              <tbody>
                @for (y of d.years; track y.year) {
                  <tr>
                    <td>{{ y.year }}</td>
                    <td class="number">{{ money(y.interest) }}</td>
                    <td class="number">{{ money(y.repayment) }}</td>
                    <td class="number">{{ money(y.debtAtYearEnd) }}</td>
                  </tr>
                }
              </tbody>
            </table>
          </div>
        </section>
        <section class="section" data-testid="loan-events">
          <h2>{{ t('events') }}</h2>
          @for (e of d.events; track e.id) {
            <div class="event" [attr.data-testid]="'loan-event-' + e.id">
              {{ date(e.date) }} · {{ t('eventTypes.' + e.type) }}:
              @if (e.type === 'RATE_CHANGE') {
                {{ rate(e.interestRate!) }}
                @if (e.instalment) {
                  · {{ money(e.instalment) }}
                }
              } @else {
                {{ money(e.amount) }}
              }
              @if (currentUser.canEditAccounting()) {
                <button
                  matIconButton
                  type="button"
                  [attr.aria-label]="t('delete')"
                  [matTooltip]="t('delete')"
                  (click)="removeEvent(e.id, e.version)"
                >
                  <mat-icon>delete</mat-icon>
                </button>
              }
            </div>
          } @empty {
            <ot-empty-state [text]="t('noEvents')" />
          }
          @if (currentUser.canEditAccounting()) {
            <form
              #eventDirective="ngForm"
              class="event-form"
              [formGroup]="eventForm"
              (ngSubmit)="addEvent(eventDirective)"
            >
              <mat-form-field>
                <mat-label>{{ t('eventType') }}</mat-label>
                <mat-select formControlName="type" data-testid="loan-event-type">
                  @for (et of eventTypes; track et) {
                    <mat-option [value]="et" [attr.data-testid]="'loan-event-type-' + et">{{
                      t('eventTypes.' + et)
                    }}</mat-option>
                  }
                </mat-select>
              </mat-form-field>
              <mat-form-field>
                <mat-label>{{ t('eventDate') }}</mat-label>
                <input
                  matInput
                  [matDatepicker]="eventDate"
                  formControlName="date"
                  data-testid="loan-event-date"
                />
                <mat-datepicker-toggle matIconSuffix [for]="eventDate" />
                <mat-datepicker #eventDate />
                @if (message(eventForm.controls.date); as m) {
                  <mat-error>{{ m.key | transloco: m.params }}</mat-error>
                }
              </mat-form-field>
              @if (eventForm.controls.type.value === 'RATE_CHANGE') {
                <mat-form-field>
                  <mat-label>{{ t('fields.interestRate') }}</mat-label>
                  <input
                    matInput
                    type="number"
                    step="0.001"
                    formControlName="interestRate"
                    data-testid="loan-event-rate"
                  />
                  <span matTextSuffix>%</span>
                  @if (message(eventForm.controls.interestRate); as m) {
                    <mat-error>{{ m.key | transloco: m.params }}</mat-error>
                  }
                </mat-form-field>
                <mat-form-field>
                  <mat-label>{{ t('newInstalment') }}</mat-label>
                  <input matInput type="number" formControlName="instalment" />
                  <span matTextSuffix>€</span>
                </mat-form-field>
              } @else {
                <mat-form-field>
                  <mat-label>{{
                    t(eventForm.controls.type.value === 'DEBT_CORRECTION' ? 'debtByBank' : 'amount')
                  }}</mat-label>
                  <input
                    matInput
                    type="number"
                    formControlName="amount"
                    data-testid="loan-event-amount"
                  />
                  <span matTextSuffix>€</span>
                  @if (message(eventForm.controls.amount); as m) {
                    <mat-error>{{ m.key | transloco: m.params }}</mat-error>
                  }
                </mat-form-field>
              }
              <button
                matButton="filled"
                type="submit"
                [disabled]="saving()"
                data-testid="loan-event-add"
              >
                {{ t('addEvent') }}
              </button>
            </form>
          }
        </section>
        <section class="section">
          <h2>{{ t('plan') }}</h2>
          <div class="table-box">
            <table class="report-table ot-table" data-testid="loan-plan">
              <thead>
                <tr>
                  <th>{{ t('dueDate') }}</th>
                  <th class="number">{{ t('interest') }}</th>
                  <th class="number">{{ t('repayment') }}</th>
                  <th class="number">{{ t('payment') }}</th>
                  <th class="number">{{ t('remainingDebt') }}</th>
                  <th>{{ t('bankPayment') }}</th>
                </tr>
              </thead>
              <tbody>
                @for (l of d.plan; track l.dueDate) {
                  <tr [class.missing]="l.paymentMissing">
                    <td>{{ date(l.dueDate) }}</td>
                    <td class="number">{{ money(l.interest) }}</td>
                    <td class="number">
                      {{ money(l.repayment) }}
                      @if (l.specialRepayment > 0) {
                        <div class="hint">+ {{ money(l.specialRepayment) }}</div>
                      }
                    </td>
                    <td class="number">{{ money(l.payment) }}</td>
                    <td class="number">{{ money(l.remainingDebt) }}</td>
                    <td>
                      @if (l.paymentId) {
                        {{ date(l.paymentDate) }}
                        @if (currentUser.canEditAccounting()) {
                          <button
                            matIconButton
                            type="button"
                            [attr.aria-label]="t('unlink')"
                            [matTooltip]="t('unlink')"
                            (click)="unlink(l.dueDate)"
                          >
                            <mat-icon>link_off</mat-icon>
                          </button>
                        }
                      } @else if (l.paymentMissing) {
                        <span class="highlight" data-testid="loan-payment-missing">{{
                          t('notFound')
                        }}</span>
                        @if (currentUser.canEditAccounting()) {
                          <button matButton type="button" (click)="suggest(l.dueDate)">
                            {{ t('link') }}
                          </button>
                        }
                      }
                    </td>
                  </tr>
                  @if (suggestFor() === l.dueDate) {
                    <tr>
                      <td colspan="6">
                        @for (p of suggestions(); track p.id) {
                          <button matButton type="button" (click)="link(l.dueDate, p.id)">
                            {{ date(p.bookingDate) }} · {{ money(p.amount) }} ·
                            {{ p.counterpartyName ?? '' }}
                          </button>
                        } @empty {
                          <span class="hint">{{ t('noSuggestions') }}</span>
                        }
                      </td>
                    </tr>
                  }
                }
              </tbody>
            </table>
          </div>
        </section>
      }
    </ng-container>
  `,
  styles: `
    .event {
      display: flex;
      align-items: center;
      gap: var(--ot-space-2);
    }
    .event-form {
      display: flex;
      flex-wrap: wrap;
      gap: var(--ot-space-3);
      align-items: baseline;
      margin-top: var(--ot-space-2);
    }
    tr.missing td {
      background: color-mix(in srgb, var(--mat-sys-error) 8%, transparent);
    }
  `,
})
export class LoanPage {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly router = inject(Router);
  private readonly transloco = inject(TranslocoService);
  private readonly feedback = inject(SaveFeedback);
  protected readonly currentUser = inject(CurrentUserService);

  /** Route parameter. */
  readonly id = input.required<string>();

  protected readonly eventTypes: readonly EventType[] = [
    'SPECIAL_REPAYMENT',
    'RATE_CHANGE',
    'DEBT_CORRECTION',
  ];
  protected readonly details = resource({
    params: () => ({ id: Number(this.id()) }),
    loader: ({ params }) => this.api.invoke(getLoan, { id: params.id }),
  });
  protected readonly chart = computed(() =>
    this.details.hasValue() ? debtSeries(this.details.value()) : { labels: [], debt: [] },
  );
  protected readonly debtSeriesData = computed<ChartSeries[]>(() => [
    { label: this.transloco.translate('loans.debtAtYearEnd'), data: this.chart().debt, color: 1 },
  ]);
  protected readonly warnings = computed<LoanWarnings>(() =>
    this.details.hasValue()
      ? loanWarnings(
          {
            ...this.details.value().loan,
            debtAtFixedInterestEnd: this.details.value().debtAtFixedInterestEnd,
            neverRepaid: this.details.value().neverRepaid,
          },
          berlinDay(new Date().toISOString()),
        )
      : { neverRepaid: false },
  );
  protected readonly currentInstalment = currentInstalment;
  protected readonly suggestFor = signal<string | null>(null);
  protected readonly suggestions = signal<readonly LoanPaymentCandidateResponse[]>([]);

  protected readonly eventForm = new FormGroup({
    type: new FormControl<EventType>('SPECIAL_REPAYMENT', { nonNullable: true }),
    date: new FormControl('', { nonNullable: true, validators: Validators.required }),
    amount: new FormControl<number | null>(null, EVENT_VALUE.SPECIAL_REPAYMENT.amount),
    interestRate: new FormControl<number | null>(null),
    instalment: new FormControl<number | null>(null),
  });

  /** While a change is saved the form is locked: it is emptied afterwards, which would take the next entry with it. */
  protected readonly saving = signal(false);

  constructor() {
    this.eventForm.controls.type.valueChanges.pipe(takeUntilDestroyed()).subscribe((type) => {
      const { amount, interestRate } = this.eventForm.controls;
      amount.setValidators(EVENT_VALUE[type].amount);
      interestRate.setValidators(EVENT_VALUE[type].interestRate);
      amount.updateValueAndValidity();
      interestRate.updateValueAndValidity();
    });
  }

  protected message(control: AbstractControl): ValidationMessage | null {
    return validationMessage(control.errors);
  }

  protected money(value: number | null | undefined): string {
    return value === null || value === undefined
      ? '–'
      : formatMoney(value, this.transloco.getActiveLang());
  }

  protected rate(value: number): string {
    return `${formatDecimal(value, this.transloco.getActiveLang(), 3)} %`;
  }

  protected date(value: string | null | undefined): string {
    return value ? formatDate(value, this.transloco.getActiveLang()) : '–';
  }

  protected async edit(): Promise<void> {
    if (!this.details.hasValue()) {
      return;
    }
    const result = await firstValueFrom(
      this.dialog
        .open<LoanDialog, LoanDialogData, LoanDetailsResponse | 'reload'>(LoanDialog, {
          data: { loan: this.details.value().loan },
          ...dialogSize('m'),
        })
        .afterClosed(),
    );
    if (result) {
      this.details.reload();
    }
  }

  protected async remove(): Promise<void> {
    if (!this.details.hasValue()) {
      return;
    }
    const loan = this.details.value().loan;
    if (
      !(await confirm(this.dialog, {
        titleKey: 'loans.delete',
        messageKey: 'loans.deleteConfirm',
        confirmKey: 'loans.delete',
      }))
    ) {
      return;
    }
    try {
      await this.api.invoke(deleteLoan, { id: loan.id, version: loan.version });
      void this.router.navigate(['/accounting/loans']);
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.details.reload());
    }
  }

  protected async addEvent(directive: FormGroupDirective): Promise<void> {
    if (this.saving()) {
      return;
    }
    if (this.eventForm.invalid) {
      this.eventForm.markAllAsTouched();
      return;
    }
    const v = this.eventForm.getRawValue();
    const body: LoanEventRequest = {
      date: v.date,
      type: v.type,
      ...(v.type !== 'RATE_CHANGE' && v.amount !== null ? { amount: v.amount } : {}),
      ...(v.type === 'RATE_CHANGE' && v.interestRate !== null
        ? { interestRate: v.interestRate }
        : {}),
      ...(v.type === 'RATE_CHANGE' && v.instalment !== null ? { instalment: v.instalment } : {}),
    };
    this.saving.set(true);
    this.eventForm.disable({ emitEvent: false });
    try {
      await this.api.invoke(addLoanEvent, { id: Number(this.id()), body });
      this.eventForm.enable({ emitEvent: false });
      this.feedback.saved();
      directive.resetForm({
        type: v.type,
        date: '',
        amount: null,
        interestRate: null,
        instalment: null,
      });
      this.details.reload();
    } catch (error) {
      // Enabled first: enabling checks the fields again and would remove the errors of the server.
      this.eventForm.enable({ emitEvent: false });
      this.feedback.failed(error, this.eventForm as unknown as FormGroup, () =>
        this.details.reload(),
      );
    } finally {
      this.saving.set(false);
    }
  }

  protected async removeEvent(eventId: number, version: number): Promise<void> {
    await this.api.invoke(deleteLoanEvent, { id: Number(this.id()), eventId, version });
    this.details.reload();
  }

  protected async suggest(dueDate: string): Promise<void> {
    this.suggestFor.set(dueDate);
    this.suggestions.set(
      await this.api.invoke(suggestLoanPayments, { id: Number(this.id()), dueDate }),
    );
  }

  protected async link(dueDate: string, paymentId: number): Promise<void> {
    await this.api.invoke(linkLoanPayment, { id: Number(this.id()), body: { dueDate, paymentId } });
    this.suggestFor.set(null);
    this.details.reload();
  }

  protected async unlink(dueDate: string): Promise<void> {
    await this.api.invoke(unlinkLoanPayment, { id: Number(this.id()), dueDate });
    this.details.reload();
  }
}
