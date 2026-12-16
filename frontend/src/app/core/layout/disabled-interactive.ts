import { DOCUMENT, inject, provideEnvironmentInitializer } from '@angular/core';

/**
 * Buttons, menu items and checkboxes disabled for a known reason keep `disabledInteractive`, so their tooltip names the
 * reason (requirement 221). Material then only marks them `aria-disabled` and lets clicks through; this guard stops
 * such a click before any handler or form submission sees it.
 */
export const DISABLED_INTERACTIVE = '[aria-disabled="true"]';

/** Stops clicks on elements that are disabled but stay interactive; returns the function that removes the guard. */
export function guardDisabledInteractive(document: Document): () => void {
  const guard = (event: Event) => {
    const target = event.target;
    if (target instanceof Element && target.closest(DISABLED_INTERACTIVE)) {
      event.preventDefault();
      event.stopImmediatePropagation();
    }
  };
  document.addEventListener('click', guard, { capture: true });
  return () => document.removeEventListener('click', guard, { capture: true });
}

const guarded = new WeakSet<Document>();

/** The guard for the whole application (and every unit test), once per document. */
export function provideDisabledInteractiveGuard() {
  return provideEnvironmentInitializer(() => {
    const document = inject(DOCUMENT);
    if (!guarded.has(document)) {
      guarded.add(document);
      guardDisabledInteractive(document);
    }
  });
}
