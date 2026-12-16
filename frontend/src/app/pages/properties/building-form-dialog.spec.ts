import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';

import { Api, BuildingResponse, createBuilding, updateBuilding } from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { BuildingFormData, BuildingFormDialog } from './building-form-dialog';

describe('BuildingFormDialog', () => {
  const dialogRef = { close: vi.fn() };
  const feedback = { saved: vi.fn(), failed: vi.fn() };
  let api: { invoke: ReturnType<typeof vi.fn> };

  async function render(data: BuildingFormData) {
    dialogRef.close.mockReset();
    api = { invoke: vi.fn().mockResolvedValue({ id: 12 }) };
    await TestBed.configureTestingModule({
      imports: [BuildingFormDialog, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        { provide: SaveFeedback, useValue: feedback },
        { provide: MatDialogRef, useValue: dialogRef },
        { provide: MAT_DIALOG_DATA, useValue: data },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(BuildingFormDialog);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    const type = (testId: string, value: string) => {
      const input = byTestId(testId) as HTMLInputElement;
      input.value = value;
      input.dispatchEvent(new Event('input'));
    };
    const submit = async () => {
      byTestId('building-save')!.click();
      await fixture.whenStable();
    };
    return { fixture, byTestId, type, submit };
  }

  it('creates a building without own address and omits empty values', async () => {
    const { byTestId, type, submit } = await render({ propertyId: 7 });

    expect(byTestId('address-street')).toBeNull();
    type('building-name', ' Haus B ');
    type('building-year', '2001');
    type('building-residential-area', '980.5');
    await submit();

    expect(api.invoke).toHaveBeenCalledWith(createBuilding, {
      id: 7,
      body: {
        name: 'Haus B',
        yearOfConstruction: 2001,
        residentialAreaSqm: 980.5,
        historicPreservation: false,
      },
    });
  });

  it('sends the own address when it is switched on', async () => {
    const { fixture, byTestId, type, submit } = await render({ propertyId: 7 });

    (byTestId('building-own-address')?.querySelector('input') as HTMLInputElement).click();
    await fixture.whenStable();
    type('building-name', 'Haus B');
    type('address-street', 'Lindenstraße');
    type('address-house-number', '14');
    type('address-zip-code', '10969');
    type('address-city', 'Berlin');
    await submit();

    expect(api.invoke).toHaveBeenCalledWith(createBuilding, {
      id: 7,
      body: expect.objectContaining({
        address: {
          street: 'Lindenstraße',
          houseNumber: '14',
          zipCode: '10969',
          city: 'Berlin',
          countryCode: 'DE',
        },
      }),
    });
  });

  it('rejects implausible values before sending', async () => {
    const { type, submit } = await render({ propertyId: 7 });

    type('building-name', 'Haus B');
    type('building-year', '999');
    type('building-residential-area', '1.005');
    await submit();

    expect(api.invoke).not.toHaveBeenCalled();
  });

  it('updates a building with its version and keeps its own address', async () => {
    const building: BuildingResponse = {
      id: 12,
      name: 'Haus B',
      address: {
        street: 'Ring',
        houseNumber: '1',
        zipCode: '10969',
        city: 'Berlin',
        countryCode: 'DE',
      },
      historicPreservation: true,
      version: 3,
    };
    const { byTestId, submit } = await render({ propertyId: 7, building });

    expect((byTestId('address-street') as HTMLInputElement).value).toBe('Ring');
    await submit();

    expect(api.invoke).toHaveBeenCalledWith(updateBuilding, {
      id: 7,
      buildingId: 12,
      body: expect.objectContaining({ historicPreservation: true, version: 3 }),
    });
  });
});
