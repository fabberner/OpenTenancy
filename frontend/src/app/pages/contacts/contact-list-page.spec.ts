import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { Router, provideRouter } from '@angular/router';

import { Api, listContacts } from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { ContactListPage } from './contact-list-page';

describe('ContactListPage', () => {
  const canEditMasterData = signal(true);
  let api: { invoke: ReturnType<typeof vi.fn> };

  beforeEach(async () => {
    canEditMasterData.set(true);
    api = {
      invoke: vi.fn(() =>
        Promise.resolve({
          items: [
            { id: 4, kind: 'COMPANY', displayName: 'Elektro Weber KG', phone: '030 4445566' },
            {
              id: 5,
              kind: 'PERSON',
              displayName: 'Musterfrau, Erika',
              email: 'erika@example.com',
              city: 'Leipzig',
            },
          ],
          page: 0,
          size: 20,
          totalItems: 2,
        }),
      ),
    };
    await TestBed.configureTestingModule({
      imports: [ContactListPage, translocoTesting()],
      providers: [
        provideRouter([]),
        { provide: Api, useValue: api },
        {
          provide: CurrentUserService,
          useValue: {
            canEditMasterData,
            canImportContacts: signal(true),
            canExportContacts: signal(false),
            canSeePersonalData: signal(false),
          },
        },
        { provide: MatDialog, useValue: { open: vi.fn() } },
      ],
    }).compileComponents();
  });

  async function render() {
    const fixture = TestBed.createComponent(ContactListPage);
    await fixture.whenStable();
    return fixture.nativeElement as HTMLElement;
  }

  it('lists contacts with email, phone and city', async () => {
    const element = await render();

    expect(api.invoke).toHaveBeenCalledWith(listContacts, { page: 0, size: 20 });
    expect(element.querySelector('[data-testid="contact-row-4"]')?.textContent).toContain(
      '030 4445566',
    );
    const erika = element.querySelector('[data-testid="contact-row-5"]')?.textContent;
    expect(erika).toContain('Musterfrau, Erika');
    expect(erika).toContain('erika@example.com');
    expect(erika).toContain('Leipzig');
  });

  it('opens a contact', async () => {
    const element = await render();
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
    const row = element.querySelector<HTMLElement>('[data-testid="contact-row-5"]')!;

    // Requirement 134: the row follows the link of its name.
    expect(row.classList).toContain('ot-row-link');
    expect(row.querySelector('[data-testid="contact-link-5"]')?.getAttribute('href')).toBe(
      '/contacts/5',
    );
    row.querySelector<HTMLElement>('td:last-child')!.click();

    expect(String(navigate.mock.calls[0][0])).toBe('/contacts/5');
  });

  it('filters by trade, kept in the URL (requirement 221)', async () => {
    const element = await render();
    expect(element.querySelector('[data-testid="contact-filter-trade"]')).not.toBeNull();
    const fixture = TestBed.createComponent(ContactListPage);
    await fixture.whenStable();
    (
      fixture.componentInstance as unknown as {
        list: { setFilter(name: string, values: string[]): void };
      }
    ).list.setFilter('trade', ['Elektro']);
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenLastCalledWith(
      listContacts,
      expect.objectContaining({ trade: 'Elektro', page: 0 }),
    );
    expect(TestBed.inject(Router).url).toContain('trade=Elektro');
  });

  it('shows the note pinned last at the pin icon, otherwise the count (requirement 221)', async () => {
    api.invoke.mockResolvedValue({
      items: [
        {
          id: 4,
          kind: 'COMPANY',
          displayName: 'Elektro Weber KG',
          pinnedNotes: 3,
          pinnedNote: 'Schlüssel – liegt beim Hausmeister',
        },
        { id: 5, kind: 'PERSON', displayName: 'Musterfrau, Erika', pinnedNotes: 2 },
      ],
      page: 0,
      size: 20,
      totalItems: 2,
    });
    const element = await render();

    expect(
      element.querySelector('[data-testid="contact-pinned-notes-4"]')?.getAttribute('aria-label'),
    ).toBe('Schlüssel – liegt beim Hausmeister (+ 2 more)');
    expect(
      element.querySelector('[data-testid="contact-pinned-notes-5"]')?.getAttribute('aria-label'),
    ).toBe('Pinned notes: 2');
  });

  it('offers no create action to read-only roles', async () => {
    canEditMasterData.set(false);
    const element = await render();

    expect(element.querySelector('[data-testid="contact-create"]')).toBeNull();
  });
});
