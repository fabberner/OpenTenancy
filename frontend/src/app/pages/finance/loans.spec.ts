import { TestBed } from '@angular/core/testing';
import { FormGroup } from '@angular/forms';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { provideRouter } from '@angular/router';

import { Api, LoanDetailsResponse, LoanResponse, addLoanEvent } from '../../api';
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

describe('changes of a loan', () => {
  async function renderPage() {
    let finish: () => void = () => undefined;
    const invoke = vi.fn((fn: unknown) =>
      fn === addLoanEvent
        ? new Promise<void>((resolve) => (finish = resolve))
        : Promise.resolve({
            loan: ANNUITY,
            events: [],
            plan: [],
            years: [],
          } as unknown as LoanDetailsResponse),
    );
    const feedback = { saved: vi.fn(), failed: vi.fn() };
    await TestBed.configureTestingModule({
      imports: [LoanPage, translocoTesting()],
      providers: [
        provideRouter([]),
        { provide: Api, useValue: { invoke } },
        { provide: CurrentUserService, useValue: { canEditAccounting: () => true } },
        { provide: SaveFeedback, useValue: feedback },
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(LoanPage);
    fixture.componentRef.setInput('id', '7');
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const { eventForm } = fixture.componentInstance as unknown as {
      eventForm: FormGroup;
    };
    const byTestId = <T extends HTMLElement>(id: string) =>
      element.querySelector<T>(`[data-testid="${id}"]`)!;
    const submit = async () => {
      byTestId('loan-event-add').click();
      await fixture.whenStable();
    };
    const sent = () => invoke.mock.calls.filter(([fn]) => fn === addLoanEvent);
    return { fixture, element, eventForm, byTestId, submit, sent, finish: () => finish() };
  }

  it('needs the amount of a repayment and the rate of a new interest rate', async () => {
    const { element, eventForm, submit, sent } = await renderPage();
    eventForm.patchValue({ date: '2026-07-01' });
    await submit();
    expect(element.querySelector('mat-error')?.textContent).toContain('required');

    eventForm.patchValue({ amount: 0 });
    expect(eventForm.valid).toBe(false);
    eventForm.patchValue({ type: 'DEBT_CORRECTION' });
    expect(eventForm.valid).toBe(true);

    eventForm.patchValue({ type: 'RATE_CHANGE' });
    await submit();
    expect(sent()).toEqual([]);
    eventForm.patchValue({ interestRate: 7 });
    expect(eventForm.valid).toBe(true);
  });

  it('is locked while it is saved, then empty and without errors', async () => {
    const { fixture, element, eventForm, byTestId, submit, sent, finish } = await renderPage();
    eventForm.patchValue({ type: 'RATE_CHANGE', date: '2026-03-01', interestRate: 7 });
    await submit();
    expect(byTestId<HTMLInputElement>('loan-event-rate').disabled).toBe(true);
    expect(byTestId<HTMLButtonElement>('loan-event-add').disabled).toBe(true);

    finish();
    await vi.waitFor(() =>
      expect(byTestId<HTMLButtonElement>('loan-event-add').disabled).toBe(false),
    );
    await fixture.whenStable();
    expect(sent()).toHaveLength(1);
    expect(eventForm.getRawValue()).toEqual({
      type: 'RATE_CHANGE',
      date: '',
      amount: null,
      interestRate: null,
      instalment: null,
    });
    expect(byTestId<HTMLInputElement>('loan-event-rate').disabled).toBe(false);
    expect(element.querySelector('mat-error')).toBeNull();
  });
});
