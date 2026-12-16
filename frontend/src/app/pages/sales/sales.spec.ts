import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialog, MatDialogRef } from '@angular/material/dialog';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { provideRouter } from '@angular/router';

import {
  Api,
  OwnershipResponse,
  SaleRequest,
  checkSale,
  listContacts,
  listPropertyOwnerships,
  recordSale,
} from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { SaleWizard } from './sale-wizard';
import { buyerShares, equal, format, multiply, reduce, sum, within } from './sales';

describe('share arithmetic', () => {
  it('reduces, adds, multiplies and compares exactly', () => {
    expect(format(reduce({ numerator: 2, denominator: 4 }))).toBe('1/2');
    expect(
      format(
        sum([
          { numerator: 1, denominator: 3 },
          { numerator: 1, denominator: 6 },
        ]),
      ),
    ).toBe('1/2');
    expect(
      format(multiply({ numerator: 1, denominator: 2 }, { numerator: 2, denominator: 3 })),
    ).toBe('1/3');
    expect(equal({ numerator: 2, denominator: 4 }, { numerator: 1, denominator: 2 })).toBe(true);
    expect(within({ numerator: 1, denominator: 3 }, { numerator: 2, denominator: 3 })).toBe(true);
    expect(within({ numerator: 3, denominator: 4 }, { numerator: 2, denominator: 3 })).toBe(false);
    expect(within({ numerator: 0, denominator: 1 }, { numerator: 1, denominator: 1 })).toBe(false);
  });

  it('gives the buyers their part of what is sold', () => {
    // A co-owner's 1/2 sold to two buyers in equal parts: 1/4 each.
    expect(
      buyerShares({ numerator: 1, denominator: 2 }, [
        { numerator: 1, denominator: 2 },
        { numerator: 1, denominator: 2 },
      ]).map(format),
    ).toEqual(['1/4', '1/4']);
  });
});

describe('SaleWizard', () => {
  const ownership = (patch: Partial<OwnershipResponse>): OwnershipResponse => ({
    id: 1,
    ownerContactId: 10,
    ownerName: 'Alpha, Anna',
    propertyId: 5,
    propertyName: 'Lindenhof',
    shareNumerator: 1,
    shareDenominator: 1,
    status: 'CURRENT',
    letterRecipient: false,
    version: 0,
    ...patch,
  });

  async function render(unitId?: number) {
    const api = {
      invoke: vi.fn((fn: unknown) => {
        switch (fn) {
          case listPropertyOwnerships:
            return Promise.resolve({
              ownerships: [
                ownership({ id: 1, unitId: 30, unitName: 'W3' }),
                ownership({ id: 2, unitId: 31, unitName: 'W4', ownerName: 'Gamma, Clara' }),
                ownership({ id: 3, unitId: 32, unitName: 'W5', status: 'FORMER' }),
              ],
              shareTotals: [],
            });
          case listContacts:
            return Promise.resolve({ items: [], page: 0, size: 10, totalItems: 0 });
          case checkSale:
            return Promise.resolve({
              changes: [
                {
                  kind: 'END',
                  unitName: 'W3',
                  contactId: 10,
                  contactName: 'Alpha, Anna',
                  share: '1/1',
                  validTo: '2027-04-15',
                },
              ],
              leases: [],
              accounts: [],
              warnings: [{ code: 'RUNNING_PROCESSES', params: { count: '1' } }],
              skippedSteps: ['No current lease of the sold units'],
            });
          case recordSale:
            return Promise.resolve({ id: 99 });
          default:
            return Promise.resolve({});
        }
      }),
    };
    const dialogRef = { close: vi.fn() };
    await TestBed.configureTestingModule({
      imports: [SaleWizard, translocoTesting()],
      providers: [
        provideRouter([]),
        { provide: Api, useValue: api },
        { provide: MatDialogRef, useValue: dialogRef },
        { provide: MatDialog, useValue: { open: vi.fn() } },
        { provide: MAT_DIALOG_DATA, useValue: { propertyId: 5, unitId } },
        { provide: SaveFeedback, useValue: { saved: vi.fn(), failed: vi.fn() } },
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(SaleWizard);
    await fixture.whenStable();
    fixture.detectChanges();
    interface Wizard {
      items(): readonly { ownership: OwnershipResponse; selected: boolean }[];
      itemsValid(): boolean;
      buyersValid(): boolean;
      addBuyer(c: { id: number; displayName: string }): void;
      transferDate: { set(v: string): void };
      go(i: number): void;
      check(): unknown;
      record(): Promise<void>;
    }
    return {
      fixture,
      api,
      dialogRef,
      wizard: fixture.componentInstance as unknown as Wizard,
      element: fixture.nativeElement as HTMLElement,
    };
  }

  it('preselects the unit, splits the buyers and records the sale', async () => {
    const { api, dialogRef, wizard, fixture, element } = await render(30);
    // Former ownerships are not offered; the unit's current one is preselected.
    expect(wizard.items().map((i) => i.ownership.id)).toEqual([1, 2]);
    expect(wizard.items().map((i) => i.selected)).toEqual([true, false]);
    expect(wizard.itemsValid()).toBe(true);

    expect(wizard.buyersValid()).toBe(false);
    wizard.addBuyer({ id: 20, displayName: 'Beta, Bert' });
    wizard.addBuyer({ id: 21, displayName: 'Delta, Dora' });
    expect(wizard.buyersValid()).toBe(true);
    wizard.transferDate.set('2027-04-16');

    wizard.go(3);
    await fixture.whenStable();
    fixture.detectChanges();
    expect(wizard.check()).not.toBeNull();
    expect(element.querySelector('[data-testid="sale-warning-RUNNING_PROCESSES"]')).toBeTruthy();

    await wizard.record();
    const call = (api.invoke.mock.calls as unknown as [unknown, unknown][]).find(
      (c) => c[0] === recordSale,
    )!;
    const body = (call[1] as { propertyId: number; body: SaleRequest }).body;
    expect(body.transferDate).toBe('2027-04-16');
    expect(body.items).toEqual([
      {
        sellerOwnershipId: 1,
        soldShareNumerator: 1,
        soldShareDenominator: 1,
        buyers: [
          { contactId: 20, shareNumerator: 1, shareDenominator: 2 },
          { contactId: 21, shareNumerator: 1, shareDenominator: 2 },
        ],
      },
    ]);
    expect(dialogRef.close).toHaveBeenCalledWith({ id: 99 });
  });

  it('needs a selected item and complete parts', async () => {
    const { wizard } = await render();
    expect(wizard.items().every((i) => !i.selected)).toBe(true);
    expect(wizard.itemsValid()).toBe(false);
  });
});
