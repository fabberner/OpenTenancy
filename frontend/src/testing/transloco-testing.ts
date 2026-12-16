import { TranslocoTestingModule, TranslocoTestingOptions } from '@jsverse/transloco';

import de from '../../public/i18n/de.json';
import en from '../../public/i18n/en.json';

/** Transloco with the real translation files, English active, no HTTP loading. */
export function translocoTesting(options: TranslocoTestingOptions = {}) {
  return TranslocoTestingModule.forRoot({
    langs: { en, de },
    translocoConfig: {
      availableLangs: ['en', 'de'],
      defaultLang: 'en',
      reRenderOnLangChange: true,
    },
    preloadLangs: true,
    ...options,
  });
}
