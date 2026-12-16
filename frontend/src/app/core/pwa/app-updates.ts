import { DestroyRef, Injectable, inject, signal } from '@angular/core';
import { SwUpdate } from '@angular/service-worker';

/** How often an open app asks the server for a new version (requirement 117): every 6 hours. */
export const UPDATE_CHECK_INTERVAL_MS = 6 * 60 * 60 * 1000;

/**
 * New versions of the installed web app (requirement 117): the service worker checks at every start and, while the
 * app is open, every 6 hours. When a new version is ready (or the cached one is broken), the shell shows a bar with
 * "Reload"; nothing reloads without that click, so open forms keep their input.
 */
@Injectable({ providedIn: 'root' })
export class AppUpdates {
  private readonly updates = inject(SwUpdate);
  private readonly destroyRef = inject(DestroyRef);

  /** "ready": a new version can be loaded; "broken": the cached version cannot be used any more. */
  readonly state = signal<'ready' | 'broken' | null>(null);
  private started = false;

  start(): void {
    if (this.started || !this.updates.isEnabled) {
      return;
    }
    this.started = true;
    const ready = this.updates.versionUpdates.subscribe((event) => {
      if (event.type === 'VERSION_READY') {
        this.state.set('ready');
      }
    });
    const broken = this.updates.unrecoverable.subscribe(() => this.state.set('broken'));
    const timer = setInterval(() => {
      this.updates.checkForUpdate().catch(() => undefined);
    }, UPDATE_CHECK_INTERVAL_MS);
    this.destroyRef.onDestroy(() => {
      ready.unsubscribe();
      broken.unsubscribe();
      clearInterval(timer);
    });
  }

  /** Activates the new version and loads the page again. */
  async reload(reloadPage: () => void = () => globalThis.location.reload()): Promise<void> {
    if (this.state() === 'ready') {
      await this.updates.activateUpdate().catch(() => false);
    }
    reloadPage();
  }
}
