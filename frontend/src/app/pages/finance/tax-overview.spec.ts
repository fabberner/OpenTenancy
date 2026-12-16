import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { MatDialog } from '@angular/material/dialog';
import { provideRouter } from '@angular/router';

import { Api, TaxOverview, getTaxOverview, listProperties } from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { suggestedRate } from './depreciation-dialog';
import {
  EXPENSE_KINDS,
  INCOME_KINDS,
  TaxOverviewPage,
  linesOf,
  taxYears,
} from './tax-overview-page';

describe('tax overview (requirement 071)', () => {
  it('lists every line in the order of the form, missing ones as zero', () => {
    const lines = linesOf(
      [
        { kind: 'PREPAYMENTS', amount: 2400, items: [] },
        { kind: 'RENT', amount: 9000, items: [{ date: '2025-12-15', text: 'M-1', amount: 9000 }] },
      ],
      INCOME_KINDS,
    );

    expect(lines.map((l) => l.kind)).toEqual([
      'RENT',
      'PREPAYMENTS',
      'STATEMENT_BALANCES',
      'OTHER_INCOME',
    ]);
    expect(lines.map((l) => l.amount)).toEqual([9000, 2400, 0, 0]);
    expect(EXPENSE_KINDS[0]).toBe('DEPRECIATION');
  });

  it('offers the last six years', () => {
    expect(taxYears(new Date(2026, 10, 29))).toEqual([2026, 2025, 2024, 2023, 2022, 2021]);
  });

  it('suggests the depreciation rate like the backend', () => {
    expect(suggestedRate(1900)).toBe(2.5);
    expect(suggestedRate(1925)).toBe(2);
    expect(suggestedRate(1972)).toBe(2);
    expect(suggestedRate(2023)).toBe(3);
    expect(suggestedRate(null)).toBe(2);
  });

  it('tells a buyer that their own purchase is not calculated (requirement 213)', async () => {
    const overview: TaxOverview = {
      year: 2026,
      propertyId: 1,
      propertyName: 'Lindenhof',
      lines: [],
      buildings: [
        {
          buildingId: 4,
          buildingName: 'Haus',
          amount: 0,
          missing: false,
          basis: 360000,
          rate: 2,
          suggestedRate: 2,
          ownAcquisitionDate: '2026-04-15',
        },
      ],
      totalIncome: 0,
      totalExpenses: 0,
      result: 0,
      unpaidBills: 0,
    };
    const api = {
      invoke: vi.fn((fn: unknown) =>
        Promise.resolve(
          fn === getTaxOverview
            ? overview
            : fn === listProperties
              ? { items: [{ id: 1, name: 'Lindenhof' }] }
              : { items: [] },
        ),
      ),
    };
    await TestBed.configureTestingModule({
      imports: [TaxOverviewPage, translocoTesting()],
      providers: [
        provideRouter([]),
        { provide: Api, useValue: api },
        { provide: MatDialog, useValue: { open: vi.fn() } },
        {
          provide: CurrentUserService,
          // Every permission flag (also those of the accounting tabs) is a function returning true.
          useValue: new Proxy({}, { get: () => () => true }),
        },
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(TaxOverviewPage);
    await fixture.whenStable();
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;

    expect(element.querySelector('[data-testid="tax-own-acquisition-4"]')?.textContent).toContain(
      'Acquired on 15/04/2026 – the depreciation of your own purchase price is not calculated here.',
    );
  });
});
