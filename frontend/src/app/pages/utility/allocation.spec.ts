import { TestBed } from '@angular/core/testing';
import { FormGroup } from '@angular/forms';
import { MAT_DIALOG_DATA, MatDialog, MatDialogRef } from '@angular/material/dialog';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';

import {
  AllocationRuleResponse,
  AllocationValueResponse,
  Api,
  BuildingResponse,
  CostTypeResponse,
  UnitResponse,
  createAllocationRule,
  createAllocationValue,
  deleteAllocationRule,
  listAllocationRules,
  listAllocationValues,
  listCostTypes,
  updateAllocationRule,
} from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { AllocationRuleDialog, AllocationRuleDialogData } from './allocation-rule-dialog';
import { AllocationSection } from './allocation-section';
import { AllocationValueDialog, AllocationValueDialogData } from './allocation-value-dialog';
import { findWithMenus } from '../../testing/menu-items';

const costType = (overrides: Partial<CostTypeResponse>): CostTypeResponse => ({
  id: 2,
  code: 'BETRKV_02_WATER_SUPPLY',
  name: 'Wasserversorgung',
  apportionableByDefault: true,
  defaultAllocationKey: 'PERSONS',
  active: true,
  expenseGroup: 'OPERATING',
  taxCategory: 'OPERATING_COSTS',
  apportionableGroup: true,
  version: 0,
  ...overrides,
});
const costTypes = [
  costType({}),
  costType({
    id: 3,
    code: 'BETRKV_01_PUBLIC_CHARGES',
    name: 'Grundsteuer',
    defaultAllocationKey: 'AREA',
  }),
  costType({ id: 4, code: 'CUSTOM_1', name: 'Alt', active: false }),
];
const rule: AllocationRuleResponse = {
  id: 9,
  costTypeId: 2,
  allocationKey: 'CONSUMPTION',
  meterType: 'COLD_WATER',
  unitScope: 'SELECTED',
  unitIds: [21, 22],
  validFrom: '2026-01-01',
  parts: [],
  version: 1,
};
const value: AllocationValueResponse = {
  id: 5,
  unitId: 21,
  allocationKey: 'CO_OWNERSHIP_SHARE',
  value: 125.5,
  version: 0,
};
const units = [
  { id: 21, label: 'WE 01' },
  { id: 22, label: 'Garage' },
];

