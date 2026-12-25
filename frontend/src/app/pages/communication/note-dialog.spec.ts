import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialog, MatDialogRef } from '@angular/material/dialog';
import { of } from 'rxjs';

import {
  Api,
  attachEml,
  createNote,
  createTask,
  getNote,
  listContactLeases,
  listProperties,
  readEml,
  updateNote,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { NoteDialog, NoteDialogData, sameLink, senderName } from './note-dialog';

describe('NoteDialog', () => {
  const close = vi.fn();
  let api: { invoke: ReturnType<typeof vi.fn> };
  let dialog: { open: ReturnType<typeof vi.fn> };

  async function render(data: NoteDialogData) {
    close.mockReset();
    await TestBed.configureTestingModule({
      imports: [NoteDialog, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        { provide: MatDialogRef, useValue: { close } },
        { provide: MAT_DIALOG_DATA, useValue: data },
        { provide: CurrentUserService, useValue: { canEditMasterData: () => true } },
      ],
    })
      .overrideProvider(MatDialog, { useValue: dialog })
      .compileComponents();
    const fixture = TestBed.createComponent(NoteDialog);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    const type = async (id: string, value: string) => {
      const input = byTestId(id) as HTMLInputElement;
      input.value = value;
      input.dispatchEvent(new Event('input'));
      await fixture.whenStable();
    };
    const settle = async () => {
      await new Promise((resolve) => setTimeout(resolve));
      await fixture.whenStable();
    };
    return { fixture, byTestId, type, settle };
  }

  const jonas = { link: { contactId: 4 }, label: 'Schulz, Jonas' };

  beforeEach(() => {
    dialog = { open: vi.fn(() => ({ afterClosed: () => of(undefined) })) };
    api = {
      invoke: vi.fn((fn: unknown, params?: { body?: unknown }) => {
        if (fn === listProperties) {
          return Promise.resolve({ items: [{ id: 7, name: 'Lindenhof' }], totalItems: 1 });
        }
        if (fn === listContactLeases) {
          return Promise.resolve([
            {
              id: 12,
              reference: 'M-000012',
              propertyId: 7,
              propertyName: 'Lindenhof',
              status: 'ACTIVE',
              unitNames: ['WE 01'],
              tenantNames: ['Schulz, Jonas'],
              startDate: '2024-01-01',
            },
          ]);
        }
        if (fn === readEml) {
          return Promise.resolve({
            subject: 'Heizung kalt',
            fromName: 'Jonas Schulz',
            fromAddress: 'jonas@example.com',
            to: 'info@example.com',
            text: 'Die Heizung ist kalt.',
            sentAt: '2026-11-30T07:15:00Z',
            attachments: ['Foto.pdf', 'tool.exe'],
            unsupported: ['tool.exe'],
            contacts: [{ link: { contactId: 9 }, label: 'Schulz, Jonas (privat)' }],
          });
        }
        if (fn === createTask) {
          return Promise.resolve({ id: 55 });
        }
        if (fn === createNote || fn === updateNote) {
          return Promise.resolve({ id: 3, ...(params?.body as object) });
        }
        if (fn === attachEml) {
          return Promise.resolve({ unsupported: ['tool.exe'] });
        }
        return Promise.resolve(undefined);
      }),
    };
  });

  it('records a call at the contact and offers the lease and property of the contact', async () => {
    const { byTestId, type, settle } = await render({ links: [jonas] });
    await settle();

    const proposals = byTestId('note-proposals')!;
    expect(proposals.textContent).toContain('M-000012 · WE 01');
    expect(proposals.textContent).toContain('Lindenhof');
    byTestId('note-proposal-0')!.click();
    await settle();
    await type('note-subject', 'Heizung kalt');
    await type('note-body', 'Ruft wegen der Heizung an');
    byTestId('note-save')!.click();
    await settle();

    expect(api.invoke).toHaveBeenCalledWith(createNote, {
      body: expect.objectContaining({
        kind: 'CALL',
        direction: 'IN',
        subject: 'Heizung kalt',
        body: 'Ruft wegen der Heizung an',
        links: [{ contactId: 4 }, { leaseId: 12 }],
      }),
    });
    expect(close).toHaveBeenCalledWith(expect.objectContaining({ unsupported: [] }));
  });

  it('fills an email from a .eml file and stores the file with the note', async () => {
    const { byTestId, settle } = await render({ links: [jonas] });
    const input = byTestId('note-eml-input') as HTMLInputElement;
    const file = new File(['From: jonas@example.com'], 'heizung.eml', { type: 'message/rfc822' });
    Object.defineProperty(input, 'files', { value: [file] });
    input.dispatchEvent(new Event('change'));
    await settle();

    expect((byTestId('note-subject') as HTMLInputElement).value).toBe('Heizung kalt');
    expect((byTestId('note-email-from') as HTMLInputElement).value).toBe(
      'Jonas Schulz <jonas@example.com>',
    );
    expect(byTestId('note-eml-unsupported')!.textContent).toContain('tool.exe');
    expect(byTestId('note-proposals')!.textContent).toContain('Schulz, Jonas (privat)');

    byTestId('note-save')!.click();
    await settle();
    expect(api.invoke).toHaveBeenCalledWith(createNote, {
      body: expect.objectContaining({
        kind: 'EMAIL',
        emailFrom: 'Jonas Schulz <jonas@example.com>',
        emailTo: 'info@example.com',
        occurredAt: '2026-11-30T07:15:00.000Z',
      }),
    });
    expect(api.invoke).toHaveBeenCalledWith(attachEml, { id: 3, body: { file } });
    expect(close).toHaveBeenCalledWith(expect.objectContaining({ unsupported: ['tool.exe'] }));
  });

  it('creates the follow-up task first and links it', async () => {
    const { byTestId, type, settle } = await render({ links: [jonas] });
    await type('note-subject', 'Rückruf');
    byTestId('note-follow-up')!.querySelector('input')!.click();
    await settle();
    await type('note-task-due', '2026-12-04');
    byTestId('note-save')!.click();
    await settle();

    expect(api.invoke).toHaveBeenCalledWith(createTask, {
      body: { type: 'CALL', title: 'Rückruf', dueDate: '2026-12-04', contactId: 4 },
    });
    expect(api.invoke).toHaveBeenCalledWith(createNote, {
      body: expect.objectContaining({ taskId: 55 }),
    });
  });

  it('cannot be saved without an object', async () => {
    const { byTestId } = await render({ links: [] });

    expect(byTestId('note-save')!.hasAttribute('disabled')).toBe(true);
  });

  it('takes over an email with the contact, its lease and property chosen (requirement 159)', async () => {
    const eml = new File(['raw'], 'email.eml', { type: 'message/rfc822' });
    const { byTestId, settle } = await render({ eml });
    await settle();
    await settle();

    const links = byTestId('note-links')!.textContent!;
    expect(links).toContain('Schulz, Jonas (privat)');
    expect(links).toContain('M-000012');
    expect(links).toContain('Lindenhof');
    expect(byTestId('note-eml-existing')).toBeNull();

    byTestId('note-save')!.click();
    await settle();
    expect(api.invoke).toHaveBeenCalledWith(createNote, {
      body: expect.objectContaining({
        kind: 'EMAIL',
        direction: 'IN',
        links: [{ contactId: 9 }, { leaseId: 12 }, { propertyId: 7 }],
      }),
    });
    expect(api.invoke).toHaveBeenCalledWith(attachEml, { id: 3, body: { file: eml } });
  });

  it('names an email that was taken over before', async () => {
    const invoke = api.invoke.getMockImplementation() as (
      fn: unknown,
      params?: { body?: unknown },
    ) => Promise<unknown>;
    api.invoke.mockImplementation((fn: unknown, params?: { body?: unknown }) =>
      fn === readEml
        ? Promise.resolve({ attachments: [], unsupported: [], contacts: [], existingNoteId: 8 })
        : invoke(fn, params),
    );
    const { byTestId, settle } = await render({ eml: new File(['raw'], 'email.eml') });
    await settle();

    expect(byTestId('note-eml-existing')?.textContent).toContain(
      'This email is already in the correspondence.',
    );
    byTestId('note-eml-open-existing')!.click();
    await settle();
    expect(api.invoke).toHaveBeenCalledWith(getNote, { id: 8 });
    expect(dialog.open).toHaveBeenCalledWith(NoteDialog, expect.anything());
  });

  it('creates the unknown sender as contact and links it (requirement 218)', async () => {
    const invoke = api.invoke.getMockImplementation() as (
      fn: unknown,
      params?: { body?: unknown },
    ) => Promise<unknown>;
    api.invoke.mockImplementation((fn: unknown, params?: { body?: unknown }) =>
      fn === readEml
        ? Promise.resolve({
            fromName: 'Erika Maria Musterfrau',
            fromAddress: 'erika@example.com',
            attachments: [],
            unsupported: [],
            contacts: [],
          })
        : invoke(fn, params),
    );
    dialog.open.mockReturnValue({
      afterClosed: () => of({ id: 21, displayName: 'Musterfrau, Erika Maria' }),
    });
    const { byTestId, settle } = await render({ eml: new File(['raw'], 'email.eml') });
    await settle();

    expect(byTestId('note-unknown-sender')?.textContent).toContain(
      'No contact has the address erika@example.com.',
    );
    byTestId('note-create-contact')!.click();
    await vi.waitFor(() => expect(dialog.open).toHaveBeenCalled(), { timeout: 5000 });
    await settle();
    expect(dialog.open).toHaveBeenCalledWith(expect.anything(), {
      data: {
        prefill: {
          kind: 'PERSON',
          email: 'erika@example.com',
          firstName: 'Erika Maria',
          lastName: 'Musterfrau',
        },
      },
    });
    expect(byTestId('note-links')!.textContent).toContain('Musterfrau, Erika Maria');
    expect(byTestId('note-unknown-sender')).toBeNull();
  });

  it('names its place in a sequence and can skip an email (requirement 218)', async () => {
    const { byTestId, settle } = await render({
      eml: new File(['raw'], 'email.eml'),
      sequence: { index: 2, count: 3 },
    });
    await settle();

    expect(byTestId('note-dialog-title')?.textContent).toContain('Take over email 2 of 3');
    byTestId('note-skip')!.click();
    expect(close).toHaveBeenCalledWith('skip');
  });

  it('splits the name of a sender into first and last name', () => {
    expect(senderName('Jonas Schulz')).toEqual({ firstName: 'Jonas', lastName: 'Schulz' });
    expect(senderName('"Hausmeister"')).toEqual({ lastName: 'Hausmeister' });
    expect(senderName('jonas@example.com')).toEqual({});
    expect(senderName(null)).toEqual({});
  });

  it('compares links by their object', () => {
    expect(sameLink({ contactId: 4 }, { contactId: 4 })).toBe(true);
    expect(sameLink({ contactId: 4 }, { leaseId: 4 })).toBe(false);
  });
});
