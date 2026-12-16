import { TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { Router, provideRouter } from '@angular/router';

import { Api, getNoteCard, pinNote, unpinNote } from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { NotesCard } from './notes-card';

describe('NotesCard (requirement 125)', () => {
  const notes = [
    {
      id: 7,
      occurredAt: '2026-11-20T09:00:00Z',
      subject: 'Schlüssel beim Hausmeister',
      summary: 'Der Ersatzschlüssel liegt im Büro.',
      kind: 'OTHER',
      pinnedAt: '2026-11-30T10:00:00Z',
    },
    {
      id: 3,
      occurredAt: '2026-11-30T09:00:00Z',
      subject: 'Heizung kalt',
      summary: 'x'.repeat(200),
      kind: 'CALL',
      direction: 'IN',
      authorName: 'Mia Manager',
    },
  ];
  let api: { invoke: ReturnType<typeof vi.fn> };
  const feedback = { saved: vi.fn(), failed: vi.fn() };

  async function render(canWrite = true) {
    api = {
      invoke: vi.fn((fn: unknown) => Promise.resolve(fn === getNoteCard ? notes : undefined)),
    };
    await TestBed.configureTestingModule({
      imports: [NotesCard, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        { provide: MatDialog, useValue: { open: vi.fn() } },
        { provide: SaveFeedback, useValue: feedback },
        {
          provide: CurrentUserService,
          useValue: { canWriteLetters: () => canWrite, canSeePersonalData: () => true },
        },
        provideRouter([]),
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(NotesCard);
    fixture.componentRef.setInput('scope', { propertyId: 5 });
    fixture.componentRef.setInput('self', { link: { propertyId: 5 }, label: 'Lindenhof' });
    await fixture.whenStable();
    return { fixture, element: fixture.nativeElement as HTMLElement };
  }

  it('shows pinned notes first and loads the notes of the object', async () => {
    const { element } = await render();
    expect(api.invoke).toHaveBeenCalledWith(getNoteCard, { propertyId: 5 });
    const items = [...element.querySelectorAll('[data-testid^="notes-card-"] .subject')];
    expect(items.map((i) => i.textContent?.trim())).toEqual([
      'Schlüssel beim Hausmeister',
      'Heizung kalt',
    ]);
    expect(element.querySelector('[data-testid="notes-card-7"]')!.classList).toContain('pinned');
    // Long notes can be opened in place.
    expect(element.querySelector('[data-testid="notes-card-more-3"]')).not.toBeNull();
    expect(element.querySelector('[data-testid="notes-card-more-7"]')).toBeNull();
  });

  it('pins and unpins at the object of the page', async () => {
    const { fixture, element } = await render();
    (element.querySelector('[data-testid="notes-card-pin-3"]') as HTMLButtonElement).click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(pinNote, { id: 3, propertyId: 5 });
    (element.querySelector('[data-testid="notes-card-pin-7"]') as HTMLButtonElement).click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(unpinNote, { id: 7, propertyId: 5 });
  });

  it('reports a refused pin (sixth note) and leads to all notes', async () => {
    const { fixture, element } = await render();
    api.invoke.mockImplementation((fn: unknown) =>
      fn === pinNote ? Promise.reject(new Error('limit')) : Promise.resolve(notes),
    );
    (element.querySelector('[data-testid="notes-card-pin-3"]') as HTMLButtonElement).click();
    await fixture.whenStable();
    expect(feedback.failed).toHaveBeenCalled();

    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    (element.querySelector('[data-testid="notes-card-all"]') as HTMLButtonElement).click();
    expect(navigate).toHaveBeenCalledWith(
      [],
      expect.objectContaining({ queryParams: { tab: 'communication' } }),
    );
  });

  it('offers no changes without the permission to write', async () => {
    const { element } = await render(false);
    expect(element.querySelector('[data-testid="notes-card-add"]')).toBeNull();
    expect(element.querySelector('[data-testid="notes-card-pin-3"]')).toBeNull();
  });
});
