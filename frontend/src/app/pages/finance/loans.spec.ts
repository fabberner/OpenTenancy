import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { Api, LoanDetailsResponse, LoanResponse } from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { LoanPage, currentInstalment, debtSeries, loanWarnings } from './loan-page';

/** The example annuity of requirement 214, L33: 200,000.00 at 3.600 %, 1,000.00 a month. */
const ANNUITY = {
  id: 7,
  type: 'ANNUITY',
  principal: 200000,
  interestRate: 3.6,
  instalment: 1000,
  payoutDate: '2026-01-01',
  firstInstalmentDate: '2026-02-01',
  fixedUntil: '2026-03-31',
  debtAtFixedInterestEnd: 199198.8,
  neverRepaid: false,
  properties: [],
  purpose: 'PURCHASE',
  version: 0,
} as LoanResponse;

describe('loans (requirement 070)', () => {
  it('shows the debt at the end of each year', () => {
    const series = debtSeries({
      years: [
        { year: 2026, interest: 6382.51, repayment: 14617.49, debtAtYearEnd: 185382.51 },
        { year: 2027, interest: 7300, repayment: 4700, debtAtYearEnd: 180682.51 },
      ],
    } as LoanDetailsResponse);

    expect(series.labels).toEqual(['2026', '2027']);
    expect(series.debt).toEqual([185382.51, 180682.51]);
  });
});

describe('loan warnings (requirement 214, L33)', () => {
  it('warns with the debt while the fixed interest has not ended', () => {
    expect(loanWarnings(ANNUITY, '2026-02-15')).toEqual({
      fixedEnd: { date: '2026-03-31', debt: 199198.8 },
      neverRepaid: false,
    });
    expect(loanWarnings(ANNUITY, '2026-03-31').fixedEnd).toBeDefined();
    expect(loanWarnings(ANNUITY, '2026-04-01').fixedEnd).toBeUndefined();
  });

  it('does not warn when nothing is owed then, and never for other loan types', () => {
    expect(
      loanWarnings({ ...ANNUITY, debtAtFixedInterestEnd: 0 }, '2026-02-15').fixedEnd,
    ).toBeUndefined();
    expect(
      loanWarnings({ ...ANNUITY, type: 'REPAYMENT', neverRepaid: true }, '2026-02-15'),
    ).toEqual({ neverRepaid: false });
  });

  it('names the instalment of the last rate change', () => {
    const details = {
      loan: ANNUITY,
      events: [{ id: 1, date: '2026-03-01', type: 'RATE_CHANGE', interestRate: 7, version: 0 }],
    } as unknown as LoanDetailsResponse;
    expect(currentInstalment(details)).toBe(1000);
    expect(
      currentInstalment({
        ...details,
        events: [
          ...details.events,
          {
            id: 2,
            date: '2026-06-01',
            type: 'RATE_CHANGE',
            interestRate: 7,
            instalment: 1300,
            version: 0,
          },
        ],
      }),
    ).toBe(1300);
  });

  it('shows the warning and the never-repaid notice on the loan page', async () => {
    const fixedUntil = '2999-03-31';
    const details = {
      loan: { ...ANNUITY, fixedUntil },
      events: [],
      plan: [],
      years: [],
      currentDebt: 199198.8,
      debtAtFixedInterestEnd: 199198.8,
      neverRepaid: true,
    } as unknown as LoanDetailsResponse;
    await TestBed.configureTestingModule({
      imports: [LoanPage, translocoTesting()],
      providers: [
        provideRouter([]),
        { provide: Api, useValue: { invoke: vi.fn(() => Promise.resolve(details)) } },
        { provide: CurrentUserService, useValue: { canEditAccounting: () => false } },
        { provide: SaveFeedback, useValue: { saved: vi.fn(), failed: vi.fn() } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(LoanPage);
    fixture.componentRef.setInput('id', '7');
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;

    expect(element.querySelector('[data-testid="loan-fixed-end-warning"]')?.textContent).toContain(
      '€199,198.80 are still owed',
    );
    expect(element.querySelector('[data-testid="loan-never-repaid"]')?.textContent).toContain(
      'With the instalment of €1,000.00 the loan is never repaid',
    );
  });
});
