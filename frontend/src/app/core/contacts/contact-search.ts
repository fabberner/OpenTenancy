import { Signal, inject, resource } from '@angular/core';
import { ValidatorFn } from '@angular/forms';

import { Api } from '../../api/api';
import type { ListContacts$Params } from '../../api/fn/contacts/list-contacts';
import { listContacts } from '../../api/fn/contacts/list-contacts';

/** A contact chosen from the suggestions. */
export interface ContactOption {
  readonly id: number;
  readonly displayName: string;
  /** Trades of a service provider (requirement 174); only in suggestions. */
  readonly trades?: readonly string[];
}

const SEARCH_DELAY_MS = 250;
const SEARCH_RESULTS = 10;

/** The contact must be chosen from the suggestions, typed text alone is not enough. */
export const selectedContact: ValidatorFn = (control) =>
  control.value && typeof control.value !== 'object' ? { selectContact: true } : null;

/** Display function for `mat-autocomplete`. */
export const contactName = (contact: ContactOption | string | null): string =>
  typeof contact === 'object' && contact ? contact.displayName : (contact ?? '');

/**
 * Contact suggestions for an autocomplete input whose value is the typed text or the chosen
 * contact, optionally only of some contact types. Must be created in an injection context.
 */
export function contactSuggestions(
  input: Signal<ContactOption | string | null>,
  types?: ListContacts$Params['types'],
  trade?: Signal<string>,
): () => readonly ContactOption[] {
  const api = inject(Api);
  const contacts = resource({
    params: () => {
      const value = input();
      const chosenTrade = trade?.() ?? '';
      return typeof value === 'string' || value === null
        ? { q: (value ?? '').trim(), trade: chosenTrade }
        : undefined;
    },
    loader: async ({ params, abortSignal }) => {
      await delay(SEARCH_DELAY_MS, abortSignal);
      const page = await api.invoke(listContacts, {
        ...(params.q ? { q: params.q } : {}),
        ...(types ? { types } : {}),
        // Requirement 174: service providers of one trade.
        ...(params.trade ? { trade: params.trade } : {}),
        size: SEARCH_RESULTS,
        sort: 'name',
      });
      return page.items.map(({ id, displayName, trades }) => ({ id, displayName, trades }));
    },
  });
  return () => (contacts.hasValue() ? contacts.value() : []);
}

/** Waits before searching, so typing does not send a request per key; aborted by the next key. */
function delay(ms: number, abortSignal: AbortSignal): Promise<void> {
  return new Promise((resolve, reject) => {
    const timer = setTimeout(resolve, ms);
    abortSignal.addEventListener(
      'abort',
      () => {
        clearTimeout(timer);
        reject(abortSignal.reason);
      },
      { once: true },
    );
  });
}
