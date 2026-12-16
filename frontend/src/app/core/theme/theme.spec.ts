import { TestBed } from '@angular/core/testing';

import { ThemeService, applyScheme, applyTheme, initialTheme } from './theme';

describe('theme', () => {
  afterEach(() => {
    document.documentElement.classList.remove('theme-light', 'theme-dark');
    localStorage.removeItem('ot.theme');
  });

  it('follows the system setting without a stored choice', () => {
    expect(initialTheme({ getItem: () => null })).toBe('system');
    expect(initialTheme({ getItem: () => 'purple' })).toBe('system');
    expect(initialTheme({ getItem: () => 'dark' })).toBe('dark');
  });

  it('falls back to the system setting when the storage is blocked', () => {
    const blocked = {
      getItem: () => {
        throw new Error('SecurityError');
      },
    };
    expect(initialTheme(blocked)).toBe('system');
    expect(initialTheme(undefined)).toBe('system');
  });

  it('sets the class of the chosen appearance on the root element', () => {
    const root = document.createElement('html');
    applyTheme('dark', root);
    expect(root.className).toBe('theme-dark');
    applyTheme('light', root);
    expect(root.className).toBe('theme-light');
    applyTheme('system', root);
    expect(root.className).toBe('');
  });

  it('applies and remembers the choice', () => {
    const theme = TestBed.inject(ThemeService);
    theme.choose('dark');
    expect(theme.choice()).toBe('dark');
    expect(document.documentElement.classList.contains('theme-dark')).toBe(true);
    expect(localStorage.getItem('ot.theme')).toBe('dark');
    expect(initialTheme()).toBe('dark');
  });
});

describe('applyScheme (requirement 126)', () => {
  it('sets one scheme class and none for blue or unknown schemes', () => {
    const root = document.createElement('html');
    root.classList.add('theme-dark');

    applyScheme('BURGUNDY', root);
    expect([...root.classList]).toEqual(['theme-dark', 'scheme-burgundy']);

    applyScheme('TEAL', root);
    expect([...root.classList]).toEqual(['theme-dark', 'scheme-teal']);

    applyScheme('BLUE', root);
    expect([...root.classList]).toEqual(['theme-dark']);

    applyScheme('PINK', root);
    applyScheme(null, root);
    expect([...root.classList]).toEqual(['theme-dark']);
  });
});
