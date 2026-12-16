/**
 * Finds an element by test id in a component or in its open menus (requirements 192 and 194): row and header actions
 * can be items of a "⋮" menu, which renders in the overlay. Opens the menus of the component one by one until the
 * element is there; for tests only.
 */
export function findWithMenus(
  root: HTMLElement,
  id: string,
  detectChanges: () => void,
): HTMLElement | null {
  const selector = `[data-testid="${id}"]`;
  const direct =
    root.querySelector<HTMLElement>(selector) ?? document.querySelector<HTMLElement>(selector);
  if (direct) {
    return direct;
  }
  for (const trigger of Array.from(
    root.querySelectorAll<HTMLElement>('button[aria-haspopup="menu"]'),
  )) {
    trigger.click();
    detectChanges();
    const found = document.querySelector<HTMLElement>(selector);
    if (found) {
      return found;
    }
    document.querySelector<HTMLElement>('.cdk-overlay-backdrop')?.click();
    detectChanges();
  }
  return null;
}