describe('AllocationSection', () => {
  const dialog = { open: vi.fn() };
  const feedback = { saved: vi.fn(), failed: vi.fn() };
  const buildings: BuildingResponse[] = [
    { id: 11, name: 'Haus A', historicPreservation: false, version: 0 },
  ];
  const unit = (id: number, name: string): UnitResponse => ({
    id,
    buildingId: 11,
    type: 'APARTMENT',
    name,
    hasGarden: false,
    hasKitchenRoom: false,
    hasBuiltInKitchen: false,
    subsidizedHousing: false,
    subsidyEndPending: false,
    subsidyEndConfirmedInPortal: false,
    version: 0,
  });
  let api: { invoke: ReturnType<typeof vi.fn> };

  beforeEach(async () => {
    dialog.open.mockReset();
    api = {
      invoke: vi.fn((fn: unknown) => {
        if (fn === listCostTypes) return Promise.resolve(costTypes);
        if (fn === listAllocationRules) return Promise.resolve([rule]);
        if (fn === listAllocationValues) return Promise.resolve([value]);
        return Promise.resolve(undefined);
      }),
    };
    await TestBed.configureTestingModule({
      imports: [AllocationSection, translocoTesting()],
      providers: [
        provideRouter([]),
        { provide: Api, useValue: api },
        { provide: MatDialog, useValue: dialog },
        { provide: SaveFeedback, useValue: feedback },
      ],
    }).compileComponents();
  });

  async function render(canEdit = true) {
    const fixture = TestBed.createComponent(AllocationSection);
    fixture.componentRef.setInput('propertyId', 7);
    fixture.componentRef.setInput('buildings', buildings);
    fixture.componentRef.setInput('units', [unit(21, 'WE 01'), unit(22, 'Garage')]);
    fixture.componentRef.setInput('canEdit', canEdit);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => findWithMenus(element, id, () => fixture.detectChanges());
    return { fixture, byTestId };
  }

  it('opens the dialog of a rule only with the cost types', async () => {
    let loaded: (value: unknown) => void = () => undefined;
    const others = api.invoke.getMockImplementation() as (fn: unknown) => unknown;
    api.invoke.mockImplementation((fn: unknown) =>
      fn === listCostTypes ? new Promise((resolve) => (loaded = resolve)) : others(fn),
    );
    const fixture = TestBed.createComponent(AllocationSection);
    fixture.componentRef.setInput('propertyId', 7);
    fixture.componentRef.setInput('buildings', buildings);
    fixture.componentRef.setInput('units', []);
    fixture.componentRef.setInput('canEdit', true);
    fixture.detectChanges();
    const add = () =>
      (fixture.nativeElement as HTMLElement).querySelector<HTMLButtonElement>(
        '[data-testid="rule-add"]',
      )!;
    expect(add().disabled).toBe(true);

    loaded(costTypes);
    await vi.waitFor(() => expect(add().disabled).toBe(false));
  });

  it('lists rules with cost type, key, meter type and units, and the shares', async () => {
    const { byTestId } = await render();

    const row = byTestId('rule-row-9')?.textContent;
    expect(row).toContain('Wasserversorgung');
    expect(row).toContain('Consumption');
    expect(row).toContain('Cold water');
    expect(row).toContain('WE 01, Garage');
    expect(byTestId('value-table')?.textContent).toContain('125.5');
  });

  it('opens the rule dialog with cost types and units', async () => {
    dialog.open.mockReturnValue({ afterClosed: () => of(rule) });
    const { fixture, byTestId } = await render();

    byTestId('rule-add')!.click();
    await fixture.whenStable();

    expect(dialog.open).toHaveBeenCalledWith(AllocationRuleDialog, {
      data: { propertyId: 7, costTypes, units, rule: undefined },
    });
  });

  it('deletes a rule after confirmation', async () => {
    dialog.open.mockReturnValue({ afterClosed: () => of(true) });
    const { fixture, byTestId } = await render();

    byTestId('rule-delete-9')!.click();
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(deleteAllocationRule, {
      propertyId: 7,
      ruleId: 9,
      version: 1,
    });
  });

  it('offers no changes without permission', async () => {
    const { byTestId } = await render(false);

    expect(byTestId('rule-add')).toBeNull();
    expect(byTestId('value-add')).toBeNull();
    expect(byTestId('rule-edit-9')).toBeNull();
  });
});

