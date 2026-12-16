import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { MAT_DIALOG_DATA, MatDialog, MatDialogRef } from '@angular/material/dialog';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';

import {
  Api,
  LineResponse,
  OwnerStatementResponse,
  ShareResponse,
  createOwnerPayout,
  createOwnerStatement,
  emailOwnerStatement,
  finalizeOwnerStatement,
  getOwnerStatement,
  listManagementFees,
  listOwnerPayoutCandidates,
  listOwnerPayouts,
  listOwnerStatementLines,
  listOwnerStatementShares,
  listPropertyOwnerships,
  saveManagementFee,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { OwnerAccountingSection } from './owner-accounting-section';
import { OwnerStatementDialog, periodOf } from './owner-statement-dialog';
import { OwnerStatementPage, groupLines } from './owner-statement-page';

const statement: OwnerStatementResponse = {
  id: 5,
  propertyId: 7,
  propertyName: 'Lindenhof',
  periodFrom: '2027-01-01',
  periodTo: '2027-03-31',
  status: 'DRAFT',
  warnings: [{ code: 'LEASE_SPLIT', params: { lease: 'M-000011' } }],
  calculatedAt: '2027-04-01T08:00:00Z',
  version: 1,
};
const shares: ShareResponse[] = [
  {
    id: 51,
    ownerContactId: 1,
    ownerName: 'Alpha, Anna',
    openingBalance: 120,
    income: 2700,
    expenses: 952,
    managementFee: 75,
    managementFeeVat: 14.25,
    corrections: 0,
    payouts: 1500,
    closingBalance: 278.75,
    version: 0,
  },
];
const lines: LineResponse[] = [
  {
    id: 1,
    kind: 'INCOME',
    category: 'BASE_RENT',
    leaseReference: 'M-000011',
    shareNumerator: 1,
    shareDenominator: 2,
    total: 2400,
    share: 1200,
  },
  {
    id: 2,
    kind: 'EXPENSE',
    costTypeName: 'Gebäudeversicherung',
    vendorName: 'Versicherung AG',
    itemDate: '2027-01-15',
    shareNumerator: 1,
    shareDenominator: 2,
    total: 1190,
    share: 595,
  },
];

describe('owner statements', () => {
  const feedback = { saved: vi.fn(), failed: vi.fn() };

  it('computes periods of whole months', () => {
    expect(periodOf('2027-01', 'QUARTER')).toEqual({ from: '2027-01-01', to: '2027-03-31' });
    expect(periodOf('2028-02', 'MONTH')).toEqual({ from: '2028-02-01', to: '2028-02-29' });
    expect(periodOf('2027-07', 'YEAR')).toEqual({ from: '2027-07-01', to: '2028-06-30' });
  });

  it('groups lines in the order of the letter', () => {
    expect(groupLines([lines[1], lines[0]]).map((g) => g.kind)).toEqual(['INCOME', 'EXPENSE']);
  });

  it('creates a statement for the chosen quarter', async () => {
    const ref = { close: vi.fn() };
    const api = { invoke: vi.fn().mockResolvedValue(statement) };
    await TestBed.configureTestingModule({
      imports: [OwnerStatementDialog, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        { provide: SaveFeedback, useValue: feedback },
        { provide: MatDialogRef, useValue: ref },
        { provide: MAT_DIALOG_DATA, useValue: { properties: [{ id: 7, name: 'Lindenhof' }] } },
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(OwnerStatementDialog);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const start = element.querySelector(
      '[data-testid="owner-statement-start"]',
    ) as HTMLInputElement;
    start.value = '2027-01';
    start.dispatchEvent(new Event('input'));
    await fixture.whenStable();

    (element.querySelector('[data-testid="owner-statement-save"]') as HTMLButtonElement).click();
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(createOwnerStatement, {
      body: { propertyId: 7, periodFrom: '2027-01-01', periodTo: '2027-03-31' },
    });
    expect(ref.close).toHaveBeenCalledWith(statement);
  });

  describe('OwnerStatementPage', () => {
    let api: { invoke: ReturnType<typeof vi.fn> };
    const dialog = { open: vi.fn(() => ({ afterClosed: () => of(true) })) };

    async function render(current: OwnerStatementResponse, approve = true) {
      api = {
        invoke: vi.fn((fn: unknown) =>
          Promise.resolve(
            fn === getOwnerStatement
              ? current
              : fn === listOwnerStatementShares
                ? shares
                : fn === listOwnerStatementLines
                  ? lines
                  : {},
          ),
        ),
      };
      await TestBed.configureTestingModule({
        imports: [OwnerStatementPage, translocoTesting()],
        providers: [
          provideRouter([]),
          { provide: Api, useValue: api },
          { provide: SaveFeedback, useValue: feedback },
          { provide: MatDialog, useValue: dialog },
          {
            provide: CurrentUserService,
            useValue: {
              canPrepareStatements: signal(true),
              canApproveAccounting: signal(approve),
            },
          },
          { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
        ],
      }).compileComponents();
      const fixture = TestBed.createComponent(OwnerStatementPage);
      fixture.componentRef.setInput('id', '5');
      await fixture.whenStable();
      const element = fixture.nativeElement as HTMLElement;
      const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
      return { fixture, element, byTestId };
    }

    it('shows warnings, the balance and the lines of the first owner and finalizes', async () => {
      const { fixture, element, byTestId } = await render(statement);

      expect(byTestId('owner-statement-warnings')?.textContent).toContain('M-000011');
      expect(byTestId('share-closing-0')?.textContent).toContain('€278.75');
      expect(element.textContent).toContain('Balance in favour of the owner');
      expect(byTestId('lines-INCOME')?.textContent).toContain('M-000011 – Base rent');
      expect(byTestId('lines-EXPENSE')?.textContent).toContain(
        'Gebäudeversicherung – Versicherung AG',
      );

      byTestId('owner-statement-finalize')!.click();
      await fixture.whenStable();
      expect(api.invoke).toHaveBeenCalledWith(finalizeOwnerStatement, {
        id: 5,
        body: { version: 1 },
      });
    });

    it('lists open payments and unpaid bills with links to the lists (requirement 213)', async () => {
      const { byTestId } = await render({
        ...statement,
        warnings: [
          {
            code: 'OPEN_PAYMENT',
            params: { date: '2027-02-15', amount: '450.00', direction: 'IN' },
          },
          {
            code: 'UNPAID_BILL',
            params: { date: '2027-03-20', amount: '238.00', billId: '88' },
          },
          { code: 'UNPAID_BILLS_MORE', params: { count: '3' } },
        ],
      });

      const payment = byTestId('owner-statement-warning-OPEN_PAYMENT')!;
      expect(payment.textContent).toContain(
        'Payment of €450.00 received on 15/02/2027 is not assigned – it is not in the statement.',
      );
      const paymentLink = new URL(payment.querySelector('a')!.href);
      expect(paymentLink.pathname).toBe('/accounting');
      expect(Object.fromEntries(paymentLink.searchParams)).toEqual({
        tab: 'all',
        status: 'OPEN',
        propertyId: '7',
        from: '2027-01-01',
        to: '2027-03-31',
      });
      const bill = byTestId('owner-statement-warning-UNPAID_BILL')!;
      expect(bill.textContent).toContain(
        'Bill of 20/03/2027 over €238.00 is not paid – it is not in the statement.',
      );
      const billLink = new URL(bill.querySelector('a')!.href);
      expect(billLink.pathname).toBe('/accounting/bills');
      expect(Object.fromEntries(billLink.searchParams)).toEqual({ propertyId: '7', year: '2027' });
      expect(byTestId('owner-statement-warning-UNPAID_BILLS_MORE')?.textContent).toContain(
        '3 more unpaid bills',
      );
    });

    it('lets clerks calculate but not finalize; final statements offer letters and email', async () => {
      const clerk = await render(statement, false);
      expect(clerk.byTestId('owner-statement-calculate')).not.toBeNull();
      expect(clerk.byTestId('owner-statement-finalize')).toBeNull();
      TestBed.resetTestingModule();

      const { fixture, byTestId } = await render({ ...statement, status: 'FINAL' });
      expect(byTestId('owner-statement-calculate')).toBeNull();
      expect(byTestId('owner-statement-letters')).not.toBeNull();
      byTestId('share-email-0')!.click();
      await fixture.whenStable();
      expect(api.invoke).toHaveBeenCalledWith(emailOwnerStatement, { id: 5, shareId: 51 });
    });
  });

  it('saves management fees and links payouts with the suggested owner', async () => {
    const api = {
      invoke: vi.fn((fn: unknown) =>
        Promise.resolve(
          fn === listManagementFees || fn === listOwnerPayouts
            ? []
            : fn === listOwnerPayoutCandidates
              ? [{ paymentId: 9, bookingDate: '2027-03-31', amount: 1500, suggestedOwnerId: 2 }]
              : fn === listPropertyOwnerships
                ? {
                    ownerships: [
                      { ownerContactId: 1, ownerName: 'Alpha, Anna' },
                      { ownerContactId: 2, ownerName: 'Beta, Bert' },
                    ],
                    shareTotals: [],
                  }
                : [],
        ),
      ),
    };
    await TestBed.configureTestingModule({
      imports: [OwnerAccountingSection, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        { provide: SaveFeedback, useValue: feedback },
        { provide: MatDialog, useValue: { open: vi.fn() } },
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(OwnerAccountingSection);
    fixture.componentRef.setInput('propertyId', 7);
    fixture.componentRef.setInput('canEdit', true);
    await fixture.whenStable();
    const section = fixture.componentInstance as unknown as {
      feeForm: { setValue(v: unknown): void };
      payoutForm: { controls: { paymentId: { setValue(v: number): void } }; value: unknown };
      saveFee(): Promise<void>;
      suggest(id: number): void;
      link(): Promise<void>;
    };

    section.feeForm.setValue({ unitType: 'APARTMENT', amount: 25, month: '2020-01' });
    await section.saveFee();
    expect(api.invoke).toHaveBeenCalledWith(saveManagementFee, {
      propertyId: 7,
      body: { unitType: 'APARTMENT', monthlyNetAmount: 25, validFrom: '2020-01-01' },
    });

    section.payoutForm.controls.paymentId.setValue(9);
    section.suggest(9);
    await section.link();
    expect(api.invoke).toHaveBeenCalledWith(createOwnerPayout, {
      propertyId: 7,
      body: { paymentId: 9, ownerContactId: 2 },
    });
  });

  it('says why nothing can be chosen when the property has no open outgoing payment', async () => {
    const api = {
      invoke: vi.fn((fn: unknown) =>
        Promise.resolve(fn === listPropertyOwnerships ? { ownerships: [], shareTotals: [] } : []),
      ),
    };
    await TestBed.configureTestingModule({
      imports: [OwnerAccountingSection, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        { provide: SaveFeedback, useValue: { saved: vi.fn(), failed: vi.fn() } },
        { provide: MatDialog, useValue: { open: vi.fn() } },
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(OwnerAccountingSection);
    fixture.componentRef.setInput('propertyId', 7);
    fixture.componentRef.setInput('canEdit', true);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    expect(element.querySelector('[data-testid="payout-none"]')).not.toBeNull();
    expect(element.querySelector('[data-testid="payout-payment"]')).toBeNull();
  });
});
