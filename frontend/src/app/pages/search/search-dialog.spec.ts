import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { Router, provideRouter } from '@angular/router';

import { Api, SearchGroupResponse, search, searchPortal } from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { RecentRecords } from '../../core/search/recent-records';
import { translocoTesting } from '../../../testing/transloco-testing';
import { LetterActions } from '../letters/letter-actions.service';
import { TicketActions } from '../tickets/ticket-actions.service';
import { SearchDialog } from './search-dialog';

const GROUPS: SearchGroupResponse[] = [
  {
    kind: 'PROPERTY',
    total: 1,
    hits: [
      {
        kind: 'PROPERTY',
        id: 3,
        label: 'Wohnanlage Lindenhof',
        detail: 'Lindenstraße 12',
        archived: false,
      },
    ],
  },
  {
    kind: 'CONTACT',
    total: 12,
    hits: [{ kind: 'CONTACT', id: 9, label: 'Linde, Paul', archived: false }],
  },
];

describe('SearchDialog', () => {
  let api: { invoke: ReturnType<typeof vi.fn> };
  const close = vi.fn();
  const tickets = { edit: vi.fn().mockResolvedValue(undefined) };
  const letters = { write: vi.fn().mockResolvedValue(true) };
  const recent = { list: vi.fn(() => []), visited: vi.fn() };

  async function render(portal = false, canEdit = true) {
    api = { invoke: vi.fn().mockResolvedValue(GROUPS) };
    close.mockReset();
    await TestBed.configureTestingModule({
      imports: [SearchDialog, translocoTesting()],
      providers: [
        provideRouter([]),
        { provide: Api, useValue: api },
        { provide: MatDialogRef, useValue: { close } },
        { provide: MAT_DIALOG_DATA, useValue: { portal } },
        { provide: TicketActions, useValue: tickets },
        { provide: LetterActions, useValue: letters },
        { provide: RecentRecords, useValue: recent },
        {
          provide: CurrentUserService,
          useValue: { canEditMasterData: signal(canEdit), canWriteLetters: signal(canEdit) },
        },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(SearchDialog);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const input = element.querySelector<HTMLInputElement>('[data-testid="search-input"]')!;
    const type = async (value: string) => {
      input.value = value;
      input.dispatchEvent(new Event('input'));
      await new Promise((resolve) => setTimeout(resolve, 260));
      await fixture.whenStable();
    };
    const press = async (key: string, init: KeyboardEventInit = {}) => {
      input.dispatchEvent(new KeyboardEvent('keydown', { key, ...init }));
      await fixture.whenStable();
    };
    const rows = () =>
      Array.from(element.querySelectorAll<HTMLElement>('[role="option"]')).map((r) =>
        r.textContent!.trim(),
      );
    return { fixture, element, type, press, rows };
  }

  it('searches after two letters and lists the hits grouped with the total', async () => {
    const { element, type, rows } = await render();

    await type('l');
    expect(api.invoke).not.toHaveBeenCalled();

    await type('lind');
    expect(api.invoke).toHaveBeenCalledWith(search, { q: 'lind' });
    expect(rows()[0]).toContain('Wohnanlage Lindenhof');
    expect(element.querySelector('mark')?.textContent).toBe('Lind');
    expect(element.textContent).toContain('Contacts');
    expect(element.querySelector('[data-testid="search-count"]')?.textContent).toContain(
      '13 results',
    );
    expect(element.querySelector('[data-testid="search-show-all"]')?.textContent).toContain(
      'Show all 13',
    );
  });

  it('shows the passage of a document found by its text with the words marked', async () => {
    const { element, type } = await render();
    api.invoke.mockResolvedValue([
      {
        kind: 'DOCUMENT',
        total: 1,
        hits: [
          {
            kind: 'DOCUMENT',
            id: 5,
            label: 'Scan_0042.pdf',
            archived: false,
            ownerKind: 'PROPERTY',
            ownerId: 3,
            passage: 'Wasserschaden im ⟦Keller⟧ festgestellt',
          },
        ],
      },
    ] satisfies SearchGroupResponse[]);

    await type('Keller');

    const passage = element.querySelector('[data-testid="search-passage-DOCUMENT-5"]');
    expect(passage?.textContent).toBe('… Wasserschaden im Keller festgestellt …');
    expect(passage?.querySelector('mark')?.textContent).toBe('Keller');
  });

  it('opens the selected hit with Enter and remembers it', async () => {
    const { type, press } = await render();
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);

    await type('lind');
    await press('ArrowDown');
    await press('Enter');

    expect(navigate).toHaveBeenCalledWith('/contacts/9');
    expect(recent.visited).toHaveBeenCalledWith({
      kind: 'CONTACT',
      id: 9,
      label: 'Linde, Paul',
      link: '/contacts/9',
    });
    expect(close).toHaveBeenCalled();
  });

  it('opens a new tab with Ctrl+Enter', async () => {
    const { type, press } = await render();
    const open = vi.spyOn(globalThis, 'open').mockReturnValue(null);

    await type('lind');
    await press('Enter', { ctrlKey: true });

    expect(open).toHaveBeenCalledWith('/properties/3', '_blank', 'noopener');
    expect(close).not.toHaveBeenCalled();
  });

  it('offers a new ticket for the best hit only to users who may create one', async () => {
    const { type, rows, press } = await render();
    await type('lind');
    expect(rows().some((r) => r.includes('New ticket for Wohnanlage Lindenhof'))).toBe(true);

    await press('ArrowUp');
    await press('Enter');
    expect(close).toHaveBeenCalled();
    expect(tickets.edit).toHaveBeenCalledWith({ propertyId: 3 });

    TestBed.resetTestingModule();
    const reader = await render(false, false);
    await reader.type('lind');
    expect(reader.rows().some((r) => r.includes('New ticket'))).toBe(false);
  });

  it('filters by kind', async () => {
    const { element, type, fixture } = await render();
    await type('lind');
    element.querySelector<HTMLElement>('[data-testid="search-filter-CONTACT"]')!.click();
    await new Promise((resolve) => setTimeout(resolve, 260));
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenLastCalledWith(search, { q: 'lind', kinds: ['CONTACT'] });
  });

  it('searches the own records in the portal, without filters or actions', async () => {
    const { element, type, rows } = await render(true);
    api.invoke.mockResolvedValue([
      {
        kind: 'REQUEST',
        total: 1,
        hits: [
          { kind: 'REQUEST', id: 4, type: 'SUBLEASE', status: 'SUBMITTED', detail: 'Lindenhof' },
        ],
      },
    ]);

    await type('linden');

    expect(api.invoke).toHaveBeenCalledWith(searchPortal, { q: 'linden' });
    expect(element.querySelector('[data-testid="search-filter-ALL"]')).toBeNull();
    expect(rows()[0]).toContain('Lindenhof');
    expect(rows().some((r) => r.includes('New ticket'))).toBe(false);
  });
});
