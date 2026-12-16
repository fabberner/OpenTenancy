import { Injectable, computed, inject, resource } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { TranslocoService } from '@jsverse/transloco';

import { Api } from '../../api/api';
import type { SelectionListResponse } from '../../api/models/selection-list-response';
import { listSelectionLists } from '../../api/fn/selection-lists/list-selection-lists';

export type SelectionListName = SelectionListResponse['list'];

/** An option of a country field: ISO code and name in the UI language. */
export interface CountryOption {
  readonly code: string;
  readonly name: string;
}

/** The countries of a field: the frequent ones of the settings first, then all others by name. */
export interface CountryOptions {
  readonly frequent: readonly CountryOption[];
  readonly others: readonly CountryOption[];
}

/** Picture types of the application (requirement 049): translated; own types are shown as entered. */
export const BUILT_IN_PICTURE_TYPES = [
  'EXTERIOR',
  'INTERIOR',
  'FLOOR_PLAN',
  'CONDITION',
  'DAMAGE',
  'FITTINGS',
  'METER',
  'OTHER',
] as const;

/** Defaults of the backend, used until the lists are loaded (and in tests without backend). */
const DEFAULTS: Record<SelectionListName, readonly string[]> = {
  SALUTATION: ['MR', 'MS', 'DIVERSE', 'NONE'],
  ACADEMIC_TITLE: ['Dr.', 'Prof.', 'Prof. Dr.', 'Dipl.-Ing.'],
  COUNTRY: ['DE', 'AT', 'CH'],
  TRADE: [
    'Sanitär/Heizung',
    'Elektro',
    'Dachdecker',
    'Maler',
    'Schlüsseldienst',
    'Garten',
    'Reinigung',
    'Hausmeister',
    'Schornsteinfeger',
    'Messdienst',
    'Aufzug',
    'Winterdienst',
    'Sonstiges',
  ],
  PICTURE_TYPE: [...BUILT_IN_PICTURE_TYPES],
  DISPATCH_TAG: [
    'Information',
    'Abrechnung',
    'Vertrag',
    'Hausordnung',
    'Einladung',
    'Wartung',
    'Sonstiges',
  ],
};

/**
 * Selection lists of the contact form (decision 130): salutations, academic titles and the frequent countries, as
 * set in the settings. Loaded once per session; `reload()` after a change.
 */
@Injectable({ providedIn: 'root' })
export class SelectionLists {
  private readonly api = inject(Api);
  private readonly transloco = inject(TranslocoService);
  private readonly language = toSignal(this.transloco.langChanges$, {
    initialValue: this.transloco.getActiveLang(),
  });

  private readonly source = resource({ loader: () => this.api.invoke(listSelectionLists) });

  /** The lists as loaded; missing ones (not loaded yet) with the defaults and without version. */
  readonly lists = computed<readonly SelectionListResponse[]>(() => {
    const loaded = this.source.hasValue() ? (this.source.value()?.lists ?? []) : [];
    return (Object.keys(DEFAULTS) as SelectionListName[]).map(
      (list) => loaded.find((l) => l.list === list) ?? { list, entries: [...DEFAULTS[list]] },
    );
  });

  /** All ISO 3166-1 alpha-2 codes known to the backend; the frequent ones until loaded. */
  readonly countryCodes = computed<readonly string[]>(() => {
    const codes = this.source.hasValue() ? this.source.value()?.countryCodes : undefined;
    return codes?.length ? codes : DEFAULTS.COUNTRY;
  });

  readonly loading = this.source.isLoading;

  entries(list: SelectionListName): readonly string[] {
    return this.lists().find((l) => l.list === list)?.entries ?? DEFAULTS[list];
  }

  /** The entries of a list plus the current value of a field if it is not among them (older data stays). */
  optionsWith(list: SelectionListName, current: string | null | undefined): readonly string[] {
    const entries = this.entries(list);
    return current && !entries.includes(current) ? [...entries, current] : entries;
  }

  /** Name of a country in the UI language, e.g. "Germany" / "Deutschland"; the code if unknown. */
  countryName(code: string): string {
    try {
      return new Intl.DisplayNames([this.language()], { type: 'region' }).of(code) ?? code;
    } catch {
      return code;
    }
  }

  /** Options of a country field; the current value is kept even if it is not a known code. */
  countryOptions(current: string | null | undefined): CountryOptions {
    const frequentCodes = this.entries('COUNTRY');
    const collator = new Intl.Collator(this.language());
    const others = new Set(this.countryCodes().filter((code) => !frequentCodes.includes(code)));
    if (current && !frequentCodes.includes(current)) {
      others.add(current);
    }
    const option = (code: string): CountryOption => ({ code, name: this.countryName(code) });
    return {
      frequent: frequentCodes.map(option),
      others: [...others].map(option).sort((a, b) => collator.compare(a.name, b.name)),
    };
  }

  reload(): void {
    this.source.reload();
  }

  /** Takes over a list just saved (with its new version), so the next save needs no reload. */
  applied(saved: SelectionListResponse): void {
    this.source.update((value) =>
      value
        ? { ...value, lists: [...value.lists.filter((l) => l.list !== saved.list), saved] }
        : value,
    );
  }
}
