import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';

/** The country whose flag stands for a language (decision 338): German → Germany, English → United Kingdom. */
export const LANGUAGE_COUNTRIES: Readonly<Record<string, string>> = { de: 'DE', en: 'GB' };

/** The bundled flag of an ISO 3166-1 alpha-2 code (requirement 114), or null for anything else. */
export function flagUrl(code: string | null | undefined): string | null {
  return code && /^[A-Za-z]{2}$/.test(code) ? `flags/${code.toLowerCase()}.svg` : null;
}

/**
 * A small flag before a country, nationality or language (requirement 114). Decoration only: the name next to it is
 * the text; without a known code an empty space of the same width keeps names aligned. The SVG files are bundled
 * (package flag-icons, MIT), so no request leaves the application.
 */
@Component({
  selector: 'ot-flag',
  changeDetection: ChangeDetectionStrategy.OnPush,
  styles: `
    :host {
      display: inline-block;
      width: 20px;
      height: 15px;
      flex: none;
      vertical-align: -2px;
      margin-inline-end: var(--ot-space-2);
    }
    img {
      display: block;
      width: 20px;
      height: 15px;
      border-radius: 2px;
      outline: 1px solid var(--mat-sys-outline-variant);
      outline-offset: -1px;
      object-fit: cover;
    }
  `,
  template: `
    @if (url(); as src) {
      <img [src]="src" alt="" width="20" height="15" loading="lazy" decoding="async" />
    }
  `,
})
export class Flag {
  /** ISO 3166-1 alpha-2 code of a country. */
  readonly country = input<string | null | undefined>(undefined);
  /** A language code (de, en); its country's flag is shown. */
  readonly language = input<string | null | undefined>(undefined);

  protected readonly url = computed(() => {
    const language = this.language();
    return flagUrl(language ? LANGUAGE_COUNTRIES[language] : this.country());
  });
}
