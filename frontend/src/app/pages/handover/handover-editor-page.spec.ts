import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { provideRouter } from '@angular/router';

import {
  Api,
  HandoverResponse,
  getHandoverProtocol,
  getHandoverRegisterKeys,
  getLease,
  getProperty,
  listHandoverProblems,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { findWithMenus } from '../../testing/menu-items';
import { translocoTesting } from '../../../testing/transloco-testing';
import { HandoverEditorPage } from './handover-editor-page';

/** Appointments and offers for a handover from its draft protocol (requirement 216). */
describe('HandoverEditorPage – appointments', () => {
  const dialog = { open: vi.fn() };
  const canEditTasks = signal(true);
  let protocol: HandoverResponse;
  let api: { invoke: ReturnType<typeof vi.fn> };

  beforeEach(async () => {
    dialog.open.mockReset();
    canEditTasks.set(true);
    protocol = {
      id: 15,
      kind: 'MOVE_OUT',
      leaseId: 1,
      leaseReference: 'M-000001',
      date: '2027-03-31',
      status: 'DRAFT',
      propertyArchived: false,
      signedOnPaper: false,
      participants: [],
      rooms: [],
      meters: [],
      keys: [],
      version: 0,
    };
    api = {
      invoke: vi.fn((fn: unknown) => {
        if (fn === getHandoverProtocol) {
          return Promise.resolve(protocol);
        }
        if (fn === getLease) {
          return Promise.resolve({
            id: 1,
            propertyId: 7,
            units: [{ id: 21, name: 'WE 01' }],
            parties: [
              { id: 31, contactId: 3, contactName: 'Schulz, Jonas', role: 'TENANT', version: 0 },
              {
                id: 33,
                contactId: 5,
                contactName: 'Früher, Fritz',
                role: 'TENANT',
                validTo: '2020-01-31',
                version: 0,
              },
              { id: 32, contactId: 4, contactName: 'Beispiel, Kim', role: 'GUARANTOR', version: 0 },
            ],
          });
        }
        if (fn === getProperty) {
          return Promise.resolve({
            address: {
              street: 'Lindenstraße',
              houseNumber: '12',
              zipCode: '10969',
              city: 'Berlin',
              countryCode: 'DE',
            },
          });
        }
        if (fn === getHandoverRegisterKeys) {
          return Promise.resolve({ moveIn: false, available: [], chosen: [], notReturned: [] });
        }
        if (fn === listHandoverProblems) {
          return Promise.resolve([]);
        }
        return Promise.resolve([]);
      }),
    };
    await TestBed.configureTestingModule({
      imports: [HandoverEditorPage, translocoTesting()],
      providers: [
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
        provideRouter([]),
        { provide: Api, useValue: api },
        { provide: MatDialog, useValue: dialog },
        { provide: SaveFeedback, useValue: { saved: vi.fn(), failed: vi.fn() } },
        {
          provide: CurrentUserService,
          useValue: {
            canEditMasterData: () => true,
            canEditTasks,
            canWriteLetters: () => true,
          },
        },
      ],
    }).compileComponents();
  });

  async function render() {
    const fixture = TestBed.createComponent(HandoverEditorPage);
    fixture.componentRef.setInput('id', '15');
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    return {
      fixture,
      byTestId: (id: string) => findWithMenus(element, id, () => fixture.detectChanges()),
    };
  }

  it('plans the handover with the current tenants of the lease', async () => {
    const { byTestId } = await render();
    byTestId('handover-plan-appointment')!.click();

    await vi.waitFor(() => expect(dialog.open).toHaveBeenCalled());
    const [component, config] = dialog.open.mock.calls[0];
    expect((component as { name: string }).name).toContain('AppointmentDialog');
    expect(config.data).toEqual({
      title: 'Move-out handover M-000001',
      place: 'Lindenstraße 12, 10969 Berlin, WE 01',
      links: { handoverProtocolId: 15, leaseId: 1, propertyId: 7 },
      contacts: [{ id: 3, displayName: 'Schulz, Jonas' }],
    });
  });

  it('offers slots to the tenants, linked to the protocol', async () => {
    const { byTestId } = await render();
    byTestId('handover-offer-appointments')!.click();

    await vi.waitFor(() => expect(dialog.open).toHaveBeenCalled());
    const [component, config] = dialog.open.mock.calls[0];
    expect((component as { name: string }).name).toContain('OfferDialog');
    expect(config.data).toEqual({
      leaseId: 1,
      handoverProtocolId: 15,
      title: 'Move-out handover M-000001',
      place: 'Lindenstraße 12, 10969 Berlin, WE 01',
    });
  });

  it('offers neither on a completed protocol nor without the permission', async () => {
    protocol = { ...protocol, status: 'COMPLETED' };
    const completed = await render();
    expect(completed.byTestId('handover-plan-appointment')).toBeNull();
    completed.fixture.destroy();

    protocol = { ...protocol, status: 'DRAFT' };
    canEditTasks.set(false);
    const reader = await render();
    expect(reader.byTestId('handover-plan-appointment')).toBeNull();
  });
});
