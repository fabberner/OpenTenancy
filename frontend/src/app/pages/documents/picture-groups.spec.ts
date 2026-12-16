import { TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';

import {
  Api,
  Picture,
  PictureGroupResponse,
  assignGroupPictures,
  createPictureGroup,
  listBills,
  listPictureGroups,
  listTickets,
} from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { comparable } from './picture-compare-dialog';
import { PictureGroupDialog } from './picture-group-dialog';
import { PictureGroupPickDialog } from './picture-group-pick-dialog';
import { PictureGroups, groupPeriod } from './picture-groups';
import { Thumbnails } from './thumbnail';

describe('PictureGroups', () => {
  const dialog = { open: vi.fn() };
  let api: { invoke: ReturnType<typeof vi.fn> };

  const group: PictureGroupResponse = {
    id: 5,
    propertyId: 7,
    propertyName: 'Lindenhof',
    unitId: 21,
    unitName: 'WE 01',
    title: 'Badsanierung',
    dateFrom: '2026-10-01',
    dateTo: '2026-10-20',
    description: 'Fliesen und Dusche',
    ticketId: 3,
    ticketReference: 'T-000003',
    ticketTitle: 'Bad undicht',
    bills: [{ id: 9, vendorName: 'Fliesen Meyer', invoiceNumber: 'R-1' }],
    portalVisible: true,
    pictureCount: 2,
    pictures: [
      { documentId: 1, fileName: 'vorher.jpg', phase: 'BEFORE' },
      { documentId: 2, fileName: 'nachher.jpg', phase: 'AFTER' },
    ],
    version: 0,
  };
  const picture = (id: number, overrides: Partial<Picture> = {}): Picture =>
    ({
      id,
      fileName: `${id}.jpg`,
      pictureType: 'OTHER',
      source: 'PROPERTY',
      createdAt: '2026-10-01T10:00:00Z',
      cover: false,
      version: 0,
      ...overrides,
    }) as Picture;

  async function render() {
    await TestBed.configureTestingModule({
      imports: [PictureGroups, translocoTesting()],
      providers: [
        provideRouter([]),
        { provide: Api, useValue: api },
        { provide: MatDialog, useValue: dialog },
        { provide: SaveFeedback, useValue: { saved: vi.fn(), failed: vi.fn() } },
        { provide: Thumbnails, useValue: { url: () => Promise.resolve('blob:x') } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(PictureGroups);
    fixture.componentRef.setInput('propertyId', 7);
    fixture.componentRef.setInput('canEdit', true);
    fixture.componentRef.setInput('pictures', [
      picture(1, { groupId: 5, unitId: 21 }),
      picture(2, { groupId: 5, unitId: 21 }),
      picture(3, { unitId: 21 }),
      picture(4, { unitId: 22 }),
      picture(8, { source: 'TICKET' }),
    ]);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    return { fixture, byTestId };
  }

  beforeEach(() => {
    dialog.open.mockReset();
    dialog.open.mockReturnValue({ afterClosed: () => of(true) });
    api = {
      invoke: vi.fn((fn: unknown) =>
        fn === listPictureGroups ? Promise.resolve([group]) : Promise.resolve(undefined),
      ),
    };
  });

  it('shows the group with period, links and phases, and the own pictures without group', async () => {
    const { byTestId } = await render();

    const section = byTestId('picture-group-section-5')!.textContent!;
    expect(section).toContain('Badsanierung');
    expect(section).toContain('01/10/2026 – 20/10/2026');
    expect(section).toContain('T-000003 · Bad undicht');
    expect(section).toContain('Owner portal');
    expect(byTestId('group-picture-1')!.textContent).toContain('Before');
    expect(byTestId('picture-group-compare-5')).not.toBeNull();
    // Own pictures without group; ticket photos are not offered.
    expect(byTestId('picture-group-section-none')!.textContent).toContain('Without group (2)');
  });

  it('offers only own pictures of the group unit that are not in the group yet', async () => {
    const { fixture, byTestId } = await render();

    byTestId('picture-group-pick-5')!.click();
    await fixture.whenStable();

    expect(dialog.open).toHaveBeenCalledWith(PictureGroupPickDialog, {
      data: { group, pictures: [expect.objectContaining({ id: 3 })] },
      width: '48rem',
    });
  });

  it('sets the phase of a picture from its menu', async () => {
    const { fixture, byTestId } = await render();

    byTestId('group-picture-menu-2')!.click();
    await fixture.whenStable();
    Array.from(document.querySelectorAll<HTMLElement>('[mat-menu-item]'))
      .find((item) => item.textContent?.includes('During'))!
      .click();
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(assignGroupPictures, {
      id: 5,
      body: { pictures: [{ documentId: 2, phase: 'DURING' }] },
    });
  });

  it('shows the photos of the linked ticket under "From the ticket", read-only (requirement 095)', async () => {
    api.invoke.mockImplementation((fn: unknown) =>
      fn === listPictureGroups
        ? Promise.resolve([
            {
              ...group,
              ticketPictures: [
                { documentId: 8, fileName: 'fleck.jpg' },
                { documentId: 11, fileName: 'decke.jpg' },
              ],
            },
          ])
        : Promise.resolve(undefined),
    );
    const { fixture, byTestId } = await render();
    const opened: number[] = [];
    fixture.componentInstance.openPicture.subscribe((id) => opened.push(id));

    const section = byTestId('picture-group-section-5')!.textContent!;
    expect(section).toContain('From the ticket');
    const ticketPictures = byTestId('picture-group-ticket-pictures-5')!;
    expect(ticketPictures.querySelectorAll('li')).toHaveLength(2);
    // No phase, no menu.
    expect(ticketPictures.querySelector('.phase')).toBeNull();
    expect(byTestId('group-picture-menu-8')).toBeNull();
    // A photo in the gallery opens its viewer; one the gallery does not show leads to the ticket.
    byTestId('group-ticket-picture-8')!.click();
    expect(opened).toEqual([8]);
    expect(byTestId('group-ticket-picture-11')!.getAttribute('href')).toBe('/tickets/3');

    // Neither offered in "Add pictures" nor compared.
    byTestId('picture-group-pick-5')!.click();
    await fixture.whenStable();
    expect(dialog.open).toHaveBeenLastCalledWith(PictureGroupPickDialog, {
      data: expect.objectContaining({ pictures: [expect.objectContaining({ id: 3 })] }),
      width: '48rem',
    });
    byTestId('picture-group-compare-5')!.click();
    expect(dialog.open).toHaveBeenLastCalledWith(
      expect.anything(),
      expect.objectContaining({ data: { title: 'Badsanierung', pictures: group.pictures } }),
    );
  });

  it('shows no heading "From the ticket" without ticket photos', async () => {
    const { byTestId } = await render();

    expect(byTestId('picture-group-section-5')!.textContent).not.toContain('From the ticket');
    expect(byTestId('picture-group-ticket-pictures-5')).toBeNull();
  });

  it('formats a single day and a period, and compares only with before and after', () => {
    expect(groupPeriod({ dateFrom: '2026-10-01' }, 'de')).toBe('01.10.2026');
    expect(comparable([{ documentId: 1, phase: 'BEFORE' }])).toBe(false);
    expect(
      comparable([
        { documentId: 1, phase: 'BEFORE' },
        { documentId: 2, phase: 'AFTER' },
      ]),
    ).toBe(true);
  });
});

describe('PictureGroupDialog', () => {
  it('creates a unit group with period, ticket, bills and the portal switch', async () => {
    const close = vi.fn();
    const api = {
      invoke: vi.fn((fn: unknown) =>
        fn === listTickets || fn === listBills
          ? Promise.resolve({ items: [], totalItems: 0 })
          : Promise.resolve({ id: 5 }),
      ),
    };
    const { MAT_DIALOG_DATA, MatDialogRef } = await import('@angular/material/dialog');
    await TestBed.configureTestingModule({
      imports: [PictureGroupDialog, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        { provide: MatDialogRef, useValue: { close } },
        { provide: SaveFeedback, useValue: { saved: vi.fn(), failed: vi.fn() } },
        {
          provide: MAT_DIALOG_DATA,
          useValue: { propertyId: 7, units: [{ id: 21, name: 'WE 01' }], unitId: 21 },
        },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(PictureGroupDialog);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    const type = async (id: string, value: string) => {
      const input = byTestId(id) as HTMLInputElement;
      input.value = value;
      input.dispatchEvent(new Event('input'));
      await fixture.whenStable();
    };

    await type('picture-group-title', 'Badsanierung');
    await type('picture-group-from', '2026-10-01');
    await type('picture-group-to', '2026-10-20');
    byTestId('picture-group-portal')!.querySelector('input')!.click();
    byTestId('picture-group-save')!.click();
    await new Promise((resolve) => setTimeout(resolve));

    expect(api.invoke).toHaveBeenCalledWith(createPictureGroup, {
      propertyId: 7,
      body: {
        title: 'Badsanierung',
        dateFrom: '2026-10-01',
        dateTo: '2026-10-20',
        unitId: 21,
        billIds: [],
        portalVisible: true,
      },
    });
    expect(close).toHaveBeenCalledWith({ id: 5 });
  });
});
