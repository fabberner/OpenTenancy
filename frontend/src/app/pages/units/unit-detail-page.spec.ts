import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { provideRouter } from '@angular/router';

import {
  Api,
  LeaseSummaryResponse,
  PropertyResponse,
  UnitOccupancyResponse,
  UnitResponse,
  getLease,
  getProperty,
  getPropertyCommunity,
  getUnit,
  getUnitOccupancy,
  listAllocationValues,
  listComponents,
  listMeters,
  listPropertyDocuments,
  listPropertyOwnerships,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { openTab } from '../../../testing/tabs';
import { translocoTesting } from '../../../testing/transloco-testing';
import { UnitDetailPage } from './unit-detail-page';

describe('UnitDetailPage', () => {
  const unit: UnitResponse = {
    id: 21,
    buildingId: 11,
    type: 'APARTMENT',
    name: 'WE 03',
    floor: '2. OG',
    areaSqm: 60,
    hasGarden: false,
    hasKitchenRoom: true,
    hasBuiltInKitchen: false,
    subsidizedHousing: false,
    subsidyEndPending: false,
    subsidyEndConfirmedInPortal: false,
    version: 1,
  };
  const property: PropertyResponse = {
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
    buildings: [{ id: 11, name: 'Haus A', historicPreservation: false, version: 0 }],
  };
  const former: LeaseSummaryResponse = {
    id: 31,
    propertyId: 7,
    propertyName: 'Lindenhof',
    unitNames: ['WE 03'],
    tenantNames: ['Wagner, Mia'],
    startDate: '2024-01-01',
    endDate: '2026-12-31',
    status: 'ENDED',
    currentRent: 850,
  };
  let occupancy: UnitOccupancyResponse;
  let api: { invoke: ReturnType<typeof vi.fn> };

  beforeEach(async () => {
    occupancy = {
      entries: [
        { from: '2027-01-01', days: 59 },
        { lease: former, from: '2024-01-01', to: '2026-12-31' },
      ],
      let: false,
      vacantSince: '2027-01-01',
    };
    api = {
      invoke: vi.fn((fn: unknown) => {
        if (fn === getUnit) return Promise.resolve({ propertyId: 7, unit });
        if (fn === getProperty) return Promise.resolve(property);
        if (fn === getUnitOccupancy) return Promise.resolve(occupancy);
        if (fn === listPropertyOwnerships) {
          return Promise.resolve({
            ownerships: [
              {
                id: 1,
                ownerContactId: 5,
                ownerName: 'Ahorn, Olivia',
                propertyId: 7,
                propertyName: 'Lindenhof',
                shareNumerator: 1,
                shareDenominator: 1,
                status: 'CURRENT',
                version: 0,
              },
            ],
            shareTotals: [],
          });
        }
        if (fn === listAllocationValues) return Promise.resolve([]);
        if (fn === getPropertyCommunity) return Promise.reject(new Error('404'));
        if (fn === listMeters || fn === listComponents) return Promise.resolve([]);
        if (fn === listPropertyDocuments) {
          return Promise.resolve({ items: [], page: 0, size: 20, totalItems: 0 });
        }
        return Promise.resolve(undefined);
      }),
    };
    await TestBed.configureTestingModule({
      imports: [UnitDetailPage, translocoTesting()],
      providers: [
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
        provideRouter([]),
        { provide: Api, useValue: api },
        {
          provide: CurrentUserService,
          useValue: {
            canEditMasterData: signal(true),
            canEditMeterReadings: signal(true),
            canEditTasks: signal(true),
            canReadAuditLog: () => false,
            canSeePersonalData: () => false,
            canInvitePortal: () => false,
            canRecordSales: () => false,
            canRunProcesses: () => false,
          },
        },
        { provide: MatDialog, useValue: { open: vi.fn() } },
        { provide: SaveFeedback, useValue: { saved: vi.fn(), failed: vi.fn() } },
      ],
    }).compileComponents();
  });

  async function render(tab?: string) {
    const fixture = TestBed.createComponent(UnitDetailPage);
    fixture.componentRef.setInput('id', '21');
    await fixture.whenStable();
    fixture.detectChanges();
    await fixture.whenStable();
    if (tab) {
      await openTab(fixture, tab);
    }
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    return { fixture, element, byTestId };
  }

  it('shows a vacant unit with the property owners and no current lease', async () => {
    const { byTestId } = await render();

    expect(api.invoke).toHaveBeenCalledWith(getUnit, { unitId: 21 });
    expect(byTestId('unit-title')?.textContent).toContain('WE 03');
    expect(byTestId('unit-property-link')?.textContent).toContain('Lindenhof');
    expect(byTestId('unit-status')?.textContent).toContain('01/01/2027');
    expect(byTestId('unit-owners')?.textContent).toContain('Ahorn, Olivia');
    expect(byTestId('unit-owners-via-property')).not.toBeNull();
    expect(byTestId('unit-no-lease')).not.toBeNull();
    expect(api.invoke).not.toHaveBeenCalledWith(getLease, expect.anything());
  });

  it('lists the leases with the vacancy between them', async () => {
    const { byTestId } = await render('unit-tab-leases');

    expect(byTestId('unit-entry-vacancy')?.textContent).toContain('59');
    expect(byTestId('unit-entry-lease-31')?.textContent).toContain('Wagner, Mia');
  });

  it('shows only the documents of the unit', async () => {
    await render('unit-tab-documents');

    expect(api.invoke).toHaveBeenCalledWith(
      listPropertyDocuments,
      expect.objectContaining({ propertyId: 7, unitId: 21 }),
    );
  });
});
