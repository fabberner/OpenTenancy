import { DEFAULT_LANGUAGE, initialLanguage, isLanguage, rememberLanguage } from './languages';

describe('languages', () => {
  it('uses the stored language if it is supported', () => {
    expect(initialLanguage({ getItem: () => 'de' })).toBe('de');
  });

  it('falls back to English for unknown or missing values', () => {
    expect(initialLanguage({ getItem: () => 'fr' })).toBe(DEFAULT_LANGUAGE);
    expect(initialLanguage({ getItem: () => null })).toBe(DEFAULT_LANGUAGE);
  });

  it('falls back to English if the browser storage is not accessible', () => {
    const storage = vi.spyOn(globalThis, 'localStorage', 'get').mockImplementation(() => {
      throw new DOMException('blocked', 'SecurityError');
    });
    try {
      expect(initialLanguage()).toBe(DEFAULT_LANGUAGE);
    } finally {
      storage.mockRestore();
    }
  });

  it('stores the chosen language', () => {
    const setItem = vi.fn();
    rememberLanguage('de', { setItem });
    expect(setItem).toHaveBeenCalledWith('ot.language', 'de');
  });

  it('recognizes supported languages only', () => {
    expect(isLanguage('en')).toBe(true);
    expect(isLanguage('de')).toBe(true);
    expect(isLanguage('EN')).toBe(false);
    expect(isLanguage(42)).toBe(false);
  });
});
