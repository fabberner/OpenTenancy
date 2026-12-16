import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialog, MatDialogRef } from '@angular/material/dialog';

import { Api } from '../../api/api';
import { createAppointment } from '../../api/fn/appointments/create-appointment';
import { getCalendar } from '../../api/fn/appointments/get-calendar';
import { listUsers } from '../../api/fn/users/list-users';
import type { AppointmentResponse } from '../../api/models/appointment-response';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { Notify } from '../../core/notify';
import { translocoTesting } from '../../../testing/transloco-testing';
import { AppointmentDialog, AppointmentDialogData } from './appointment-dialog';
import { instantOf } from './calendar';

describe('AppointmentDialog (requirement 216)', () => {
  const feedback = { saved: vi.fn(), failed: vi.fn() };
  const notify = { error: vi.fn(), confirm: vi.fn() };
  const close = vi.fn();
  let api: { invoke: ReturnType<typeof vi.fn> };
  let sameDay: AppointmentResponse[];

  const planned = (extra: Partial<AppointmentResponse>): AppointmentResponse => ({
    id: 1,
    title: 'Heizungswartung',
    startsAt: instantOf('2026-12-07', '10:00'),
    endsAt: instantOf('2026-12-07', '11:00'),
    allDay: false,
    status: 'PLANNED',
    participants: [],
    version: 0,
    ...extra,
  });

  async function render(data: AppointmentDialogData) {
    await TestBed.configureTestingModule({
      imports: [AppointmentDialog, translocoTesting()],
      providers: [
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
        { provide: Api, useValue: api },
        { provide: SaveFeedback, useValue: feedback },
        { provide: Notify, useValue: notify },
        { provide: MatDialogRef, useValue: { close } },
        { provide: MatDialog, useValue: { open: vi.fn() } },
        { provide: MAT_DIALOG_DATA, useValue: data },
        { provide: CurrentUserService, useValue: { canWriteLetters: () => false } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(AppointmentDialog);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const type = async (testId: string, value: string) => {
      const input = element.querySelector<HTMLInputElement>(`[data-testid="${testId}"]`)!;
      input.value = value;
      input.dispatchEvent(new Event('input'));
      await fixture.whenStable();
    };
    return { fixture, element, type };
  }

  beforeEach(() => {
    feedback.saved.mockReset();
    notify.error.mockReset();
    close.mockReset();
    sameDay = [];
    api = {
      invoke: vi.fn((fn: unknown) => {
        if (fn === listUsers) {
          return Promise.resolve([
            { id: 5, displayName: 'Mia Manager', active: true },
            { id: 6, displayName: 'Carl Clerk', active: true },
          ]);
        }
        if (fn === getCalendar) {
          return Promise.resolve({ appointments: sameDay, days: [] });
        }
        if (fn === createAppointment) {
          return Promise.resolve({
            appointment: planned({ id: 2 }),
            notInvited: ['Beispiel, Anna', 'Muster, Max'],
          });
        }
        return Promise.resolve([]);
      }),
    };
  });

  it('hints at an overlapping appointment of a chosen participant, and saving still works', async () => {
    sameDay = [
      planned({
        participants: [
          { userId: 5, name: 'Mia Manager', hasEmail: true },
          { contactId: 9, name: 'Max Muster', hasEmail: true },
          { userId: 6, name: 'Carl Clerk', hasEmail: true },
        ],
      }),
      planned({ id: 3, status: 'CANCELLED', participants: [{ userId: 5, hasEmail: true }] }),
    ];
    const { fixture, element, type } = await render({
      day: '2026-12-07',
      contacts: [{ id: 9, displayName: 'Max Muster' }],
    });
    expect(api.invoke).toHaveBeenCalledWith(getCalendar, {
      from: '2026-12-07',
      to: '2026-12-07',
      mine: false,
    });
    // 10:00–11:00 by default: Max Muster takes part in both.
    expect(
      element.querySelector('[data-testid="appointment-overlaps"] .text')?.textContent?.trim(),
    ).toBe('Overlaps: 10:00–11:00 Heizungswartung (Max Muster)');

    (
      fixture.componentInstance as unknown as {
        form: { controls: { userIds: { setValue(v: number[]): void } } };
      }
    ).form.controls.userIds.setValue([5]);
    await type('appointment-from', '10:30');
    await type('appointment-to', '11:30');
    expect(
      element.querySelector('[data-testid="appointment-overlaps"] .text')?.textContent?.trim(),
    ).toBe('Overlaps: 10:00–11:00 Heizungswartung (Mia Manager, Max Muster)');

    await type('appointment-from', '11:00');
    await type('appointment-to', '12:00');
    expect(element.querySelector('[data-testid="appointment-overlaps"]')).toBeNull();

    await type('appointment-from', '10:30');
    await type('appointment-title', 'Übergabe');
    element.querySelector<HTMLElement>('[data-testid="appointment-save"]')!.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(createAppointment, expect.anything());
  });

  it('names the contacts without email after saving with invitations', async () => {
    const { fixture, element, type } = await render({
      day: '2026-12-07',
      contacts: [{ id: 9, displayName: 'Muster, Max' }],
    });
    await type('appointment-title', 'Wohnungsbesichtigung');
    element.querySelector<HTMLElement>('[data-testid="appointment-save"]')!.click();
    await fixture.whenStable();

    expect(notify.error).toHaveBeenCalledWith(
      'Not invited (no email): Beispiel, Anna, Muster, Max – please tell them yourself.',
    );
    expect(close).toHaveBeenCalled();
  });

  it('does not name them when the contacts are not invited', async () => {
    const { fixture, element, type } = await render({ day: '2026-12-07' });
    await type('appointment-title', 'Wohnungsbesichtigung');
    element.querySelector<HTMLElement>('[data-testid="appointment-invite"] input')!.click();
    await fixture.whenStable();
    element.querySelector<HTMLElement>('[data-testid="appointment-save"]')!.click();
    await fixture.whenStable();

    expect(notify.error).not.toHaveBeenCalled();
    expect(close).toHaveBeenCalled();
  });

  it('marks a contact of a saved appointment who has no email', async () => {
    const { element } = await render({
      appointment: planned({
        participants: [
          { contactId: 9, name: 'Muster, Max', hasEmail: false },
          { contactId: 10, name: 'Beispiel, Anna', hasEmail: true },
        ],
      }),
    });
    expect(
      element
        .querySelector('[data-testid="appointment-contact-9"]')
        ?.textContent?.replace(/\s+/g, ' '),
    ).toContain('Muster, Max · not invited (no email)');
    expect(
      element.querySelector(
        '[data-testid="appointment-contact-10"] [data-testid="appointment-no-email"]',
      ),
    ).toBeNull();
  });
});
