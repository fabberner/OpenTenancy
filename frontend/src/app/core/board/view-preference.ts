import { WritableSignal, effect, signal } from '@angular/core';

export type ListView = 'list' | 'board';

/**
 * The view of a page (list or board, requirement 094), remembered in this browser as a convenience; without
 * storage the list is shown. Must be created in an injection context.
 */
export function viewPreference(key: string): WritableSignal<ListView> {
  let stored: string | null = null;
  try {
    stored = localStorage.getItem(key);
  } catch {
    // Storage may be blocked; the list is the default.
  }
  const view = signal<ListView>(stored === 'board' ? 'board' : 'list');
  effect(() => {
    const value = view();
    try {
      localStorage.setItem(key, value);
    } catch {
      // Not remembered, which only costs a click.
    }
  });
  return view;
}
