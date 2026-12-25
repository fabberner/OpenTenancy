import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { MatDialog } from '@angular/material/dialog';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';

import { Api, listPriceIndexValues, listRentAdjustments, savePriceIndexValue } from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { BulkDialog } from '../bulk/bulk-dialog';
import { RentAdjustmentsPage } from './rent-adjustments-page';
import { dialogSize } from '../../core/dialog/dialog-size';

describe('RentAdjustmentsPage', () => {
  const feedback = { saved: vi.fn(), failed: vi.fn() };
  const canEditMasterData = signal(true);
  const canRunBulk = signal(true);
  const dialog = { open: vi.fn(() => ({ afterClosed: () => of(undefined) })) };
  let api: { invoke: ReturnType<typeof vi.fn> };

  beforeEach(async () => {
    api = {
      invoke: vi.fn((fn: unknown) => {
        if (fn === listRentAdjustments) {
          return Promise.resolve([
            {
              leaseId: 2,
              reference: 'M-000002',
              propertyName: 'Wohnanlage Lindenhof',
              unitNames: ['WE 02'],
              tenantNames: ['Neumann, Lena'],
              rentType: 'INDEX',
              currentBaseRent: 610,
              lastChange: '2021-09-01',
              earliestEffect: '2022-09-01',
              maxBaseRent: 731.41,
              latestIndexMonth: '2026-10-01',
              latestIndexValue: 123.5,
              indexBase: 103,
              subsidized: false,
              propertyId: 1,
            },
            {
              leaseId: 1,
              reference: 'M-000001',
              propertyName: 'Wohnanlage Lindenhof',
              unitNames: ['WE 01'],
              tenantNames: ['Schulz, Jonas'],
              rentType: 'STANDARD',
              currentBaseRent: 820,
              lastChange: '2019-04-01',
              earliestEffect: '2027-03-01',
              maxBaseRent: 984,
              subsidized: false,
              openIncreaseStatus: 'DRAFT',
              openIncreaseId: 7,
              propertyId: 1,
            },
          ]);
        }
        if (fn === listPriceIndexValues) {
          return Promise.resolve([{ month: '2026-10-01', value: 123.5 }]);
        }
        return Promise.resolve({ month: '2026-11-01', value: 123.7 });
      }),
    };
    await TestBed.configureTestingModule({
      imports: [RentAdjustmentsPage, translocoTesting()],
      providers: [
        provideRouter([]),
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
        { provide: Api, useValue: api },
        { provide: SaveFeedback, useValue: feedback },
        { provide: MatDialog, useValue: dialog },
        {
          provide: CurrentUserService,
          useValue: { canEditMasterData, canRunBulk, canApproveLeases: () => true },
        },
      ],
    }).compileComponents();
  });

  async function render() {
    const fixture = TestBed.createComponent(RentAdjustmentsPage);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    return { fixture, element, byTestId };
  }

  it('shows the next possible adjustment with the index rent', async () => {
    const { byTestId } = await render();

    const row = byTestId('adjustment-2')!.textContent!;
    expect(row).toContain('Neumann, Lena');
    expect(row).toContain('Index rent');
    expect(row).toContain('€731.41');
    expect(row).toContain('Index 103 → 123.5 (2026-10)');
    expect(byTestId('adjustment-next-2')?.textContent).toContain('Effective from 01/09/2022');
  });

  it('shows the next step of a stepped rent, none without steps and no adjustment for a subsidized flat', async () => {
    const stepped = {
      reference: 'M-000006',
      propertyName: 'Altbau Gartenstraße',
      unitNames: ['Wohnung 1'],
      tenantNames: ['Hoffmann, Tim'],
      rentType: 'STEPPED',
      currentBaseRent: 1150,
      lastChange: '2024-08-01',
      subsidized: false,
      propertyId: 2,
    };
    const step = { nextStepDate: '2027-08-01', nextStepBaseRent: 1180 };
    api.invoke.mockImplementation((fn: unknown) =>
      Promise.resolve(
        fn === listRentAdjustments
          ? [
              { ...stepped, ...step, leaseId: 6 },
              { ...stepped, leaseId: 7 },
              { ...stepped, ...step, leaseId: 8, subsidized: true },
            ]
          : [],
      ),
    );
    const { byTestId } = await render();

    expect(byTestId('adjustment-next-6')?.textContent).toContain('Next step 01/08/2027');
    expect(byTestId('adjustment-6')?.textContent).toContain('€1,180.00');
    expect(byTestId('adjustment-next-7')?.textContent).not.toContain('Next step');
    expect(byTestId('adjustment-next-8')?.textContent).toContain('Subsidized housing');
  });

  it('starts bulk runs for the selected leases and their open increases', async () => {
    const { fixture, byTestId } = await render();

    // Without selection the index increases use the default selection: all index leases.
    byTestId('bulk-index')!.click();
    expect(dialog.open).toHaveBeenLastCalledWith(BulkDialog, {
      data: { kind: 'INDEX_INCREASES', selection: [] },
      ...dialogSize('m'),
    });

    byTestId('select-1')!.querySelector('input')!.click();
    await fixture.whenStable();
    byTestId('bulk-comparative')!.click();
    expect(dialog.open).toHaveBeenLastCalledWith(BulkDialog, {
      data: {
        kind: 'COMPARATIVE_INCREASES',
        selection: [1],
        properties: [{ id: 1, name: 'Wohnanlage Lindenhof' }],
      },
      ...dialogSize('m'),
    });
    byTestId('bulk-receipt')!.click();
    expect(dialog.open).toHaveBeenLastCalledWith(BulkDialog, {
      data: { kind: 'RECORD_INCREASE_RECEIPT', selection: [7] },
      ...dialogSize('m'),
    });
  });

  it('offers no bulk runs without the permission', async () => {
    canRunBulk.set(false);
    const { byTestId } = await render();
    expect(byTestId('bulk-bar')).toBeNull();
    expect(byTestId('select-1')).toBeNull();
    canRunBulk.set(true);
  });

  it('records a price index value', async () => {
    const { fixture, element, byTestId } = await render();
    element.querySelectorAll<HTMLElement>('[role="tab"]')[1].click();
    await fixture.whenStable();

    const month = byTestId('index-month') as HTMLInputElement;
    month.value = '2026-11';
    month.dispatchEvent(new Event('input'));
    const value = byTestId('index-value') as HTMLInputElement;
    value.value = '123.7';
    value.dispatchEvent(new Event('input'));
    byTestId('index-save')!.click();
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(savePriceIndexValue, {
      body: { month: '2026-11-01', value: 123.7 },
    });
  });
});
