import { TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { Subject } from 'rxjs';

import { AuthService } from './auth.service';
import { ACTIVITY_KEY, IdleService, RETURN_KEY, SIGNED_OUT_KEY } from './idle.service';

describe('IdleService', () => {
  let auth: { logout: ReturnType<typeof vi.fn>; logoutLocal: ReturnType<typeof vi.fn> };
  let dialog: { open: ReturnType<typeof vi.fn> };
  let closed: Subject<boolean | undefined>;
  let service: IdleService;
  const minute = 60_000;

  beforeEach(() => {
    vi.useFakeTimers({
      toFake: ['setInterval', 'clearInterval', 'setTimeout', 'clearTimeout', 'Date'],
    });
    vi.setSystemTime(new Date('2026-12-01T10:00:00Z'));
    localStorage.clear();
    sessionStorage.clear();
    auth = { logout: vi.fn(), logoutLocal: vi.fn() };
    closed = new Subject();
    dialog = {
      open: vi.fn(() => ({
        afterClosed: () => closed,
        close: vi.fn(() => closed.next(undefined)),
      })),
    };
    TestBed.configureTestingModule({
      providers: [
        { provide: AuthService, useValue: auth },
        { provide: MatDialog, useValue: dialog },
      ],
    });
    service = TestBed.inject(IdleService);
  });

  afterEach(() => {
    service.stop();
    vi.useRealTimers();
  });

  it('warns a minute before the end and logs out at the end without activity', () => {
    service.start(30);

    vi.advanceTimersByTime(29 * minute - 1_000);
    expect(dialog.open).not.toHaveBeenCalled();

    vi.advanceTimersByTime(1_000);
    expect(dialog.open).toHaveBeenCalledTimes(1);
    expect(service.remaining()).toBe(60);

    vi.advanceTimersByTime(50_000);
    expect(service.remaining()).toBe(10);
    expect(auth.logout).not.toHaveBeenCalled();

    vi.advanceTimersByTime(10_000);
    expect(auth.logout).toHaveBeenCalledTimes(1);
    expect(sessionStorage.getItem(SIGNED_OUT_KEY)).toBe('30');
    expect(sessionStorage.getItem(RETURN_KEY)).toBe('/');
  });

  it('starts the time again with every key, click or scroll, but not with mouse moves', () => {
    service.start(5);

    vi.advanceTimersByTime(3 * minute);
    globalThis.dispatchEvent(new MouseEvent('mousemove'));
    vi.advanceTimersByTime(2 * minute);
    expect(auth.logout).toHaveBeenCalledTimes(1);

    auth.logout.mockClear();
    dialog.open.mockClear();
    service.start(5);
    vi.advanceTimersByTime(3 * minute);
    globalThis.dispatchEvent(new KeyboardEvent('keydown', { key: 'a' }));
    vi.advanceTimersByTime(3 * minute);
    expect(auth.logout).not.toHaveBeenCalled();
    expect(dialog.open).not.toHaveBeenCalled();
  });

  it('keeps the login with "Stay logged in"', () => {
    service.start(5);
    vi.advanceTimersByTime(4 * minute + 30_000);
    expect(dialog.open).toHaveBeenCalledTimes(1);

    service.stay();
    vi.advanceTimersByTime(4 * minute);
    expect(auth.logout).not.toHaveBeenCalled();
  });

  it('takes the activity of another tab over and closes its warning', () => {
    service.start(5);
    vi.advanceTimersByTime(4 * minute + 30_000);
    const warning = dialog.open.mock.results[0].value as { close: ReturnType<typeof vi.fn> };

    const now = Date.now();
    globalThis.dispatchEvent(
      new StorageEvent('storage', { key: ACTIVITY_KEY, newValue: String(now) }),
    );
    expect(warning.close).toHaveBeenCalled();

    vi.advanceTimersByTime(4 * minute);
    expect(auth.logout).not.toHaveBeenCalled();
  });

  it('logs out at once, without warning, when the computer slept longer than the time', () => {
    service.start(30);
    vi.advanceTimersByTime(minute);

    // The interval does not run while the computer sleeps; afterwards the clock has moved on.
    vi.setSystemTime(Date.now() + 2 * 60 * minute);
    vi.advanceTimersByTime(1_000);

    expect(auth.logout).toHaveBeenCalledTimes(1);
    expect(dialog.open).not.toHaveBeenCalled();
  });

  it('logs out only once', () => {
    service.start(5);
    service.logout();
    service.logout();
    vi.advanceTimersByTime(10 * minute);
    expect(auth.logout).toHaveBeenCalledTimes(1);
  });
});
