export const AVAILABLE_LANGUAGES = ['en', 'de'] as const;
export type Language = (typeof AVAILABLE_LANGUAGES)[number];

export const DEFAULT_LANGUAGE: Language = 'en';

const STORAGE_KEY = 'ot.language';

export function isLanguage(value: unknown): value is Language {
  return typeof value === 'string' && (AVAILABLE_LANGUAGES as readonly string[]).includes(value);
}

/** Language chosen by the user earlier, otherwise the default (English). */
export function initialLanguage(
  storage: Pick<Storage, 'getItem'> | undefined = safeStorage(),
): Language {
  const stored = storage?.getItem(STORAGE_KEY);
  return isLanguage(stored) ? stored : DEFAULT_LANGUAGE;
}

/** The language chosen earlier in this browser, or null if none was (requirement 087). */
export function storedLanguage(
  storage: Pick<Storage, 'getItem'> | undefined = safeStorage(),
): Language | null {
  try {
    const stored = storage?.getItem(STORAGE_KEY);
    return isLanguage(stored) ? stored : null;
  } catch {
    return null;
  }
}

export function rememberLanguage(
  language: Language,
  storage: Pick<Storage, 'setItem'> | undefined = safeStorage(),
): void {
  storage?.setItem(STORAGE_KEY, language);
}

function safeStorage(): Storage | undefined {
  try {
    return globalThis.localStorage;
  } catch {
    return undefined;
  }
}
