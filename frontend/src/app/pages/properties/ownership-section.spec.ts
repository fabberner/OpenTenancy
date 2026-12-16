import { TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';

import {
  Api,
  BuildingResponse,
  OwnershipResponse,
  PropertyOwnershipsResponse,
  UnitResponse,
  deleteOwnership,
  listPropertyOwnerships,
} from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { OwnershipFormDialog } from './ownership-form-dialog';
import { OwnershipSection } from './ownership-section';
import { findWithMenus } from '../../testing/menu-items';

describe('OwnershipSection', () => {
  const dialog = { open: vi.fn() };
  const feedback = { saved: vi.fn(), failed: vi.fn() };
  const buildings: BuildingResponse[] = [
    { id: 11, name: 'Haus A', historicPreservation: false, version: 0 },
  ];
  const units: UnitResponse[] = [
    {
      id: 21,
      buildingId: 11,
      type: 'APARTMENT',
      name: 'WE 01',
      areaSqm: 70,
      hasGarden: false,
      hasKitchenRoom: false,
      hasBuiltInKitchen: false,
      subsidizedHousing: false,
      subsidyEndPending: false,
      subsidyEndConfirmedInPortal: false,
      version: 0,
    },
  ];
  const ownership = (overrides: Partial<OwnershipResponse>): OwnershipResponse => ({
    id: 1,
    propertyId: 7,
    propertyName: 'Lindenhof',
    ownerContactId: 3,
    ownerName: 'Musterfrau, Erika',
    shareNumerator: 1,
    shareDenominator: 2,
    status: 'CURRENT',
    letterRecipient: false,
    version: 0,
    ...overrides,
  });
  let response: PropertyOwnershipsResponse;
  let api: { invoke: ReturnType<typeof vi.fn> };

  beforeEach(async () => {
    dialog.open.mockReset();
    response = {
      ownerships: [
        ownership({ id: 1, validFrom: '2015-01-01' }),
        ownership({ id: 2, unitId: 21, unitName: 'WE 01', shareNumerator: 1, shareDenominator: 3 }),
        ownership({
          id: 3,
          ownerName: 'Mustermann, Max',
          status: 'FORMER',
          validTo: '2014-12-31',
        }),
      ],
      shareTotals: [
        { total: '1/2', complete: false },
        { unitId: 21, unitName: 'WE 01', total: '1/3', complete: false },
      ],
    };
    api = {
      invoke: vi.fn((fn: unknown) =>
        fn === listPropertyOwnerships ? Promise.resolve(response) : Promise.resolve(undefined),
      ),
    };
    await TestBed.configureTestingModule({
      imports: [OwnershipSection, translocoTesting()],
      providers: [
        provideRouter([]),
        { provide: Api, useValue: api },
        { provide: MatDialog, useValue: dialog },
        { provide: SaveFeedback, useValue: feedback },
      ],
    }).compileComponents();
  });

  async function render(canEdit = true) {
    const fixture = TestBed.createComponent(OwnershipSection);
    fixture.componentRef.setInput('propertyId', 7);
    fixture.componentRef.setInput('buildings', buildings);
    fixture.componentRef.setInput('units', units);
    fixture.componentRef.setInput('canEdit', canEdit);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => findWithMenus(element, id, () => fixture.detectChanges());
    return { fixture, byTestId };
  }

  it('lists owners with scope, share and period and greys out former ones', async () => {
    const { byTestId } = await render();

    expect(api.invoke).toHaveBeenCalledWith(listPropertyOwnerships, { propertyId: 7 });
    expect(byTestId('ownership-row-1')?.textContent).toContain('Musterfrau, Erika');
    expect(byTestId('ownership-row-1')?.textContent).toContain('Whole property');
    expect(byTestId('ownership-row-1')?.textContent).toContain('1/2');
    expect(byTestId('ownership-row-1')?.textContent).toContain('01/01/2015 – …');
    expect(byTestId('ownership-row-2')?.textContent).toContain('WE 01');
    expect(byTestId('ownership-row-3')?.classList).toContain('former');
    expect(byTestId('ownership-row-3')?.textContent).toContain('Former');
  });

  it('warns about shares that do not add up to 1/1', async () => {
    const { byTestId } = await render();

    expect(byTestId('share-warning-property')?.textContent).toContain(
      'whole property add up to 1/2',
    );
    expect(byTestId('share-warning-21')?.textContent).toContain('WE 01 add up to 1/3');
  });

  it('shows no warning for complete shares', async () => {
    response.shareTotals = [{ total: '1/1', complete: true }];
    const { byTestId } = await render();

    expect(byTestId('share-warning-property')).toBeNull();
  });

  it('opens the dialog with the units and reloads after saving', async () => {
    dialog.open.mockReturnValue({ afterClosed: () => of({ id: 4 }) });
    const { fixture, byTestId } = await render();

    byTestId('ownership-add')!.click();
    await fixture.whenStable();

    expect(dialog.open).toHaveBeenCalledWith(OwnershipFormDialog, {
      data: { propertyId: 7, units: [{ id: 21, label: 'WE 01' }], ownership: undefined },
    });
    expect(api.invoke).toHaveBeenCalledTimes(2);
  });

  it('deletes an ownership after confirmation', async () => {
    dialog.open.mockReturnValue({ afterClosed: () => of(true) });
    const { fixture, byTestId } = await render();

    byTestId('ownership-delete-3')!.click();
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(deleteOwnership, {
      propertyId: 7,
      ownershipId: 3,
      version: 0,
    });
  });

  it('offers no changes without permission', async () => {
    const { byTestId } = await render(false);

    expect(byTestId('ownership-add')).toBeNull();
    expect(byTestId('ownership-edit-1')).toBeNull();
  });
});
