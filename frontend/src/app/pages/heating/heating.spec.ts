import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialog, MatDialogRef } from '@angular/material/dialog';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';

import {
  Api,
  HeatingSetupResponse,
  createFuelStock,
  createHeatingSetup,
  listFuelStocks,
  listHeatingSetups,
  listMeters,
} from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { HeatingSection } from './heating-section';
import { HeatingSetupDialog } from './heating-setup-dialog';

const oil: HeatingSetupResponse = {
  id: 3,
  validFrom: '2025-01-01',
  system: 'HEATING',
  fuel: 'OIL',
  heatingMeterType: 'HEAT_COST_ALLOCATOR',
  heatingPercent: 70,
  version: 0,
};

describe('HeatingSection (requirement 028)', () => {
  async function render(setups: HeatingSetupResponse[], canEdit = true) {
    const api = {
      invoke: vi.fn((fn: unknown) => {
        switch (fn) {
          case listHeatingSetups:
            return Promise.resolve(setups);
          case listFuelStocks:
            return Promise.resolve([{ id: 1, date: '2024-12-31', quantity: 2000, version: 0 }]);
          case listMeters:
            return Promise.resolve([]);
          default:
            return Promise.resolve({});
        }
      }),
    };
    const dialog = { open: vi.fn(() => ({ afterClosed: () => of(undefined) })) };
    await TestBed.configureTestingModule({
      imports: [HeatingSection, translocoTesting()],
      providers: [
        provideRouter([]),
        { provide: Api, useValue: api },
        { provide: MatDialog, useValue: dialog },
        { provide: SaveFeedback, useValue: { saved: vi.fn(), failed: vi.fn() } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(HeatingSection);
    fixture.componentRef.setInput('propertyId', 7);
    fixture.componentRef.setInput('canEdit', canEdit);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    return { fixture, element, byTestId, api, dialog };
  }

  it('shows the setup and, for oil, the stocks with a form to add one', async () => {
    const { fixture, element, byTestId, api } = await render([oil]);

    expect(byTestId('heating-table')?.textContent).toContain('Heating only');
    expect(byTestId('heating-table')?.textContent).toContain('heating 70 %');
    expect(byTestId('stock-table')?.textContent).toContain('2,000');

    const date = byTestId('stock-date') as HTMLInputElement;
    date.value = '2025-12-31';
    date.dispatchEvent(new Event('input'));
    const quantity = byTestId('stock-quantity') as HTMLInputElement;
    quantity.value = '1500';
    quantity.dispatchEvent(new Event('input'));
    (byTestId('stock-add') as HTMLButtonElement).click();
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(createFuelStock, {
      propertyId: 7,
      body: { date: '2025-12-31', quantity: 1500 },
    });
    expect(element.textContent).not.toContain('No heating set up');
  });

  it('says that the metering service applies without setup; readers cannot add', async () => {
    const { byTestId } = await render([], false);

    expect(byTestId('heating-none')).not.toBeNull();
    expect(byTestId('heating-add')).toBeNull();
    expect(byTestId('stock-table')).toBeNull();
  });
});

describe('HeatingSetupDialog', () => {
  async function render() {
    const api = { invoke: vi.fn(() => Promise.resolve(oil)) };
    const ref = { close: vi.fn() };
    await TestBed.configureTestingModule({
      imports: [HeatingSetupDialog, translocoTesting()],
      providers: [
        provideRouter([]),
        { provide: Api, useValue: api },
        { provide: MatDialogRef, useValue: ref },
        { provide: SaveFeedback, useValue: { saved: vi.fn(), failed: vi.fn() } },
        {
          provide: MAT_DIALOG_DATA,
          useValue: { propertyId: 7, heatMeters: [{ id: 9, label: 'WMZ (Haus A)' }] },
        },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(HeatingSetupDialog);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    return { fixture, byTestId, api, ref };
  }

  it('rejects a consumption share above 70 % and saves a combined gas system', async () => {
    const { fixture, byTestId, api, ref } = await render();
    const percent = byTestId('heating-percent') as HTMLInputElement;
    percent.value = '80';
    percent.dispatchEvent(new Event('input'));
    (byTestId('heating-save') as HTMLButtonElement).click();
    await fixture.whenStable();
    expect(api.invoke).not.toHaveBeenCalled();

    percent.value = '70';
    percent.dispatchEvent(new Event('input'));
    (byTestId('heating-save') as HTMLButtonElement).click();
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(createHeatingSetup, {
      propertyId: 7,
      body: {
        validFrom: `${new Date().getFullYear()}-01-01`,
        system: 'COMBINED',
        fuel: 'GAS',
        heatingMeterType: 'HEAT_COST_ALLOCATOR',
        heatingPercent: 70,
        hotWaterPercent: 70,
      },
    });
    expect(ref.close).toHaveBeenCalledWith(oil);
  });
});
