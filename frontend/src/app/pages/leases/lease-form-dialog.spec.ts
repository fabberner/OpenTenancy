import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';

import {
  Api,
  LeaseResponse,
  createLease,
  listContacts,
  listProperties,
  listUnits,
  updateLease,
} from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { LeaseFormData, LeaseFormDialog } from './lease-form-dialog';

describe('LeaseFormDialog', () => {
  const feedback = { saved: vi.fn(), failed: vi.fn() };
  const close = vi.fn();
  let api: { invoke: ReturnType<typeof vi.fn> };

  async function render(data: LeaseFormData) {
    close.mockReset();
    api = {
      invoke: vi.fn((fn: unknown) => {
        if (fn === listProperties) {
          return Promise.resolve({
            items: [{ id: 7, name: 'Lindenhof', archived: false }],
            page: 0,
            size: 100,
            totalItems: 1,
          });
        }
        if (fn === listUnits) {
          return Promise.resolve([
            { id: 21, name: 'WE 01', type: 'APARTMENT', buildingId: 1, version: 0 },
            { id: 22, name: 'TG 01', type: 'PARKING_SPACE', buildingId: 1, version: 0 },
          ]);
        }
        if (fn === listContacts) {
          return Promise.resolve({
            items: [{ id: 3, kind: 'PERSON', displayName: 'Schulz, Jonas' }],
            page: 0,
            size: 10,
            totalItems: 1,
          });
        }
        return Promise.resolve({ id: 1 });
      }),
    };
    await TestBed.configureTestingModule({
      imports: [LeaseFormDialog, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        { provide: SaveFeedback, useValue: feedback },
        { provide: MatDialogRef, useValue: { close } },
        { provide: MAT_DIALOG_DATA, useValue: data },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(LeaseFormDialog);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    const type = (testId: string, value: string) => {
      const input = byTestId(testId) as HTMLInputElement;
      input.value = value;
      input.dispatchEvent(new Event('input'));
      input.dispatchEvent(new Event('blur'));
    };
    const option = async (testId: string) => {
      document.querySelector<HTMLElement>(`[data-testid="${testId}"]`)!.click();
      await fixture.whenStable();
    };
    const open = async (testId: string) => {
      byTestId(testId)!.click();
      await fixture.whenStable();
    };
    /** The assistant of a new lease (requirement 138): on to the next step. */
    const next = async () => {
      byTestId('lease-next')!.click();
      await fixture.whenStable();
    };
    return { fixture, byTestId, type, option, open, next };
  }

  it('creates an activated lease with tenant, rent, deposit and persons in four steps', async () => {
    const { fixture, byTestId, type, option, open, next } = await render({ propertyId: 7 });

    await open('lease-units');
    await option('lease-unit-21');
    await option('lease-unit-22');
    await next();
    type('lease-start', '2026-12-01');
    await next();
    const search = byTestId('lease-tenant-search') as HTMLInputElement;
    search.dispatchEvent(new Event('focusin'));
    type('lease-tenant-search', 'Sch');
    await fixture.whenStable();
    await option('lease-tenant-option-3');
    type('rent-component-amount-0', '780');
    type('rent-component-amount-1', '180');
    await open('lease-deposit-type');
    await option('lease-deposit-type-CASH');
    type('lease-deposit-amount', '2340');
    type('lease-persons', '2');
    await next();
    expect(byTestId('lease-summary')?.textContent).toContain('€960.00');
    byTestId('lease-save')!.click();
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(createLease, {
      body: {
        unitIds: [21, 22],
        usage: 'RESIDENTIAL',
        startDate: '2026-12-01',
        noticePeriodMonths: 3,
        rentType: 'STANDARD',
        propertyId: 7,
        parties: [{ contactId: 3, role: 'TENANT' }],
        rentComponents: [
          { type: 'BASE_RENT', amount: 780 },
          { type: 'UTILITY_PREPAYMENT', amount: 180 },
        ],
        deposit: { type: 'CASH', amount: 2340 },
        numberOfPersons: 2,
        activate: true,
      },
    });
    expect(close).toHaveBeenCalledWith({ id: 1 });
  });

  it('checks each step: an end after the start, then a tenant for an activated lease', async () => {
    const { byTestId, type, option, open, next } = await render({ propertyId: 7 });

    await next();
    expect(byTestId('lease-start')!.closest('[hidden]')).not.toBeNull();
    await open('lease-units');
    await option('lease-unit-21');
    await next();
    type('lease-start', '2026-12-01');
    type('lease-end', '2026-11-30');
    await next();
    expect(byTestId('lease-end-error')?.textContent).toBeTruthy();
    type('lease-end', '');
    await next();
    type('rent-component-amount-0', '780');
    type('rent-component-amount-1', '180');
    await next();

    expect(byTestId('lease-tenant-required')).not.toBeNull();
    expect(byTestId('lease-summary')!.closest('[hidden]')).not.toBeNull();
    expect(api.invoke).not.toHaveBeenCalledWith(createLease, expect.anything());
  });

  it('changes an existing lease with its version', async () => {
    const lease = {
      id: 5,
      jurisdiction: 'DE',
      propertyId: 7,
      propertyName: 'Lindenhof',
      propertyArchived: false,
      usage: 'RESIDENTIAL',
      startDate: '2019-04-01',
      noticePeriodMonths: 3,
      rentType: 'STANDARD',
      status: 'ACTIVE',
      units: [{ id: 21, name: 'WE 01', type: 'APARTMENT', buildingName: 'Haus A' }],
      parties: [],
      rentTerms: [],
      occupancy: [],
      depositAboveLimit: false,
      noCurrentTenant: false,
      version: 4,
    } as LeaseResponse;
    const { fixture, byTestId, type } = await render({ lease });

    type('lease-end', '2027-03-31');
    byTestId('lease-save')!.click();
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(updateLease, {
      id: 5,
      body: {
        unitIds: [21],
        usage: 'RESIDENTIAL',
        startDate: '2019-04-01',
        endDate: '2027-03-31',
        noticePeriodMonths: 3,
        rentType: 'STANDARD',
        version: 4,
      },
    });
  });

  it('enters the steps of a stepped rent with a new lease (requirement 222)', async () => {
    const { fixture, byTestId, type, option, open, next } = await render({ propertyId: 7 });

    await open('lease-units');
    await option('lease-unit-21');
    await next();
    type('lease-start', '2027-03-01');
    await next();
    // Only a stepped rent has steps.
    expect(byTestId('rent-steps')).toBeNull();
    await fixture.whenStable();
    (
      fixture.componentInstance as unknown as {
        form: { controls: { rentType: { setValue(v: string): void } } };
      }
    ).form.controls.rentType.setValue('STEPPED');
    fixture.detectChanges();
    await fixture.whenStable();
    expect(byTestId('rent-steps')).not.toBeNull();

    const search = byTestId('lease-tenant-search') as HTMLInputElement;
    search.dispatchEvent(new Event('focusin'));
    type('lease-tenant-search', 'Sch');
    await fixture.whenStable();
    await option('lease-tenant-option-3');
    type('rent-component-amount-0', '800');
    type('rent-component-amount-1', '150');
    byTestId('rent-step-add')!.click();
    byTestId('rent-step-add')!.click();
    fixture.detectChanges();
    await fixture.whenStable();
    type('rent-step-date-0', '2028-03-01');
    type('rent-step-amount-0', '830');
    type('rent-step-date-1', '2029-03-01');
    type('rent-step-amount-1', '860');
    await next();
    expect(byTestId('lease-summary-steps')?.textContent).toContain('€830.00');
    expect(byTestId('lease-summary-steps')?.textContent).toContain('€860.00');
    byTestId('lease-save')!.click();
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(createLease, {
      body: expect.objectContaining({
        rentType: 'STEPPED',
        steps: [
          { validFrom: '2028-03-01', baseRent: 830 },
          { validFrom: '2029-03-01', baseRent: 860 },
        ],
      }),
    });
  });

  it('shows past steps read-only and sends the future ones when editing (decision 642)', async () => {
    const term = (id: number, validFrom: string, reason: string, base: number) => ({
      id,
      validFrom,
      reason,
      components: [
        { type: 'BASE_RENT', amount: base },
        { type: 'UTILITY_PREPAYMENT', amount: 150 },
      ],
      total: base + 150,
      current: false,
      version: 2,
    });
    const lease = {
      id: 5,
      jurisdiction: 'DE',
      propertyId: 7,
      propertyName: 'Lindenhof',
      propertyArchived: false,
      usage: 'RESIDENTIAL',
      startDate: '2020-03-01',
      rentType: 'STEPPED',
      status: 'ACTIVE',
      units: [{ id: 21, name: 'WE 01', type: 'APARTMENT', buildingName: 'Haus A' }],
      parties: [],
      rentTerms: [
        term(1, '2020-03-01', 'INITIAL', 800),
        term(2, '2021-03-01', 'STEP', 830),
        term(3, '2099-03-01', 'STEP', 990),
      ],
      occupancy: [],
      depositAboveLimit: false,
      noCurrentTenant: false,
      version: 4,
    } as LeaseResponse;
    const { fixture, byTestId, type } = await render({ lease });

    expect(byTestId('rent-steps-past')?.textContent).toContain('€830.00');
    expect(byTestId('rent-steps-past-hint')?.textContent).toContain('Change rent');
    expect((byTestId('rent-step-date-0') as HTMLInputElement).value).toBeTruthy();
    expect(byTestId('rent-step-date-1')).toBeNull();
    type('rent-step-amount-0', '1000');
    byTestId('lease-save')!.click();
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(updateLease, {
      id: 5,
      body: expect.objectContaining({
        rentType: 'STEPPED',
        steps: [{ validFrom: '2099-03-01', baseRent: 1000, termId: 3, version: 2 }],
      }),
    });

    // Another rent type removes the future steps.
    api.invoke.mockClear();
    (
      fixture.componentInstance as unknown as {
        form: { controls: { rentType: { setValue(v: string): void } } };
      }
    ).form.controls.rentType.setValue('STANDARD');
    fixture.detectChanges();
    await fixture.whenStable();
    expect(byTestId('lease-steps-removed')?.textContent).toContain('removes the future rent steps');
    byTestId('lease-save')!.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(updateLease, {
      id: 5,
      body: expect.objectContaining({ rentType: 'STANDARD', steps: [] }),
    });
  });

  it('keeps the own due date of the rent and checks its day', async () => {
    // Requirement 066: day of the month 1-28.
    const lease = {
      id: 5,
      jurisdiction: 'DE',
      propertyId: 7,
      propertyName: 'Lindenhof',
      propertyArchived: false,
      usage: 'RESIDENTIAL',
      startDate: '2019-04-01',
      rentType: 'STANDARD',
      rentDueRule: 'DAY_OF_MONTH',
      rentDueDay: 15,
      status: 'ACTIVE',
      units: [{ id: 21, name: 'WE 01', type: 'APARTMENT', buildingName: 'Haus A' }],
      parties: [],
      rentTerms: [],
      occupancy: [],
      depositAboveLimit: false,
      noCurrentTenant: false,
      version: 4,
    } as LeaseResponse;
    const { fixture, byTestId, type } = await render({ lease });

    type('lease-rent-due-day', '31');
    byTestId('lease-save')!.click();
    await fixture.whenStable();
    expect(api.invoke).not.toHaveBeenCalledWith(updateLease, expect.anything());
    expect(byTestId('lease-rent-due-day-error')).not.toBeNull();

    type('lease-rent-due-day', '15');
    byTestId('lease-save')!.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(updateLease, {
      id: 5,
      body: expect.objectContaining({ rentDueRule: 'DAY_OF_MONTH', rentDueDay: 15 }),
    });
  });
});
