import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';

import { Api, setNotificationDefaults, setNotificationPreferences } from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { NOTIFICATION_KINDS } from '../../core/notifications/notification-kinds';
import { translocoTesting } from '../../../testing/transloco-testing';
import { NotificationPreferencesDialog } from './notification-preferences';

describe('NotificationPreferencesDialog', () => {
  const close = vi.fn();
  const feedback = { saved: vi.fn(), failed: vi.fn() };
  let api: { invoke: ReturnType<typeof vi.fn> };

  async function render(mode: 'own' | 'defaults') {
    api = { invoke: vi.fn().mockResolvedValue([]) };
    await TestBed.configureTestingModule({
      imports: [NotificationPreferencesDialog, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        { provide: SaveFeedback, useValue: feedback },
        { provide: MatDialogRef, useValue: { close } },
        {
          provide: MAT_DIALOG_DATA,
          useValue: {
            mode,
            current: NOTIFICATION_KINDS.map((kind) => ({ kind, delivery: 'IMMEDIATE' })),
          },
        },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(NotificationPreferencesDialog);
    await fixture.whenStable();
    return fixture.nativeElement as HTMLElement;
  }

  it('saves every occasion with the chosen delivery', async () => {
    const element = await render('own');
    element.querySelector<HTMLElement>('[data-testid="pref-TASK_DUE-OFF"] button')!.click();
    element.querySelector<HTMLElement>('[data-testid="notification-preferences-save"]')!.click();
    await vi.waitFor(() => expect(close).toHaveBeenCalledWith(true));

    const body = api.invoke.mock.calls[0][1].body;
    expect(api.invoke.mock.calls[0][0]).toBe(setNotificationPreferences);
    expect(body.preferences).toHaveLength(NOTIFICATION_KINDS.length);
    expect(body.preferences).toContainEqual({ kind: 'TASK_DUE', delivery: 'OFF' });
    expect(body.preferences).toContainEqual({ kind: 'TICKET_NEW', delivery: 'IMMEDIATE' });
    expect(feedback.saved).toHaveBeenCalled();
  });

  it('saves the organization defaults in that mode', async () => {
    const element = await render('defaults');
    expect(element.textContent).toContain('Default notification emails');
    element.querySelector<HTMLElement>('[data-testid="notification-preferences-save"]')!.click();
    await vi.waitFor(() => expect(api.invoke).toHaveBeenCalled());
    expect(api.invoke.mock.calls[0][0]).toBe(setNotificationDefaults);
  });
});
