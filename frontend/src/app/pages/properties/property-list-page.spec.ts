import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { Router, provideRouter } from '@angular/router';
import { of } from 'rxjs';

import { Api, PropertySummaryResponse, listProperties } from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { PropertyListPage, storedView } from './property-list-page';

describe('PropertyListPage', () => {
  const canEditMasterData = signal(true);
  const dialog = { open: vi.fn() };
  const lindenhof: PropertySummaryResponse = {
    id: 7,
    name: 'Lindenhof',
    address: {
      street: 'Lindenstraße',
      houseNumber: '12',
      zipCode: '10969',
      city: 'Berlin',
      countryCode: 'DE',
    },
    buildingCount: 2,
    unitCount: 14,
    archived: false,
    pinnedNotes: 2,
    occupiedUnits: 12,
    openTickets: 1,
  };
  let api: { invoke: ReturnType<typeof vi.fn> };

  beforeEach(async () => {
    // The table tests below use the list; the default view is tested on its own.
    localStorage.setItem('ot.properties.view', 'list');
    canEditMasterData.set(true);
    dialog.open.mockReset();
    api = {
      invoke: vi.fn((_fn: unknown, query: { page: number; size: number }) =>
        Promise.resolve({ items: [lindenhof], page: query.page, size: query.size, totalItems: 1 }),
      ),
    };
    await TestBed.configureTestingModule({
      imports: [PropertyListPage, translocoTesting()],
      providers: [
        provideRouter([]),
        { provide: Api, useValue: api },
        {
          provide: CurrentUserService,
          useValue: { canEditMasterData, userId: signal<number | null>(5) },
        },
        { provide: MatDialog, useValue: dialog },
      ],
    }).compileComponents();
  });

  async function render() {
    const fixture = TestBed.createComponent(PropertyListPage);
    await fixture.whenStable();
    return { fixture, element: fixture.nativeElement as HTMLElement };
  }

  it('shows picture tiles unless the list was chosen, also on phones', async () => {
    localStorage.removeItem('ot.properties.view');
    expect(storedView()).toBe('grid');
    const { fixture, element } = await render();
    fixture.detectChanges();
    expect(element.querySelector('[data-testid="property-grid"]')).not.toBeNull();
    localStorage.setItem('ot.properties.view', 'list');
    expect(storedView()).toBe('list');
  });

  it('lists the properties with address and building count', async () => {
    const { element } = await render();

    expect(api.invoke).toHaveBeenCalledWith(listProperties, {
      page: 0,
      size: 20,
      includeArchived: false,
    });
    const row = element.querySelector('[data-testid="property-row-7"]');
    expect(row?.textContent).toContain('Lindenhof');
    expect(row?.textContent).toContain('Lindenstraße 12, 10969 Berlin');
    expect(row?.textContent).toContain('2');
    expect(row?.textContent).toContain('14');
    // Requirement 125: pinned notes as an icon, without their content.
    expect(
      element.querySelector('[data-testid="property-pinned-notes-7"]')?.getAttribute('aria-label'),
    ).toBe('Pinned notes: 2');
  });

  it('shows archived properties on request', async () => {
    const { fixture, element } = await render();

    (element.querySelector('[data-testid="property-show-archived"]') as HTMLElement).click();
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenLastCalledWith(
      listProperties,
      expect.objectContaining({ page: 0, size: 20, includeArchived: true }),
    );
  });

  it('opens a property', async () => {
    const { element } = await render();
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
    const row = element.querySelector<HTMLElement>('[data-testid="property-row-7"]')!;

    // Requirement 134: the row follows the link of its name.
    expect(row.classList).toContain('ot-row-link');
    expect(row.querySelector('[data-testid="property-link-7"]')?.getAttribute('href')).toBe(
      '/properties/7',
    );
    row.querySelector<HTMLElement>('td:last-child')!.click();

    expect(String(navigate.mock.calls[0][0])).toBe('/properties/7');
  });

  it('opens the new property after creating it', async () => {
    dialog.open.mockReturnValue({ afterClosed: () => of({ ...lindenhof, id: 9 }) });
    const { fixture, element } = await render();
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);

    (element.querySelector('[data-testid="property-create"]') as HTMLElement).click();
    await fixture.whenStable();

    expect(navigate).toHaveBeenCalledWith(['/properties', 9]);
  });

  it('offers no create action to read-only roles', async () => {
    canEditMasterData.set(false);
    const { element } = await render();

    expect(element.querySelector('[data-testid="property-create"]')).toBeNull();
  });
});
