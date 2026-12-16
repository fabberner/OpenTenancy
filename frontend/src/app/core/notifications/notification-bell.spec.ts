import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';

import { Api, listNotifications, markNotificationRead } from '../../api';
import { translocoTesting } from '../../../testing/transloco-testing';
import { NotificationBell } from './notification-bell';
import { NotificationBellService } from './notification-bell.service';
import { notificationLink } from './notification-kinds';

describe('NotificationBell', () => {
  const unread = signal(3);
  const bell = { unread: () => unread(), refresh: vi.fn() };
  let api: { invoke: ReturnType<typeof vi.fn> };

  async function render() {
    api = {
      invoke: vi.fn((fn: unknown) =>
        Promise.resolve(
          fn === listNotifications
            ? {
                items: [
                  {
                    id: 5,
                    kind: 'TICKET_NEW',
                    recordId: 12,
                    params: { number: 'T-000012' },
                    createdAt: '2026-12-03T08:00:00Z',
                  },
                ],
                page: 0,
                size: 8,
                totalItems: 1,
              }
            : undefined,
        ),
      ),
    };
    await TestBed.configureTestingModule({
      imports: [NotificationBell, translocoTesting()],
      providers: [
        provideRouter([]),
        { provide: Api, useValue: api },
        { provide: NotificationBellService, useValue: bell },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(NotificationBell);
    await fixture.whenStable();
    return fixture;
  }

  it('shows the unread count and names it for screen readers', async () => {
    const fixture = await render();
    const element = fixture.nativeElement as HTMLElement;
    expect(element.querySelector('[data-testid="notification-count"]')?.textContent?.trim()).toBe(
      '3',
    );
    expect(
      element.querySelector('[data-testid="notification-bell"]')?.getAttribute('aria-label'),
    ).toBe('Notifications, 3 unread');
  });

  it('opens a notification: marks it read and navigates to the record', async () => {
    const fixture = await render();
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
    (fixture.nativeElement as HTMLElement)
      .querySelector<HTMLElement>('[data-testid="notification-bell"]')!
      .click();
    await fixture.whenStable();
    const item = document.querySelector<HTMLElement>('[data-testid="notification-5"]')!;
    expect(item.textContent).toContain('New ticket T-000012');
    item.click();
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(markNotificationRead, { id: 5 });
    expect(bell.refresh).toHaveBeenCalled();
    expect(navigate).toHaveBeenCalledWith('/tickets/12');
  });
});

describe('notification links', () => {
  it('lead to the record or its list', () => {
    expect(notificationLink({ kind: 'REQUEST_REPLY', recordId: 4 })).toBe('/requests/4');
    expect(notificationLink({ kind: 'TASK_OVERDUE', recordId: 4 })).toBe('/tasks');
    expect(
      notificationLink({ kind: 'CONFIRMATION_EXPIRED', recordId: 4, recordTable: 'lease' }),
    ).toBe('/leases/4');
    expect(
      notificationLink({ kind: 'CONFIRMATION_EXPIRED', recordId: 4, recordTable: 'contact' }),
    ).toBe('/contacts/4');
    expect(notificationLink({ kind: 'RENT_ARREARS', recordId: 4 })).toBe('/accounting/dunning');
    expect(notificationLink({ kind: 'DOCUMENT_INBOX_NEW', recordId: 11 })).toBe(
      '/documents?tab=inbox',
    );
    // Requirement 145: the portal.
    expect(notificationLink({ kind: 'PORTAL_REPLY', recordId: 9, recordTable: 'ticket' })).toBe(
      '/portal/tickets/9',
    );
    expect(
      notificationLink({ kind: 'PORTAL_STATUS', recordId: 9, recordTable: 'portal_request' }),
    ).toBe('/portal/requests/9');
    expect(notificationLink({ kind: 'PORTAL_LETTER', recordId: 9 })).toBe('/portal/documents');
    expect(notificationLink({ kind: 'PORTAL_READING', recordId: 9 })).toBe(
      '/portal/meter-readings',
    );
  });
});
