import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';

import { Api, UnitResponse, createUnit, updateUnit } from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { UnitFormData, UnitFormDialog } from './unit-form-dialog';

describe('UnitFormDialog', () => {
  const dialogRef = { close: vi.fn() };
  const feedback = { saved: vi.fn(), failed: vi.fn() };
  const oneBuilding = [{ id: 11, name: 'Haus A' }];
  let api: { invoke: ReturnType<typeof vi.fn> };

  async function render(data: UnitFormData) {
    dialogRef.close.mockReset();
    api = { invoke: vi.fn().mockResolvedValue({ id: 21 }) };
    await TestBed.configureTestingModule({
      imports: [UnitFormDialog, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        { provide: SaveFeedback, useValue: feedback },
        { provide: MatDialogRef, useValue: dialogRef },
        { provide: MAT_DIALOG_DATA, useValue: data },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(UnitFormDialog);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    const type = (testId: string, value: string) => {
      const input = byTestId(testId) as HTMLInputElement;
      input.value = value;
      input.dispatchEvent(new Event('input'));
      input.dispatchEvent(new Event('blur'));
    };
    const chooseType = async (value: string) => {
      byTestId('unit-type')!.click();
      await fixture.whenStable();
      document.querySelector<HTMLElement>(`[data-testid="unit-type-${value}"]`)!.click();
      await fixture.whenStable();
    };
    const submit = async () => {
      byTestId('unit-save')!.click();
      await fixture.whenStable();
    };
    return { fixture, byTestId, type, chooseType, submit };
  }

  it('creates an apartment in the only building with trimmed values', async () => {
    const { byTestId, type, submit } = await render({ propertyId: 7, buildings: oneBuilding });

    expect(byTestId('unit-building')).toBeNull();
    type('unit-name', ' WE 01 ');
    type('unit-floor', ' 1. OG links ');
    type('unit-area', '72.5');
    type('unit-rooms', '2.5');
    await submit();

    expect(api.invoke).toHaveBeenCalledWith(createUnit, {
      propertyId: 7,
      body: {
        type: 'APARTMENT',
        name: 'WE 01',
        buildingId: 11,
        floor: '1. OG links',
        areaSqm: 72.5,
        numberOfRooms: 2.5,
        hasGarden: false,
        hasKitchenRoom: false,
        hasBuiltInKitchen: false,
        subsidizedHousing: false,
      },
    });
  });

  it('requires the area for apartments and rejects rooms that are not half steps', async () => {
    const { fixture, byTestId, type, submit } = await render({
      propertyId: 7,
      buildings: oneBuilding,
    });

    type('unit-name', 'WE 01');
    type('unit-rooms', '2.3');
    await submit();
    await fixture.whenStable();

    expect(api.invoke).not.toHaveBeenCalled();
    expect(byTestId('unit-area-error')?.textContent).toContain('This field is required.');
    expect(byTestId('unit-rooms-error')?.textContent).toContain('Only whole or half numbers');
  });

  it('shows only the basic fields for a parking space and sends no details', async () => {
    const { byTestId, type, chooseType, submit } = await render({
      propertyId: 7,
      buildings: oneBuilding,
    });

    type('unit-rooms', '2');
    await chooseType('PARKING_SPACE');
    expect(byTestId('unit-living-details')).toBeNull();
    expect(byTestId('unit-subsidized')).toBeNull();
    type('unit-name', 'TG 01');
    await submit();

    expect(api.invoke).toHaveBeenCalledWith(createUnit, {
      propertyId: 7,
      body: { type: 'PARKING_SPACE', name: 'TG 01', buildingId: 11 },
    });
  });

  it('requires the end of the subsidy binding for subsidized apartments', async () => {
    const { fixture, byTestId, type, submit } = await render({
      propertyId: 7,
      buildings: oneBuilding,
    });

    type('unit-name', 'WE 02');
    type('unit-area', '58');
    (byTestId('unit-subsidized')?.querySelector('input') as HTMLInputElement).click();
    await fixture.whenStable();
    await submit();
    expect(api.invoke).not.toHaveBeenCalled();

    type('unit-subsidy-until', '2031-12-31');
    await submit();
    expect(api.invoke).toHaveBeenCalledWith(createUnit, {
      propertyId: 7,
      body: expect.objectContaining({ subsidizedHousing: true, subsidyBindingUntil: '2031-12-31' }),
    });
  });

  it('updates a unit with its version and offers the building choice with several buildings', async () => {
    const unit: UnitResponse = {
      id: 21,
      buildingId: 12,
      type: 'COMMERCIAL',
      name: 'Laden 1',
      areaSqm: 120,
      hasGarden: false,
      hasKitchenRoom: false,
      hasBuiltInKitchen: false,
      subsidizedHousing: false,
      subsidyEndPending: false,
      subsidyEndConfirmedInPortal: false,
      version: 2,
    };
    const { byTestId, submit } = await render({
      propertyId: 7,
      buildings: [...oneBuilding, { id: 12, name: 'Haus B' }],
      unit,
    });

    expect(byTestId('unit-building')).not.toBeNull();
    expect(byTestId('unit-subsidized')).toBeNull();
    await submit();

    expect(api.invoke).toHaveBeenCalledWith(updateUnit, {
      propertyId: 7,
      unitId: 21,
      body: expect.objectContaining({
        type: 'COMMERCIAL',
        buildingId: 12,
        areaSqm: 120,
        version: 2,
      }),
    });
  });
});
