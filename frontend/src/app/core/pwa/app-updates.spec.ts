import { TestBed } from '@angular/core/testing';
import { SwUpdate, VersionEvent } from '@angular/service-worker';
import { Subject } from 'rxjs';

import { AppUpdates, UPDATE_CHECK_INTERVAL_MS } from './app-updates';

function fakeUpdates(isEnabled = true) {
  return {
    isEnabled,
    versionUpdates: new Subject<VersionEvent>(),
    unrecoverable: new Subject<{ type: 'UNRECOVERABLE_STATE'; reason: string }>(),
    checkForUpdate: vi.fn().mockResolvedValue(false),
    activateUpdate: vi.fn().mockResolvedValue(true),
  };
}

function setUp(updates = fakeUpdates()) {
  TestBed.configureTestingModule({ providers: [{ provide: SwUpdate, useValue: updates }] });
  return { service: TestBed.inject(AppUpdates), updates };
}

describe('AppUpdates (requirement 117)', () => {
  afterEach(() => vi.useRealTimers());

  it('offers a new version only after it is ready, and activates it on reload', async () => {
    const { service, updates } = setUp();
    service.start();

    updates.versionUpdates.next({
      type: 'VERSION_DETECTED',
      version: { hash: 'b' },
    });
    expect(service.state()).toBeNull();
    updates.versionUpdates.next({
      type: 'VERSION_READY',
      currentVersion: { hash: 'a' },
      latestVersion: { hash: 'b' },
    });
    expect(service.state()).toBe('ready');

    const reloadPage = vi.fn();
    await service.reload(reloadPage);
    expect(updates.activateUpdate).toHaveBeenCalled();
    expect(reloadPage).toHaveBeenCalled();
  });

  it('asks for a reload when the cached version is broken', () => {
    const { service, updates } = setUp();
    service.start();

    updates.unrecoverable.next({ type: 'UNRECOVERABLE_STATE', reason: 'missing file' });

    expect(service.state()).toBe('broken');
  });

  it('checks every 6 hours while the app is open', () => {
    vi.useFakeTimers();
    const { service, updates } = setUp();
    service.start();

    vi.advanceTimersByTime(UPDATE_CHECK_INTERVAL_MS - 1);
    expect(updates.checkForUpdate).not.toHaveBeenCalled();
    vi.advanceTimersByTime(1);
    expect(updates.checkForUpdate).toHaveBeenCalledTimes(1);
  });

  it('does nothing without a service worker (development, desktop app)', () => {
    const { service, updates } = setUp(fakeUpdates(false));
    service.start();
    updates.versionUpdates.next({
      type: 'VERSION_READY',
      currentVersion: { hash: 'a' },
      latestVersion: { hash: 'b' },
    });
    expect(service.state()).toBeNull();
  });
});
