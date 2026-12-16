import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { Router, provideRouter } from '@angular/router';
import { of } from 'rxjs';

import {
  Api,
  BuildingResponse,
  PropertyResponse,
  UnitResponse,
  archiveProperty,
  deleteProperty,
  deleteUnit,
  getProperty,
  listComponents,
  listMeters,
  listPropertyDocuments,
  listPropertyOwnerships,
  listTasks,
  listUnits,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { openTab } from '../../../testing/tabs';
import { translocoTesting } from '../../../testing/transloco-testing';
import { PropertyDetailPage } from './property-detail-page';
import { findWithMenus } from '../../testing/menu-items';

describe('PropertyDetailPage', () => {
  const canEditMasterData = signal(true);
  const dialog = { open: vi.fn() };
  const feedback = { saved: vi.fn(), failed: vi.fn() };
  const houseA: BuildingResponse = {
    id: 11,
    name: 'Haus A',
    historicPreservation: true,
    yearOfConstruction: 1998,
    residentialAreaSqm: 1250.5,
    version: 0,
  };
  let property: PropertyResponse;
  let units: UnitResponse[];
  let api: { invoke: ReturnType<typeof vi.fn> };

  beforeEach(async () => {
    canEditMasterData.set(true);
    dialog.open.mockReset();
    feedback.saved.mockReset();
    feedback.failed.mockReset();
    property = {
      id: 7,
      jurisdiction: 'DE',
      name: 'Lindenhof',
      cappingLimitPercent: 20,
      address: {
        street: 'Lindenstraße',
        houseNumber: '12',
        zipCode: '10969',
        city: 'Berlin',
        countryCode: 'DE',
      },
      version: 2,
      buildings: [houseA],
    };
    units = [
      {
        id: 21,
        buildingId: 11,
        type: 'APARTMENT',
        name: 'WE 01',
        floor: '1. OG',
        areaSqm: 72.5,
        numberOfRooms: 2.5,
        hasGarden: false,
        hasKitchenRoom: true,
        hasBuiltInKitchen: false,
        subsidizedHousing: true,
        subsidyEndPending: false,
        subsidyEndConfirmedInPortal: false,
        subsidyBindingUntil: '2031-12-31',
        version: 1,
      },
    ];
    api = {
      invoke: vi.fn((fn: unknown) => {
        if (fn === listTasks) {
          return Promise.resolve({ items: [], page: 0, size: 50, totalItems: 0 });
        }
        if (fn === listComponents) {
          return Promise.resolve([]);
        }
        if (fn === getProperty) {
          return Promise.resolve(property);
        }
        if (fn === listUnits) {
          return Promise.resolve(units);
        }
        if (fn === listPropertyOwnerships) {
          return Promise.resolve({ ownerships: [], shareTotals: [] });
        }
        if (fn === listMeters) {
          return Promise.resolve([]);
        }
        if (fn === listPropertyDocuments) {
          return Promise.resolve({ items: [], page: 0, size: 20, totalItems: 0 });
        }
        if (fn === archiveProperty) {
          return Promise.resolve({ ...property, archivedAt: '2026-11-17T10:00:00Z', version: 3 });
        }
        return Promise.resolve(undefined);
      }),
    };
    await TestBed.configureTestingModule({
      imports: [PropertyDetailPage, translocoTesting()],
      providers: [
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
        provideRouter([]),
        { provide: Api, useValue: api },
        {
          provide: CurrentUserService,
          useValue: {
            canEditMasterData,
            canEditAccounting: canEditMasterData,
            canApproveLeases: canEditMasterData,
            canEditMeterReadings: canEditMasterData,
            canEditTasks: canEditMasterData,
            canWriteLetters: canEditMasterData,
            canReadAuditLog: () => false,
            canSeePersonalData: () => false,
            canReadFinances: () => false,
            canPrepareStatements: () => false,
            canEditCondominium: canEditMasterData,
            canInvitePortal: () => false,
            canAdministerPortal: () => false,
          },
        },
        { provide: MatDialog, useValue: dialog },
        { provide: SaveFeedback, useValue: feedback },
      ],
    }).compileComponents();
  });

  async function render(tab?: string) {
    const fixture = TestBed.createComponent(PropertyDetailPage);
    fixture.componentRef.setInput('id', '7');
    await fixture.whenStable();
    if (tab) {
      await openTab(fixture, tab);
    }
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => findWithMenus(element, id, () => fixture.detectChanges());
    // Requirement 192: secondary actions are in the "More" menu, which opens in the overlay.
    const more = async (id: string) => {
      byTestId('page-more')?.click();
      fixture.detectChanges();
      await fixture.whenStable();
      return document.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    };
    return { fixture, element, byTestId, more };
  }

  it('shows the documents of the property and its units', async () => {
    const { byTestId } = await render('property-tab-documents');

    expect(byTestId('document-section')).not.toBeNull();
    expect(api.invoke).toHaveBeenCalledWith(
      listPropertyDocuments,
      expect.objectContaining({ propertyId: 7, includeUnits: true }),
    );
  });

  it('shows the pictures in a tab of their own, not among the documents', async () => {
    const { byTestId } = await render('property-tab-pictures');

    expect(byTestId('picture-gallery')).not.toBeNull();
    expect(byTestId('document-section')).toBeNull();
  });

  it('shows the data of a single building as part of the property', async () => {
    const { byTestId } = await render();

    expect(api.invoke).toHaveBeenCalledWith(getProperty, { id: 7 });
    expect(byTestId('property-title')?.textContent).toContain('Lindenhof');
    expect(byTestId('single-building')?.textContent).toContain('1998');
    expect(byTestId('single-building')?.textContent).toContain('1,250.5 m²');
    expect(byTestId('building-section')).toBeNull();
  });

  it('lists several buildings in their own section', async () => {
    property.buildings = [
      houseA,
      { id: 12, name: 'Haus B', historicPreservation: false, version: 0 },
    ];
    const { byTestId } = await render();

    expect(byTestId('single-building')).toBeNull();
    expect(byTestId('building-row-11')?.textContent).toContain('Same as property');
    expect(byTestId('building-row-12')?.textContent).toContain('Haus B');
    expect(byTestId('building-delete-12')).not.toBeNull();
  });

  it('archives the property, which then becomes read-only', async () => {
    const { fixture, byTestId, more } = await render();

    (await more('property-archive'))?.click();
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(archiveProperty, { id: 7, body: { version: 2 } });
    expect(byTestId('property-archived')).not.toBeNull();
    expect(byTestId('archived-hint')).not.toBeNull();
    expect(byTestId('property-edit')).toBeNull();
    expect(byTestId('building-edit-single')).toBeNull();
    expect(await more('property-restore')).not.toBeNull();
  });

  it('deletes the property after confirmation and returns to the list', async () => {
    dialog.open.mockReturnValue({ afterClosed: () => of(true) });
    const { fixture, more } = await render();
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);

    (await more('property-delete'))?.click();
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(deleteProperty, { id: 7, version: 2 });
    expect(navigate).toHaveBeenCalledWith(['/properties']);
  });

  it('does not delete without confirmation', async () => {
    dialog.open.mockReturnValue({ afterClosed: () => of(false) });
    const { fixture, more } = await render();

    (await more('property-delete'))?.click();
    await fixture.whenStable();

    expect(api.invoke).not.toHaveBeenCalledWith(deleteProperty, expect.anything());
  });

  it('offers no changes to read-only roles', async () => {
    canEditMasterData.set(false);
    const { byTestId } = await render();

    expect(byTestId('property-edit')).toBeNull();
    expect(byTestId('property-delete')).toBeNull();
    expect(byTestId('building-add')).toBeNull();
  });

  it('shows a message if the property does not exist', async () => {
    api.invoke.mockImplementation(() => Promise.reject(new Error('404')));
    const { byTestId } = await render();

    expect(byTestId('load-error')?.textContent).toContain('The property was not found.');
  });

  it('lists the units without building column for a single building', async () => {
    const { byTestId } = await render();

    expect(api.invoke).toHaveBeenCalledWith(listUnits, { propertyId: 7 });
    const row = byTestId('unit-row-21');
    expect(row?.textContent).toContain('WE 01');
    expect(row?.textContent).toContain('Apartment');
    expect(row?.textContent).toContain('1. OG');
    expect(row?.textContent).toContain('72.5');
    expect(row?.textContent).toContain('Subsidized');
    expect(row?.textContent).not.toContain('Haus A');
  });

  it('shows the building of each unit with several buildings', async () => {
    property.buildings = [
      houseA,
      { id: 12, name: 'Haus B', historicPreservation: false, version: 0 },
    ];
    const { byTestId } = await render();

    expect(byTestId('unit-row-21')?.textContent).toContain('Haus A');
  });

  it('deletes a unit after confirmation and reloads the units', async () => {
    dialog.open.mockReturnValue({ afterClosed: () => of(true) });
    const { fixture, byTestId } = await render();

    byTestId('unit-delete-21')?.click();
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(deleteUnit, { propertyId: 7, unitId: 21, version: 1 });
    expect(api.invoke.mock.calls.filter(([fn]) => fn === listUnits)).toHaveLength(2);
  });
});
