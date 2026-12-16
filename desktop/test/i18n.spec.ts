import { describe, expect, it } from 'vitest';

import { TEXTS, languageOf, text, texts } from '../src/i18n';

describe('i18n', () => {
  it('uses German for German locales and English otherwise', () => {
    expect(languageOf('de-DE')).toBe('de');
    expect(languageOf('de')).toBe('de');
    expect(languageOf('en-US')).toBe('en');
    expect(languageOf('fr-FR')).toBe('en');
  });

  it('has the same keys in both languages', () => {
    expect(Object.keys(TEXTS.de).sort()).toEqual(Object.keys(TEXTS.en).sort());
  });

  it('fills parameters', () => {
    expect(text('en', 'offlineMessage', { url: 'https://nas.local' })).toBe(
      'The installation https://nas.local does not answer.',
    );
  });

  it('returns all texts of a language', () => {
    expect(texts('de').appName).toBe('OpenTenancy');
  });
});
