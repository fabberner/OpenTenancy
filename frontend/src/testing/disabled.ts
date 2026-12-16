/**
 * Whether a control is disabled – natively or, with `disabledInteractive` (requirement 221), only marked
 * `aria-disabled` so its tooltip still names the reason.
 */
export function isDisabled(element: Element | null | undefined): boolean {
  if (!element) {
    return false;
  }
  return (
    (element as HTMLButtonElement).disabled === true ||
    element.hasAttribute('disabled') ||
    element.getAttribute('aria-disabled') === 'true'
  );
}
