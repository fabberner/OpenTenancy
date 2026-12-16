import { Injectable, signal } from '@angular/core';

/** Appearance chosen by the user (requirement 053): follow the system setting, or always light or dark. */
export const THEME_CHOICES = ['system', 'light', 'dark'] as const;
export type ThemeChoice = (typeof THEME_CHOICES)[number];

const STORAGE_KEY = 'ot.theme';
const CLASSES: Record<ThemeChoice, string | null> = {
  system: null,
  light: 'theme-light',
  dark: 'theme-dark',
};

export function isThemeChoice(value: unknown): value is ThemeChoice {
  return typeof value === 'string' && (THEME_CHOICES as readonly string[]).includes(value);
}

/** The appearance chosen earlier in this browser, otherwise the system setting. */
export function initialTheme(
  storage: Pick<Storage, 'getItem'> | undefined = safeStorage(),
): ThemeChoice {
  try {
    const stored = storage?.getItem(STORAGE_KEY);
    return isThemeChoice(stored) ? stored : 'system';
  } catch {
    return 'system';
  }
}

/** Sets the class of the root element that fixes the color scheme; without class the system setting applies. */
export function applyTheme(choice: ThemeChoice, root: Element = document.documentElement): void {
  for (const name of Object.values(CLASSES)) {
    if (name) {
      root.classList.remove(name);
    }
  }
  const name = CLASSES[choice];
  if (name) {
    root.classList.add(name);
  }
}

/** The colour schemes an organization chooses from (requirement 126, decision 365); blue is the default. */
export const COLOUR_SCHEMES = ['BLUE', 'GREEN', 'TEAL', 'VIOLET', 'BURGUNDY', 'GRAPHITE'] as const;
export type ColourScheme = (typeof COLOUR_SCHEMES)[number];

/** Sets the class of the scheme on the root element (`scheme-teal`); blue needs none. */
export function applyScheme(scheme: string | null, root: Element = document.documentElement): void {
  for (const name of COLOUR_SCHEMES) {
    root.classList.remove(schemeClass(name));
  }
  if (scheme && scheme !== 'BLUE' && (COLOUR_SCHEMES as readonly string[]).includes(scheme)) {
    root.classList.add(schemeClass(scheme));
  }
}

function schemeClass(scheme: string): string {
  return 'scheme-' + scheme.toLowerCase().replace('_', '-');
}

/** The appearance of the application; the choice is kept in the browser like the language. */
@Injectable({ providedIn: 'root' })
export class ThemeService {
  private readonly state = signal<ThemeChoice>(initialTheme());
  readonly choice = this.state.asReadonly();
  readonly choices = THEME_CHOICES;

  constructor() {
    applyTheme(this.state());
  }

  choose(choice: ThemeChoice): void {
    this.state.set(choice);
    applyTheme(choice);
    try {
      safeStorage()?.setItem(STORAGE_KEY, choice);
    } catch {
      // Storage blocked (private mode): the choice applies to this session only.
    }
  }
}

function safeStorage(): Storage | undefined {
  try {
    return globalThis.localStorage;
  } catch {
    return undefined;
  }
}
