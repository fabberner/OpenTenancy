import { HttpErrorResponse } from '@angular/common/http';
import { Type } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import {
  Api,
  BudgetDetailsResponse,
  CommunityResponse,
  CommunityStatementResponse,
  activateBudget,
  calculateCommunityStatement,
  createCommunity,
  finalizeCommunityStatement,
  getCommunityStatement,
  getBudget,
  getPropertyCommunity,
  getUnitAccount,
  listCommunityUnits,
  listCostTypes,
  listReserves,
  saveBudgetLines,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { BudgetPage } from './budget-page';
import { CommunitySection } from './community-section';
import { CommunityStatementPage } from './community-statement-page';
import { UnitAccountPage } from './unit-account-page';

const community: CommunityResponse = {
  id: 5,
  name: 'WEG Ahornweg 5',
  propertyId: 7,
  propertyName: 'Ahornweg 5',
  propertyArchived: false,
  totalShares: 1000,
  votingPrinciple: 'HEAD',
  saleConsentRequired: false,
  version: 0,
};

const notFound = new HttpErrorResponse({ status: 404 });

function user(canEdit: boolean) {
  return {
    canEditCondominium: () => canEdit,
    canApproveAccounting: () => canEdit,
    canEditAccounting: () => canEdit,
  };
}

async function setUp<T>(component: Type<T>, api: unknown, canEdit = true) {
  await TestBed.configureTestingModule({
    imports: [component, translocoTesting()],
    providers: [
      provideRouter([]),
      { provide: Api, useValue: api },
      { provide: CurrentUserService, useValue: user(canEdit) },
      { provide: SaveFeedback, useValue: { saved: vi.fn(), failed: vi.fn() } },
    ],
  }).compileComponents();
  const fixture = TestBed.createComponent(component);
  const element = fixture.nativeElement as HTMLElement;
  const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
  return { fixture, element, byTestId };
}

function type(input: HTMLElement | null, value: string): void {
  const el = input as HTMLInputElement;
  el.value = value;
  el.dispatchEvent(new Event('input'));
}

describe('CommunitySection (requirement 029)', () => {
  it('shows the units with their shares and warns if they do not add up', async () => {
    const api = {
      invoke: vi.fn((fn: unknown) => {
        if (fn === getPropertyCommunity) return Promise.resolve(community);
        if (fn === listCommunityUnits) {
          return Promise.resolve([
            { unitId: 1, name: 'W1', type: 'APARTMENT', share: 300, owners: ['Ahorn, Olivia'] },
            { unitId: 2, name: 'W2', type: 'APARTMENT', share: 250, owners: [] },
          ]);
        }
        return Promise.resolve(undefined);
      }),
    };
    const { fixture, element, byTestId } = await setUp(CommunitySection, api, false);
    fixture.componentRef.setInput('propertyId', 7);
    fixture.componentRef.setInput('canEdit', false);
    await fixture.whenStable();

    expect(element.textContent).toContain('WEG Ahornweg 5');
    expect(element.textContent).toContain('Ahorn, Olivia');
    expect(byTestId('community-shares-warning')?.textContent).toContain('550');
    expect(byTestId('community-open')).not.toBeNull();
  });

  it('is hidden for readers if the property is no WEG; editors can set one up', async () => {
    const api = {
      invoke: vi.fn((fn: unknown) => {
        if (fn === getPropertyCommunity) return Promise.reject(notFound);
        if (fn === createCommunity) return Promise.resolve(community);
        return Promise.resolve([]);
      }),
    };
    const reader = await setUp(CommunitySection, api, false);
    reader.fixture.componentRef.setInput('propertyId', 7);
    reader.fixture.componentRef.setInput('canEdit', false);
    await reader.fixture.whenStable();
    expect(reader.byTestId('community-section')).toBeNull();
    TestBed.resetTestingModule();

    const { fixture, byTestId } = await setUp(CommunitySection, api);
    fixture.componentRef.setInput('propertyId', 7);
    fixture.componentRef.setInput('propertyName', 'Ahornweg 5');
    fixture.componentRef.setInput('canEdit', true);
    await fixture.whenStable();
    byTestId('community-setup')!.click();
    await fixture.whenStable();
    (byTestId('community-create') as HTMLButtonElement).click();
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(createCommunity, {
      propertyId: 7,
      body: {
        name: 'WEG Ahornweg 5',
        totalShares: 1000,
        votingPrinciple: 'HEAD',
        saleConsentRequired: false,
      },
    });
    expect(byTestId('community-open')).not.toBeNull();
  });
});

describe('BudgetPage (requirement 029)', () => {
  const draft: BudgetDetailsResponse = {
    budget: { id: 9, communityId: 5, year: 2027, status: 'DRAFT', continues: true, version: 1 },
    lines: [{ id: 1, kind: 'FEE', description: 'Verwalter', amount: 1200, allocationKey: 'UNITS' }],
    units: [
      { unitId: 1, unitName: 'W1', share: 300, lines: { '1': 600 }, yearTotal: 600, monthly: 50 },
      { unitId: 2, unitName: 'W2', share: 700, lines: { '1': 600 }, yearTotal: 600, monthly: 50 },
    ],
    undistributedLines: [],
    monthlyTotal: 100,
    yearTotal: 1200,
  };

  function api(details: BudgetDetailsResponse) {
    return {
      invoke: vi.fn((fn: unknown) => {
        if (fn === getBudget) return Promise.resolve(details);
        if (fn === listCostTypes || fn === listReserves) return Promise.resolve([]);
        if (fn === saveBudgetLines) return Promise.resolve(details);
        if (fn === activateBudget) {
          return Promise.resolve({
            ...details,
            budget: { ...details.budget, status: 'ACTIVE', activeFrom: '2027-01-01', version: 2 },
          });
        }
        return Promise.resolve(undefined);
      }),
    };
  }

  it('saves the lines and shows the house money per unit', async () => {
    const mock = api(draft);
    const { fixture, byTestId } = await setUp(BudgetPage, mock);
    fixture.componentRef.setInput('id', '9');
    await fixture.whenStable();

    expect(byTestId('monthly-total')?.textContent).toContain('100.00');
    expect(byTestId('monthly-W1')?.textContent).toContain('50.00');

    type(byTestId('line-amount'), '2400');
    byTestId('lines-save')!.click();
    await fixture.whenStable();

    expect(mock.invoke).toHaveBeenCalledWith(saveBudgetLines, {
      id: 9,
      body: {
        version: 1,
        lines: [
          {
            kind: 'FEE',
            costTypeId: undefined,
            reserveId: undefined,
            description: 'Verwalter',
            amount: 2400,
            allocationKey: 'UNITS',
          },
        ],
      },
    });
  });

  it('activates the draft with the resolution; then lines are read-only', async () => {
    const mock = api(draft);
    const { fixture, byTestId } = await setUp(BudgetPage, mock);
    fixture.componentRef.setInput('id', '9');
    await fixture.whenStable();

    type(byTestId('activation-resolution'), '2026-12-10');
    byTestId('activate')!.click();
    await fixture.whenStable();

    expect(mock.invoke).toHaveBeenCalledWith(activateBudget, {
      id: 9,
      body: {
        activeFrom: '2027-01',
        resolutionDate: '2026-12-10',
        resolutionReference: undefined,
        continues: true,
        version: 1,
      },
    });
    expect(byTestId('budget-status')?.textContent).toContain('Active');
    expect(byTestId('lines-save')).toBeNull();
    expect((byTestId('line-amount') as HTMLInputElement).disabled).toBe(true);
  });
});

describe('UnitAccountPage (requirement 029)', () => {
  it('shows charges and payments with the running balance', async () => {
    const api = {
      invoke: vi.fn((fn: unknown) =>
        fn === getUnitAccount
          ? Promise.resolve({
              account: {
                id: 3,
                reference: 'W-000001',
                unitId: 1,
                unitName: 'W1',
                owners: ['Ahorn, Olivia'],
                validFrom: '2026-01-01',
              },
              charged: 590,
              paid: 295,
              balance: 295,
              entries: [
                {
                  payment: false,
                  date: '2026-02-04',
                  type: 'HOUSE_MONEY',
                  amount: 295,
                  open: 295,
                  balance: 295,
                },
                { payment: true, date: '2026-01-05', amount: 295, balance: 0 },
              ],
            })
          : Promise.resolve(undefined),
      ),
    };
    const { fixture, byTestId } = await setUp(UnitAccountPage, api, false);
    fixture.componentRef.setInput('id', '3');
    await fixture.whenStable();

    expect(byTestId('unit-account-title')?.textContent).toContain('W-000001');
    expect(byTestId('unit-account-balance')?.textContent).toContain('295.00');
    const entries = byTestId('unit-account-entries')?.textContent ?? '';
    expect(entries).toContain('House money');
    expect(entries).toContain('Payment');
  });
});

describe('CommunityStatementPage (requirement 030)', () => {
  function statement(error: boolean): CommunityStatementResponse {
    return {
      statement: {
        id: 11,
        communityId: 5,
        year: 2025,
        status: 'DRAFT',
        correction: false,
        allocatedTotal: 12600,
        settlement: 600,
        version: 1,
      },
      propertyId: 7,
      communityName: 'WEG Ahornweg 5',
      propertyArchived: false,
      lines: [
        {
          id: 'cost-1',
          kind: 'COST',
          costTypeId: 1,
          label: 'Versicherung',
          amount: 2400,
          apportionable: 2400,
          laborCost: 0,
          keys: ['CO_OWNERSHIP_SHARE'],
          totalBasis: 1000,
          undistributed: false,
        },
      ],
      advancesDue: 12000,
      advancesPaid: 11795,
      expenses: [],
      withdrawals: [],
      checks: error ? [{ code: 'BANK_DIFFERENCE', error: true, amount: 100 }] : [],
      assets: {
        reserves: [
          {
            reserveId: 1,
            name: 'Erhaltungsrücklage',
            opening: 20000,
            contributions: 3600,
            withdrawals: 5000,
            closing: 18600,
          },
        ],
        bank: [],
        bankTotal: 0,
        claims: [],
        claimsTotal: 0,
        liabilities: [],
        liabilitiesTotal: 0,
      },
      units: [
        {
          id: 21,
          unitId: 1,
          unitName: 'W1',
          reference: 'W-000001',
          allocatedTotal: 3720,
          advancesDue: 3540,
          advancesPaid: 3540,
          settlement: 180,
          apportionable: 2340,
          laborCost: 1200,
          lines: [],
          formerOwners: [],
        },
      ],
    };
  }

  function api(details: CommunityStatementResponse) {
    return {
      invoke: vi.fn((fn: unknown) => {
        if (fn === getCommunityStatement || fn === calculateCommunityStatement)
          return Promise.resolve(details);
        if (fn === finalizeCommunityStatement) {
          return Promise.resolve({
            ...details,
            statement: { ...details.statement, status: 'FINAL', version: 2 },
          });
        }
        return Promise.resolve(undefined);
      }),
    };
  }

  it('shows the settlements and finalizes with the resolution', async () => {
    const mock = api(statement(false));
    const { fixture, byTestId } = await setUp(CommunityStatementPage, mock);
    fixture.componentRef.setInput('id', '11');
    await fixture.whenStable();

    expect(byTestId('statement-total')?.textContent).toContain('12,600.00');
    expect(byTestId('statement-lines')?.textContent).toContain('Versicherung');

    type(byTestId('finalize-resolution'), '2026-05-10');
    type(byTestId('finalize-reference'), 'TOP 3');
    byTestId('finalize-submit')!.click();
    await fixture.whenStable();

    expect(mock.invoke).toHaveBeenCalledWith(finalizeCommunityStatement, {
      id: 11,
      body: { resolutionDate: '2026-05-10', resolutionReference: 'TOP 3', version: 1 },
    });
    expect(byTestId('statement-status')?.textContent).toContain('Final');
    expect(byTestId('finalize-submit')).toBeNull();
    expect(byTestId('statement-recalculate')).toBeNull();
  });

  it('blocks finalizing while the checks have errors; readers only download', async () => {
    const { fixture, byTestId } = await setUp(CommunityStatementPage, api(statement(true)), false);
    fixture.componentRef.setInput('id', '11');
    await fixture.whenStable();

    expect(byTestId('statement-errors')?.textContent).toContain('1 error');
    expect(byTestId('finalize-submit')).toBeNull();
    expect(byTestId('statement-recalculate')).toBeNull();
    expect(byTestId('statement-pdf')).not.toBeNull();
  });
});
