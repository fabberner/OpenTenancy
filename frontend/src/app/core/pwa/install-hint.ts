import { Injectable, signal } from '@angular/core';

const STORAGE_KEY = 'ot.installHint';

/** What the install hint needs to know about the browser. */
export interface BrowserInfo {
  readonly userAgent: string;
  readonly maxTouchPoints: number;
  /** Opened from the home screen (Safari's `navigator.standalone` or the display mode). */
  readonly standalone: boolean;
}

/**
 * Whether the browser runs on an iPhone or iPad. iPadOS reports itself as a Mac, but a Mac has no touch screen.
 */
export function isAppleMobile(info: Pick<BrowserInfo, 'userAgent' | 'maxTouchPoints'>): boolean {
  return (
    /\b(iPhone|iPad|iPod)\b/.test(info.userAgent) ||
    (/\bMacintosh\b/.test(info.userAgent) && info.maxTouchPoints > 1)
  );
}

/** The hint is for iPhone and iPad in the browser only: there the browsers offer no install prompt. */
export function installHintApplies(info: BrowserInfo): boolean {
  return isAppleMobile(info) && !info.standalone;
}

function currentBrowser(): BrowserInfo {
  const nav = globalThis.navigator as (Navigator & { standalone?: boolean }) | undefined;
  return {
    userAgent: nav?.userAgent ?? '',
    maxTouchPoints: nav?.maxTouchPoints ?? 0,
    standalone:
      nav?.standalone === true ||
      (globalThis.matchMedia?.('(display-mode: standalone)').matches ?? false),
  };
}

function storage(): Storage | undefined {
  try {
    return globalThis.localStorage;
  } catch {
    return undefined;
  }
}

/**
 * The one-time note "Add to Home Screen" in the user menu (requirement 117, decision 346): on iPhone and iPad in the
 * browser, until the user confirmed it once.
 */
@Injectable({ providedIn: 'root' })
export class InstallHint {
  private readonly dismissed = signal(readDismissed());
  private readonly applies = installHintApplies(currentBrowser());

  visible(): boolean {
    return this.applies && !this.dismissed();
  }

  dismiss(): void {
    this.dismissed.set(true);
    try {
      storage()?.setItem(STORAGE_KEY, 'dismissed');
    } catch {
      // Private mode: the note comes back next time.
    }
  }
}

function readDismissed(): boolean {
  try {
    return storage()?.getItem(STORAGE_KEY) === 'dismissed';
  } catch {
    return false;
  }
}