describe('AllocationRuleDialog', () => {
  const dialogRef = { close: vi.fn() };
  const feedback = { saved: vi.fn(), failed: vi.fn() };
  let api: { invoke: ReturnType<typeof vi.fn> };

  async function render(data: AllocationRuleDialogData) {
    dialogRef.close.mockReset();
    api = { invoke: vi.fn().mockResolvedValue({ id: 9 }) };
    await TestBed.configureTestingModule({
      imports: [AllocationRuleDialog, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        { provide: SaveFeedback, useValue: feedback },
        { provide: MatDialogRef, useValue: dialogRef },
        { provide: MAT_DIALOG_DATA, useValue: data },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(AllocationRuleDialog);
    await fixture.whenStable();
    const form = (fixture.componentInstance as unknown as { form: FormGroup }).form;
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => findWithMenus(element, id, () => fixture.detectChanges());
    const submit = async () => {
      byTestId('rule-save')!.click();
      await fixture.whenStable();
    };
    return { fixture, form, byTestId, submit };
  }

  it('takes the default key of the chosen cost type and omits units outside SELECTED', async () => {
    const { form, submit } = await render({ propertyId: 7, costTypes, units });

    form.patchValue({ costTypeId: 3, validFrom: '2027-01-01' });
    expect(form.value.allocationKey).toBe('AREA');
    await submit();

    expect(api.invoke).toHaveBeenCalledWith(createAllocationRule, {
      propertyId: 7,
      body: {
        costTypeId: 3,
        allocationKey: 'AREA',
        unitScope: 'ALL',
        validFrom: '2027-01-01',
        unitIds: [],
        parts: [],
      },
    });
    expect(dialogRef.close).toHaveBeenCalledWith({ id: 9 });
  });

  it('sends the parts of a mixed key and checks that they add up to 100 % (requirement 074)', async () => {
    const { fixture, form, byTestId, submit } = await render({ propertyId: 7, costTypes, units });

    form.patchValue({ costTypeId: 2, allocationKey: 'MIXED', validFrom: '2027-01-01' });
    await fixture.whenStable();
    expect(byTestId('rule-parts')).not.toBeNull();
    form.get('parts.1.percent')?.setValue(40);
    await submit();
    expect(api.invoke).not.toHaveBeenCalled();
    expect(byTestId('rule-parts-error')).not.toBeNull();

    form.get('parts.1.percent')?.setValue(50);
    await submit();
    expect(api.invoke).toHaveBeenCalledWith(createAllocationRule, {
      propertyId: 7,
      body: {
        costTypeId: 2,
        allocationKey: 'MIXED',
        unitScope: 'ALL',
        validFrom: '2027-01-01',
        unitIds: [],
        parts: [
          { allocationKey: 'AREA', percent: 50 },
          { allocationKey: 'PERSONS', percent: 50 },
        ],
      },
    });
  });

  it('requires a meter type for the consumption key and units for SELECTED', async () => {
    const { fixture, form, submit } = await render({ propertyId: 7, costTypes, units });

    form.patchValue({ costTypeId: 2, allocationKey: 'CONSUMPTION', unitScope: 'SELECTED' });
    await fixture.whenStable();
    await submit();

    expect(api.invoke).not.toHaveBeenCalled();
    expect(form.get('meterType')?.hasError('required')).toBe(true);
    expect(form.get('unitIds')?.hasError('required')).toBe(true);
  });

  it('updates a rule with its version and offers only active cost types', async () => {
    const { fixture, submit } = await render({ propertyId: 7, costTypes, units, rule });

    expect(
      (fixture.componentInstance as unknown as { costTypes: CostTypeResponse[] }).costTypes.map(
        (c) => c.id,
      ),
    ).toEqual([2, 3]);
    await submit();

    expect(api.invoke).toHaveBeenCalledWith(updateAllocationRule, {
      propertyId: 7,
      ruleId: 9,
      body: {
        costTypeId: 2,
        allocationKey: 'CONSUMPTION',
        meterType: 'COLD_WATER',
        unitScope: 'SELECTED',
        unitIds: [21, 22],
        validFrom: '2026-01-01',
        parts: [],
        version: 1,
      },
    });
  });
});

describe('AllocationValueDialog', () => {
  const dialogRef = { close: vi.fn() };
  const feedback = { saved: vi.fn(), failed: vi.fn() };
  let api: { invoke: ReturnType<typeof vi.fn> };

  async function render(data: AllocationValueDialogData) {
    api = { invoke: vi.fn().mockResolvedValue({ id: 5 }) };
    await TestBed.configureTestingModule({
      imports: [AllocationValueDialog, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        { provide: SaveFeedback, useValue: feedback },
        { provide: MatDialogRef, useValue: dialogRef },
        { provide: MAT_DIALOG_DATA, useValue: data },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(AllocationValueDialog);
    await fixture.whenStable();
    const form = (fixture.componentInstance as unknown as { form: FormGroup }).form;
    const element = fixture.nativeElement as HTMLElement;
    const submit = async () => {
      element.querySelector<HTMLElement>('[data-testid="value-save"]')!.click();
      await fixture.whenStable();
    };
    return { form, submit };
  }

  it('creates a share without empty dates', async () => {
    const { form, submit } = await render({ propertyId: 7, units });

    form.patchValue({ unitId: 21, value: 125 });
    await submit();

    expect(api.invoke).toHaveBeenCalledWith(createAllocationValue, {
      propertyId: 7,
      body: { unitId: 21, value: 125 },
    });
  });

  it('rejects negative shares and more than four decimals', async () => {
    const { form, submit } = await render({ propertyId: 7, units });

    form.patchValue({ unitId: 21, value: -1 });
    await submit();
    form.patchValue({ value: 1.23456 });
    await submit();

    expect(api.invoke).not.toHaveBeenCalled();
  });
});
