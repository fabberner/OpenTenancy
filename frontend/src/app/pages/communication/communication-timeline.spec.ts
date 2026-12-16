import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MatDialog } from '@angular/material/dialog';
import { of } from 'rxjs';

import { Api, getNote, getTimeline, pinNote } from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { CommunicationTimeline } from './communication-timeline';
import { NoteDialog } from './note-dialog';
import { dialogSize } from '../../core/dialog/dialog-size';

describe('CommunicationTimeline', () => {
  const dialog = { open: vi.fn() };
  const currentUser = { canWriteLetters: vi.fn(() => true), canSeePersonalData: vi.fn(() => true) };
  let api: { invoke: ReturnType<typeof vi.fn> };

  const entries = [
    {
      type: 'NOTE',
      id: 3,
      occurredAt: '2026-11-30T09:00:00Z',
      subject: 'Heizung kalt',
      summary: 'Ruft an',
      noteKind: 'CALL',
      direction: 'IN',
      authorName: 'Mia Manager',
      pinned: false,
    },
    {
      type: 'DISPATCH',
      id: 8,
      occurredAt: '2026-11-02T09:00:00Z',
      subject: 'Wartung',
      status: '1/5',
    },
    {
      type: 'LETTER',
      id: 4,
      occurredAt: '2026-10-15T09:00:00Z',
      subject: 'Mieterhöhung',
      status: 'POST',
      documentId: 21,
    },
  ];

  async function render() {
    await TestBed.configureTestingModule({
      imports: [CommunicationTimeline, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        { provide: MatDialog, useValue: dialog },
        { provide: CurrentUserService, useValue: currentUser },
        // Entries link to their letters and dispatches (RouterLink).
        provideRouter([]),
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(CommunicationTimeline);
    fixture.componentRef.setInput('scope', { contactId: 4 });
    fixture.componentRef.setInput('self', { link: { contactId: 4 }, label: 'Schulz, Jonas' });
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    return { fixture, element, byTestId };
  }

  beforeEach(() => {
    dialog.open.mockReset();
    dialog.open.mockReturnValue({ afterClosed: () => of(undefined) });
    api = {
      invoke: vi.fn((fn: unknown) =>
        fn === getTimeline
          ? Promise.resolve({ items: entries, page: 0, size: 20, totalItems: 3 })
          : fn === getNote
            ? Promise.resolve({ id: 3, links: [], files: [] })
            : Promise.resolve(undefined),
      ),
    };
  });

  it('lists notes, dispatches and letters grouped by month with their state', async () => {
    const { element, byTestId } = await render();

    expect(api.invoke).toHaveBeenCalledWith(getTimeline, {
      contactId: 4,
      direct: false,
      size: 20,
      page: 0,
    });
    expect(Array.from(element.querySelectorAll('.month'), (m) => m.textContent?.trim())).toEqual([
      'November 2026',
      'October 2026',
    ]);
    expect(byTestId('timeline-NOTE-3')!.textContent).toContain('Call (incoming)');
    expect(byTestId('timeline-NOTE-3')!.textContent).toContain('Mia Manager');
    expect(byTestId('timeline-DISPATCH-8')!.textContent).toContain('Read: 1 of 5');
    expect(byTestId('timeline-LETTER-4')!.textContent).toContain('Post');
  });

  it('pins a note of the object of the page (requirement 125)', async () => {
    const { fixture, byTestId } = await render();
    byTestId('note-pin-3')!.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(pinNote, { id: 3, contactId: 4 });
  });

  it('opens a note for editing and starts a new note with the object of the page', async () => {
    const { fixture, byTestId } = await render();

    byTestId('timeline-NOTE-3')!.querySelector<HTMLButtonElement>('.title')!.click();
    await fixture.whenStable();
    await new Promise((resolve) => setTimeout(resolve));
    expect(dialog.open).toHaveBeenCalledWith(NoteDialog, {
      data: { note: { id: 3, links: [], files: [] }, proposals: [] },
      ...dialogSize('m'),
    });

    byTestId('note-add')!.click();
    await fixture.whenStable();
    expect(dialog.open).toHaveBeenLastCalledWith(NoteDialog, {
      data: { links: [{ link: { contactId: 4 }, label: 'Schulz, Jonas' }], proposals: [] },
      ...dialogSize('m'),
    });
  });
});
