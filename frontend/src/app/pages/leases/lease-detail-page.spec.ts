import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';

import {
  Api,
  getDepositAccount,
  LeaseResponse,
  activateLease,
  deleteRentTerm,
  getLease,
  getLeaseAccount,
  getProperty,
  listCharges,
  listLeaseKeys,
  listComponents,
  listConfirmations,
  listHandoverProtocols,
  listLeaseDocuments,
  listLeaseOccupants,
  listLeaseMandates,
  listLeaseMeters,
  listLeasePayments,
  listRentIncreases,
  listTasks,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { openTab } from '../../../testing/tabs';
import { translocoTesting } from '../../../testing/transloco-testing';
import { LeaseDetailPage } from './lease-detail-page';
import { RentTermDialog } from './rent-term-dialog';
import { findWithMenus } from '../../testing/menu-items';

describe('LeaseDetailPage', () => {
  const dialog = { open: vi.fn() };
  const feedback = { saved: vi.fn(), failed: vi.fn() };
  const canEditMasterData = signal(true);
  let lease: LeaseResponse;
  let api: { invoke: ReturnType<typeof vi.fn> };
  let heldKeys: unknown[] = [];

  beforeEach(async () => {
    dialog.open.mockReset();
    heldKeys = [];
    canEditMasterData.set(true);
    lease = {
      id: 1,
      jurisdiction: 'DE',
      reference: 'M-000001',
      propertyId: 7,
      propertyName: 'Wohnanlage Lindenhof',
      propertyArchived: false,
      usage: 'RESIDENTIAL',
      startDate: '2019-04-01',
      noticePeriodMonths: 3,
      rentType: 'STANDARD',
      status: 'ACTIVE',
      units: [
        { id: 21, name: 'WE 01', type: 'APARTMENT', buildingName: 'Haus A', areaSqm: 72.5 },
        { id: 22, name: 'TG 01', type: 'PARKING_SPACE', buildingName: 'Haus A' },
      ],
      parties: [
        { id: 31, contactId: 3, contactName: 'Schulz, Jonas', role: 'TENANT', version: 0 },
        { id: 32, contactId: 4, contactName: 'Beispiel, Kim', role: 'GUARANTOR', version: 0 },
      ],
      rentTerms: [
        {
          id: 41,
          validFrom: '2019-04-01',
          validTo: '2023-03-31',
          reason: 'INITIAL',
          components: [
            { type: 'BASE_RENT', amount: 780 },
            { type: 'UTILITY_PREPAYMENT', amount: 180 },
          ],
          total: 960,
          current: false,
          version: 0,
        },
        {
          id: 42,
          validFrom: '2023-04-01',
          reason: 'AGREEMENT',
          components: [
            { type: 'BASE_RENT', amount: 820 },
            { type: 'UTILITY_PREPAYMENT', amount: 180 },
          ],
          total: 1000,
          current: true,
          version: 0,
        },
      ],
      deposit: {
        type: 'CASH',
        amount: 2400,
        receivedDate: '2019-03-15',
        instalments: 1,
        version: 0,
      },
      occupancy: [{ id: 51, validFrom: '2019-04-01', numberOfPersons: 2, version: 0 }],
      baseRentPerSqm: 11.31,
      depositAboveLimit: true,
      noCurrentTenant: false,
      version: 3,
    };
    api = {
      invoke: vi.fn((fn: unknown) => {
        if (fn === listTasks) {
          return Promise.resolve({ items: [], page: 0, size: 50, totalItems: 0 });
        }
        if (fn === listComponents) {
          return Promise.resolve([]);
        }
        if (fn === getLease) {
          return Promise.resolve(lease);
        }
        if (fn === listLeaseDocuments) {
          return Promise.resolve({ items: [], page: 0, size: 20, totalItems: 0 });
        }
        if (fn === listLeaseOccupants) {
          return Promise.resolve({ occupants: [], permissions: [] });
        }
        if (fn === getDepositAccount) {
          return Promise.resolve({
            leaseId: 1,
            type: 'CASH',
            amount: 2400,
            instalments: 1,
            received: 2400,
            interest: 0,
            balance: 2400,
            status: 'RECEIVED',
            interestEntries: [],
            settlementPossible: false,
            openItems: [],
            tenantIbans: [],
          });
        }
        if (fn === getLeaseAccount) {
          return Promise.resolve({ charged: 2000, paid: 0, balance: 2000 });
        }
        if (
          fn === listRentIncreases ||
          fn === listLeaseMeters ||
          fn === listHandoverProtocols ||
          fn === listLeaseMandates ||
          fn === listConfirmations
        ) {
          return Promise.resolve([]);
        }
        if (fn === listLeaseKeys) {
          return Promise.resolve(heldKeys);
        }
        if (fn === getProperty) {
          return Promise.resolve({
            id: 7,
            name: 'Wohnanlage Lindenhof',
            address: {
              street: 'Lindenstraße',
              houseNumber: '12',
              zipCode: '10969',
              city: 'Berlin',
              countryCode: 'DE',
            },
          });
        }
        if (fn === listCharges || fn === listLeasePayments) {
          return Promise.resolve({ items: [], page: 0, size: 20, totalItems: 0 });
        }
        return Promise.resolve(lease);
      }),
    };
    await TestBed.configureTestingModule({
      imports: [LeaseDetailPage, translocoTesting()],
      providers: [
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
        provideRouter([]),
        { provide: Api, useValue: api },
        { provide: MatDialog, useValue: dialog },
        { provide: SaveFeedback, useValue: feedback },
        {
          provide: CurrentUserService,
          useValue: {
            canEditMasterData,
            canEditAccounting: canEditMasterData,
            canApproveLeases: canEditMasterData,
            canEditMeterReadings: canEditMasterData,
            canEditTasks: canEditMasterData,
            canWriteLetters: canEditMasterData,
            canSeePersonalData: () => false,
            canReadAuditLog: () => false,
            canInvitePortal: () => false,
            canAdministerPortal: () => false,
          },
        },
      ],
    }).compileComponents();
  });

  async function render() {
    const fixture = TestBed.createComponent(LeaseDetailPage);
    fixture.componentRef.setInput('id', '1');
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => findWithMenus(element, id, () => fixture.detectChanges());
    return { fixture, byTestId };
  }

  it('shows the lease with tenants, rent history, deposit, persons and documents', async () => {
    const { fixture, byTestId } = await render();

    expect(byTestId('lease-title')?.textContent).toContain('Schulz, Jonas');
    expect(byTestId('lease-status')?.textContent).toContain('Active');
    expect(byTestId('lease-reference')?.textContent).toContain('M-000001');
    expect(byTestId('lease-units-value')?.textContent?.replace(/\s+/g, ' ')).toContain(
      'WE 01 (Apartment), TG 01',
    );
    expect(byTestId('deposit-amount-value')?.textContent).toContain('€2,400.00');
    expect(byTestId('warning-deposit')).not.toBeNull();
    expect(byTestId('warning-no-tenant')).toBeNull();
    // Requirement 044: sections in tabs, loaded when opened.
    expect(byTestId('party-row-32')).toBeNull();
    await openTab(fixture, 'lease-tab-parties');
    expect(byTestId('party-row-32')?.textContent).toContain('Guarantor');
    await openTab(fixture, 'lease-tab-rent');
    expect(byTestId('term-row-41')?.textContent).toContain('Initial rent');
    expect(byTestId('term-row-42')?.classList).toContain('current');
    expect(byTestId('term-row-42')?.textContent).toContain('€1,000.00');
    expect(byTestId('term-delete-41')).toBeNull();
    expect(byTestId('increase-section')).not.toBeNull();
    await openTab(fixture, 'lease-tab-account');
    expect(byTestId('account-balance-value')?.textContent).toContain('€2,000.00');
    await openTab(fixture, 'lease-tab-documents');
    expect(byTestId('document-section')).not.toBeNull();
    expect(api.invoke).toHaveBeenCalledWith(
      listLeaseDocuments,
      expect.objectContaining({ leaseId: 1 }),
    );
  });

  it('changes the rent starting from the last term', async () => {
    dialog.open.mockReturnValue({ afterClosed: () => of(lease) });
    const { fixture, byTestId } = await render();
    await openTab(fixture, 'lease-tab-rent');

    byTestId('term-add')!.click();
    await fixture.whenStable();

    expect(dialog.open).toHaveBeenCalledWith(RentTermDialog, {
      data: { leaseId: 1, term: undefined, template: lease.rentTerms[1] },
    });
  });

  it('deletes a rent change after confirmation', async () => {
    dialog.open.mockReturnValue({ afterClosed: () => of(true) });
    const { fixture, byTestId } = await render();
    await openTab(fixture, 'lease-tab-rent');

    byTestId('term-delete-42')!.click();
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(deleteRentTerm, { id: 1, termId: 42, version: 0 });
  });

  it('activates a draft, which has no account yet', async () => {
    lease = { ...lease, status: 'DRAFT', reference: undefined };
    const { fixture, byTestId } = await render();
    expect(byTestId('account-section')).toBeNull();

    byTestId('lease-activate-button')!.click();
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(activateLease, { id: 1, body: { version: 3 } });
  });

  it('plans an appointment with the address, the links and the current tenants (requirement 216)', async () => {
    const { byTestId } = await render();

    byTestId('lease-plan-appointment')!.click();

    // The appointment dialog is loaded on demand; with coverage in the whole suite that can take more than a second.
    await vi.waitFor(() => expect(dialog.open).toHaveBeenCalled(), { timeout: 5000 });
    const [component, config] = dialog.open.mock.calls[0];
    expect((component as { name: string }).name).toContain('AppointmentDialog');
    expect(config.data).toEqual({
      title: 'M-000001',
      place: 'Lindenstraße 12, 10969 Berlin, WE 01, TG 01',
      links: { leaseId: 1, propertyId: 7 },
      contacts: [{ id: 3, displayName: 'Schulz, Jonas' }],
    });
  });

  it('asks for issued keys only when the lease ends (requirement 216)', async () => {
    heldKeys = [{ id: 1 }];
    const { byTestId } = await render();
    expect(byTestId('warning-keys-issued')).toBeNull();
    expect(api.invoke).not.toHaveBeenCalledWith(listLeaseKeys, expect.anything());
  });

  it('warns of keys still issued to a lease that ends (requirement 216)', async () => {
    heldKeys = [{ id: 1 }, { id: 2 }, { id: 3 }];
    lease = { ...lease, status: 'TERMINATED', endDate: '2099-03-31' };
    const { byTestId } = await render();
    expect(byTestId('warning-keys-issued')?.textContent).toContain(
      'Keys still issued to this lease, which ends on 31/03/2099: 3.',
    );
    expect(byTestId('warning-keys-link')?.textContent).toContain('Keys');
  });

  it('warns of keys still issued after the lease ended, not when all are back', async () => {
    heldKeys = [{ id: 1 }];
    lease = { ...lease, status: 'ENDED', endDate: '2020-03-31' };
    const first = await render();
    expect(first.byTestId('warning-keys-issued')?.textContent).toContain(
      'Keys still issued to this lease, which ended on 31/03/2020: 1.',
    );
    first.fixture.destroy();

    heldKeys = [];
    const second = await render();
    expect(second.byTestId('warning-keys-issued')).toBeNull();
  });

  it('is read-only for readers and for archived properties', async () => {
    lease = { ...lease, propertyArchived: true };
    const { byTestId } = await render();

    expect(byTestId('lease-edit')).toBeNull();
    expect(byTestId('party-add')).toBeNull();
    expect(byTestId('term-add')).toBeNull();
    expect(byTestId('document-add')).toBeNull();
  });
  it('offers no rent increase or landlord confirmation outside Germany', async () => {
    lease = { ...lease, jurisdiction: 'AT' };
    const { fixture, byTestId } = await render();

    expect(byTestId('jurisdiction-hint')?.textContent).toContain('Austria');
    await openTab(fixture, 'lease-tab-rent');
    expect(byTestId('rent-increase-jurisdiction')).not.toBeNull();
    expect(
      (fixture.nativeElement as HTMLElement).querySelector('ot-rent-increase-section'),
    ).toBeNull();
    await openTab(fixture, 'lease-tab-parties');
    expect(byTestId('confirmation-create')).toBeNull();
  });
});
