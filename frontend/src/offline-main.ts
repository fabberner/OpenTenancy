import { Injectable } from '@angular/core';
import { type Translation, type TranslocoLoader } from '@jsverse/transloco';
import { type Observable, of } from 'rxjs';

import { initialLanguage } from './app/core/i18n/languages';
import { showOfflinePage } from './app/core/pwa/offline-page';
import { applyTheme, initialTheme } from './app/core/theme/theme';
import { OfflineStore } from './app/pages/site-inspections/offline-store';
import { startOffline } from './app/pages/site-inspections/offline-app';

/**
 * The self-contained site inspection page of the iOS app (requirement 223, gap L35, ADR-053): built as
 * site-inspection-offline.html with everything inlined (scripts/inline-offline.mjs). The app keeps a copy per
 * installation and shows it under the address that failed when the installation cannot be reached, so the page runs
 * with the installation's origin and reads the walk-throughs kept on this device.
 */
declare global {
  /** The translations needed offline, per language, written into the page by scripts/inline-offline.mjs. */
  var otOfflineTexts: Record<string, Translation> | undefined;
}

const inlined = (lang: string): Translation => globalThis.otOfflineTexts?.[lang] ?? {};

/** Transloco reads the inlined translations instead of i18n/<lang>.json. */
@Injectable({ providedIn: 'root' })
export class InlineTranslationLoader implements TranslocoLoader {
  getTranslation(lang: string): Observable<Translation> {
    return of(inlined(lang));
  }
}

applyTheme(initialTheme());

void startOffline(new OfflineStore(), InlineTranslationLoader)
  .catch(() => false)
  .then((started) => {
    if (!started) {
      // No walk-through on this device: "No connection", whose "Try again" loads the real address.
      void showOfflinePage(document, async () => Response.json(inlined(initialLanguage())));
    }
  });
