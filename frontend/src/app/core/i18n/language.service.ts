import { Injectable, inject } from '@angular/core';
import { TranslocoService } from '@jsverse/transloco';

import { Api } from '../../api/api';
import { setLanguage } from '../../api/fn/me/set-language';
import { setPortalLanguage } from '../../api/fn/portal/set-portal-language';
import { Language, isLanguage, rememberLanguage, storedLanguage } from './languages';

/**
 * The UI language (requirement 087, decision 261): stored per user in the backend, for portal users as the
 * correspondence language of their contact. The browser remembers the last language only for the time before the
 * session is known and for the Keycloak login page.
 */
@Injectable({ providedIn: 'root' })
export class LanguageService {
  private readonly transloco = inject(TranslocoService);
  private readonly api = inject(Api);

  /**
   * The language of a session: the choice of the login, otherwise the last one of this browser (so nobody who chose a
   * language before requirement 087 sees another one), otherwise the organization's.
   */
  sessionLanguage(choice: string | null, organizationLanguage: string | null): Language | null {
    for (const candidate of [choice, storedLanguage(), organizationLanguage]) {
      if (isLanguage(candidate)) {
        return candidate;
      }
    }
    return null;
  }

  /** Shows the application in the language, without storing it in the backend (e.g. the one of the session). */
  apply(language: string | null | undefined): void {
    if (!isLanguage(language)) {
      return;
    }
    if (this.transloco.getActiveLang() !== language) {
      this.transloco.setActiveLang(language);
    }
    rememberLanguage(language);
    document.documentElement.lang = language;
  }

  /** The user chose a language: shown at once and stored for staff or for the portal login. */
  async choose(language: Language, kind: 'staff' | 'portal' | 'none' | null): Promise<void> {
    this.apply(language);
    if (kind === 'staff') {
      await this.api.invoke(setLanguage, { body: { language } });
    } else if (kind === 'portal') {
      await this.api.invoke(setPortalLanguage, { body: { language } });
    }
  }
}
