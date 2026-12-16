import { Signal, computed } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { TranslocoService } from '@jsverse/transloco';
import { filter } from 'rxjs';

import { FilterOption } from './list-toolbar';

/**
 * Options of a filter chip from codes and their translation keys (`prefix + code`), updated when the language
 * changes or its translations are loaded. Must be called in an injection context.
 */
export function translatedOptions(
  transloco: TranslocoService,
  values: readonly string[] | (() => readonly string[]),
  prefix: string,
): Signal<readonly FilterOption[]> {
  const codes = typeof values === 'function' ? values : () => values;
  const language = toSignal(transloco.langChanges$, { initialValue: transloco.getActiveLang() });
  const loaded = toSignal(
    transloco.events$.pipe(filter((event) => event.type === 'translationLoadSuccess')),
    { initialValue: null },
  );
  return computed(() => {
    language();
    loaded();
    return codes().map((value) => ({ value, label: transloco.translate(prefix + value) }));
  });
}

/** A filter value as numeric ID for the API, or undefined. */
export function optionalId(value: string | undefined): number | undefined {
  return value && /^\d+$/.test(value) ? Number(value) : undefined;
}
