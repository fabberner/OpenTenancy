import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { Router, provideRouter } from '@angular/router';
import { of } from 'rxjs';

import {
  Api,
  ContactResponse,
  OwnershipResponse,
  deleteContact,
  getContact,
  listComponents,
  listContactDocuments,
  listContactOwnerships,
  listTasks,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { openTab } from '../../../testing/tabs';
import { translocoTesting } from '../../../testing/transloco-testing';
import { ContactDetailPage } from './contact-detail-page';

describe('ContactDetailPage', () => {
  const canEditMasterData = signal(true);
  const dialog = { open: vi.fn() };
  let contact: ContactResponse;
  let ownerships: OwnershipResponse[];
  let api: { invoke: ReturnType<typeof vi.fn> };

  beforeEach(async () => {
    canEditMasterData.set(true);
    dialog.open.mockReset();
    contact = {
      id: 5,
      kind: 'PERSON',
      displayName: 'Musterfrau, Erika',
      salutation: 'MS',
      academicTitle: 'Dr.',
      firstName: 'Erika',
      lastName: 'Musterfrau',
      email: 'erika@example.com',
      personalDetails: { dateOfBirth: '1980-05-17', idCardNumber: 'L01X00T47' },
      version: 1,
      serviceProvider: false,
      trades: [],
      addresses: [
        {
          id: 1,
          type: 'CURRENT',
          address: {
            street: 'Gartenstraße',
            houseNumber: '5',
            zipCode: '04107',
            city: 'Leipzig',
            countryCode: 'DE',
          },
          validFrom: '2019-04-01',
          version: 0,
        },
      ],
      bankAccounts: [{ id: 2, iban: 'DE89370400440532013000', bic: 'COBADEFFXXX', version: 0 }],
    };
    ownerships = [];
    api = {
      invoke: vi.fn((fn: unknown) => {
        if (fn === listTasks) {
          return Promise.resolve({ items: [], page: 0, size: 50, totalItems: 0 });
        }
        if (fn === listComponents) {
          return Promise.resolve([]);
        }
        if (fn === getContact) {
          return Promise.resolve(contact);
        }
        if (fn === listContactOwnerships) {
          return Promise.resolve(ownerships);
        }
        return Promise.resolve(undefined);
      }),
    };
    await TestBed.configureTestingModule({
      imports: [ContactDetailPage, translocoTesting()],
      providers: [
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
        provideRouter([]),
        { provide: Api, useValue: api },
        {
          provide: CurrentUserService,
          useValue: {
            canEditMasterData,
            canSeePersonalData: canEditMasterData,
            canEditTasks: canEditMasterData,
            canWriteLetters: canEditMasterData,
            canReadAuditLog: () => false,
            canInvitePortal: () => false,
            canAdministerPortal: () => false,
          },
        },
        { provide: MatDialog, useValue: dialog },
        { provide: SaveFeedback, useValue: { saved: vi.fn(), failed: vi.fn() } },
      ],
    }).compileComponents();
  });

  async function render(tab?: string) {
    const fixture = TestBed.createComponent(ContactDetailPage);
    fixture.componentRef.setInput('id', '5');
    await fixture.whenStable();
    if (tab) {
      await openTab(fixture, tab);
    }
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    // Requirement 192: secondary actions are in the "More" menu, which opens in the overlay.
    const more = async (id: string) => {
      byTestId('page-more')?.click();
      fixture.detectChanges();
      await fixture.whenStable();
      return document.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    };
    return { fixture, byTestId, more };
  }

  it('shows the contact with addresses and formatted bank accounts', async () => {
    const { byTestId } = await render();

    expect(byTestId('contact-title')?.textContent).toContain('Musterfrau, Erika');
    expect(byTestId('contact-facts')?.textContent).toContain('Ms Dr. Erika Musterfrau');
    expect(byTestId('address-row-1')?.textContent).toContain('Gartenstraße 5, 04107 Leipzig');
    expect(byTestId('address-row-1')?.textContent).toContain('Current');
    expect(byTestId('bank-row-2')?.textContent).toContain('DE89 3704 0044 0532 0130 00');
    expect(byTestId('bank-row-2')?.textContent).toContain('Musterfrau, Erika');
  });

  it('lists what the contact owns with links to the properties', async () => {
    ownerships = [
      {
        id: 8,
        propertyId: 7,
        propertyName: 'Altbau Gartenstraße',
        unitId: 21,
        unitName: 'Wohnung 2',
        ownerContactId: 5,
        ownerName: 'Musterfrau, Erika',
        shareNumerator: 1,
        shareDenominator: 1,
        validTo: '2022-12-31',
        status: 'FORMER',
        letterRecipient: false,
        version: 0,
      },
    ];
    const { byTestId } = await render('contact-tab-relations');

    expect(api.invoke).toHaveBeenCalledWith(listContactOwnerships, { contactId: 5 });
    const row = byTestId('contact-ownership-row-8');
    expect(row?.textContent).toContain('Altbau Gartenstraße');
    expect(row?.textContent).toContain('Wohnung 2');
    expect(row?.textContent).toContain('1/1');
    expect(row?.textContent).toContain('… – 31/12/2022');
    expect(row?.textContent).toContain('Former');
    expect(row?.querySelector('a')?.getAttribute('href')).toBe('/properties/7');
  });

  it('says when the contact owns nothing', async () => {
    const { byTestId } = await render('contact-tab-relations');

    expect(byTestId('ownership-table')?.textContent).toContain('owns no properties or units');
  });

  it('shows the personal details returned by the API', async () => {
    const { byTestId } = await render();

    expect(byTestId('personal-details')?.textContent).toContain('L01X00T47');
    expect(byTestId('personal-details')?.textContent).toContain('1980-05-17');
  });

  it('shows no personal details and no actions for read-only roles', async () => {
    canEditMasterData.set(false);
    contact = { ...contact, personalDetails: undefined };
    const { byTestId } = await render();

    expect(byTestId('personal-details')).toBeNull();
    expect(byTestId('contact-edit')).toBeNull();
    expect(byTestId('address-add')).toBeNull();
    expect(byTestId('bank-delete-2')).toBeNull();
    expect(byTestId('document-section')).toBeNull();
  });

  it('shows the documents of the contact to managers', async () => {
    const { byTestId } = await render('contact-tab-documents');

    expect(byTestId('document-section')).not.toBeNull();
    expect(api.invoke).toHaveBeenCalledWith(listContactDocuments, {
      page: 0,
      size: 20,
      sort: 'createdAt,desc',
      contactId: 5,
    });
  });

  it('deletes the contact after confirmation', async () => {
    dialog.open.mockReturnValue({ afterClosed: () => of(true) });
    const { fixture, more } = await render();
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);

    (await more('contact-delete'))?.click();
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(deleteContact, { id: 5, version: 1 });
    expect(navigate).toHaveBeenCalledWith(['/contacts']);
  });
});
