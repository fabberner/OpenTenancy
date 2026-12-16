import { DestroyRef, Injectable, inject, signal } from '@angular/core';
import { MatDialog, MatDialogRef } from '@angular/material/dialog';

import { AuthService } from './auth.service';
import { IdleWarningDialog } from './idle-warning-dialog';

/** Seconds of the warning before the automatic logout. */
export const WARNING_SECONDS = 60;
/** The activity of this browser, shared by its tabs. */
export const ACTIVITY_KEY = 'ot.lastActivity';
/** Why the user was logged out, for the page after the logout (minutes of the automatic logout). */
export const SIGNED_OUT_KEY = 'ot.signedOutAfter';
/** The page the user was on, to return to after logging in again. */
export const RETURN_KEY = 'ot.returnPath';
/** Session storage: the minutes of an automatic logout, shown as a message after the next login (requirement 149). */
export const IDLE_NOTICE_KEY = 'ot.idleNotice';
/** Session storage: the setup assistant was opened after this login (requirement 154). */
export const SETUP_SHOWN_KEY = 'ot.setupShown';
const CHANNEL = 'ot-idle';
/** Activity is recorded at most this often (ms), so typing does not write on every key. */
const RECORD_INTERVAL = 5_000;
/** Keys, clicks, touch and scrolling count; mouse moves alone do not (decision 336). */
const EVENTS = ['keydown', 'pointerdown', 'wheel', 'scroll', 'touchstart'] as const;

type Message = { type: 'activity'; at: number } | { type: 'logout' };

/**
 * Automatic logout after inactivity (requirement 113, decision 309): every tab of the application in this browser
 * shares the time of the last activity; a minute before the end a dialog warns, at the end the user is logged out at
 * Keycloak and all tabs show the page "Logged out". Times are taken from Date.now(), so after a sleep of the
 * computer the time that passed counts and the user is logged out at once.
 */
@Injectable({ providedIn: 'root' })
export class IdleService {
  private readonly auth = inject(AuthService);
  private readonly dialog = inject(MatDialog);

  /** Seconds until the logout while the warning is shown. */
  readonly remaining = signal(WARNING_SECONDS);

  private timeoutMs = 0;
  private lastActivity = 0;
  private lastRecorded = 0;
  private timer: ReturnType<typeof setInterval> | undefined;
  private channel: BroadcastChannel | undefined;
  private warning: MatDialogRef<IdleWarningDialog, boolean> | undefined;
  private stopped = true;
  private readonly onActivity = () => this.activity();
  private readonly onStorage = (event: StorageEvent) => {
    if (event.key === ACTIVITY_KEY && event.newValue) {
      this.remoteActivity(Number(event.newValue));
    }
  };

  constructor() {
    inject(DestroyRef).onDestroy(() => this.stop());
  }

  /** Starts watching with the organization's time in minutes. */
  start(minutes: number): void {
    this.stop();
    this.stopped = false;
    this.timeoutMs = minutes * 60_000;
    // Loading the application is activity; the other tabs take this time over.
    this.lastActivity = Date.now();
    this.record(true);
    for (const type of EVENTS) {
      globalThis.addEventListener(type, this.onActivity, { capture: true, passive: true });
    }
    globalThis.addEventListener('storage', this.onStorage);
    if (typeof BroadcastChannel !== 'undefined') {
      this.channel = new BroadcastChannel(CHANNEL);
      this.channel.onmessage = (event: MessageEvent<Message>) => this.message(event.data);
    }
    this.timer = setInterval(() => this.tick(), 1_000);
  }

  stop(): void {
    this.stopped = true;
    clearInterval(this.timer);
    this.timer = undefined;
    for (const type of EVENTS) {
      globalThis.removeEventListener(type, this.onActivity, { capture: true });
    }
    globalThis.removeEventListener('storage', this.onStorage);
    this.channel?.close();
    this.channel = undefined;
    this.closeWarning();
  }

  /** "Stay logged in" in the warning. */
  stay(): void {
    this.lastActivity = Date.now();
    this.record(true);
    this.closeWarning();
  }

  /** "Log out now" in the warning, or the end of the time. */
  logout(): void {
    if (this.stopped) {
      return;
    }
    const minutes = Math.round(this.timeoutMs / 60_000);
    this.stop();
    this.post({ type: 'logout' });
    writeStorage(SIGNED_OUT_KEY, String(minutes), sessionStorage);
    writeStorage(RETURN_KEY, location.pathname + location.search, sessionStorage);
    this.auth.logout();
  }

  private activity(): void {
    // While the warning is shown only its buttons keep the login (a stray key press does not).
    if (this.warning) {
      return;
    }
    this.lastActivity = Date.now();
    this.record(false);
  }

  private record(force: boolean): void {
    if (!force && this.lastActivity - this.lastRecorded < RECORD_INTERVAL) {
      return;
    }
    this.lastRecorded = this.lastActivity;
    writeStorage(ACTIVITY_KEY, String(this.lastActivity));
    this.post({ type: 'activity', at: this.lastActivity });
  }

  private message(message: Message): void {
    if (message.type === 'activity') {
      this.remoteActivity(message.at);
    } else if (!this.stopped) {
      // Another tab has logged out at Keycloak; this one forgets its login and shows the same page.
      const minutes = Math.round(this.timeoutMs / 60_000);
      this.stop();
      writeStorage(SIGNED_OUT_KEY, String(minutes), sessionStorage);
      this.auth.logoutLocal();
      location.assign('/signed-out');
    }
  }

  private remoteActivity(at: number): void {
    if (at > this.lastActivity) {
      this.lastActivity = at;
      this.closeWarning();
    }
  }

  private tick(): void {
    const idle = Date.now() - this.lastActivity;
    if (idle >= this.timeoutMs) {
      this.logout();
      return;
    }
    const left = this.timeoutMs - idle;
    if (left <= WARNING_SECONDS * 1_000) {
      this.remaining.set(Math.ceil(left / 1_000));
      this.warning ??= this.openWarning();
    }
  }

  private openWarning(): MatDialogRef<IdleWarningDialog, boolean> {
    const ref = this.dialog.open<IdleWarningDialog, IdleService, boolean>(IdleWarningDialog, {
      data: this,
      disableClose: true,
      autoFocus: 'first-tabbable',
    });
    ref.afterClosed().subscribe(() => {
      if (this.warning === ref) {
        this.warning = undefined;
      }
    });
    return ref;
  }

  private closeWarning(): void {
    const ref = this.warning;
    this.warning = undefined;
    ref?.close();
  }

  private post(message: Message): void {
    this.channel?.postMessage(message);
  }
}

function writeStorage(key: string, value: string, storage: Storage = localStorage): void {
  try {
    storage.setItem(key, value);
  } catch {
    // Without storage (private mode) each tab keeps its own time.
  }
}

/** Reads and removes a value of this tab's session storage. */
export function takeSession(key: string): string | null {
  try {
    const value = sessionStorage.getItem(key);
    sessionStorage.removeItem(key);
    return value;
  } catch {
    return null;
  }
}

/** Reads a value of this tab's session storage. */
export function readSession(key: string): string | null {
  try {
    return sessionStorage.getItem(key);
  } catch {
    return null;
  }
}

/** Writes a value of this tab's session storage; without storage nothing is kept. */
export function writeSession(key: string, value: string): void {
  try {
    sessionStorage.setItem(key, value);
  } catch {
    // Without storage the value is not kept.
  }
}
