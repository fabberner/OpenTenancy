import { describe, expect, it } from 'vitest';

import { TEXTS, languageOf, text } from '../src/i18n';

describe('texts of the start page', () => {
  it('follows the language of the device', () => {
    expect(languageOf('de-AT')).toBe('de');
    expect(languageOf('en-GB')).toBe('en');
    expect(languageOf('fr-FR')).toBe('en');
    expect(languageOf(undefined)).toBe('en');
  });

  it('has the same texts in both languages and fills in values', () => {
    expect(Object.keys(TEXTS.de).sort()).toEqual(Object.keys(TEXTS.en).sort());
    expect(text('en', 'untrusted', { url: 'https://nas' })).toContain('https://nas/device-setup');
  });
});
