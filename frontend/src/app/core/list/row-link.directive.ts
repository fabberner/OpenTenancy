import { Directive, ElementRef, inject } from '@angular/core';

/** Elements of a row that keep their own action. */
const INTERACTIVE =
  'a, button, input, select, textarea, label, [role="button"], [role="checkbox"], mat-checkbox, mat-slide-toggle';

/**
 * A table row that opens its record with a click anywhere in the row (requirement 134): the click follows the first
 * link of the row, which stays the real link for the keyboard, screen readers and "open in new tab". Buttons, inputs and
 * links in the row keep their own action; selecting text does not open the record; Ctrl/Cmd/Shift and the middle
 * mouse button open the record in a new tab.
 */
@Directive({
  selector: '[otRowLink]',
  host: {
    class: 'ot-row-link',
    '(click)': 'click($event)',
    '(auxclick)': 'auxClick($event)',
  },
})
export class RowLink {
  private readonly row = inject<ElementRef<HTMLElement>>(ElementRef);

  protected click(event: MouseEvent): void {
    const link = this.target(event);
    if (!link) {
      return;
    }
    if (event.ctrlKey || event.metaKey || event.shiftKey) {
      window.open(link.href, '_blank', 'noopener');
      return;
    }
    link.click();
  }

  protected auxClick(event: MouseEvent): void {
    const link = event.button === 1 ? this.target(event) : null;
    if (link) {
      event.preventDefault();
      window.open(link.href, '_blank', 'noopener');
    }
  }

  /** The link the row opens, or null when the click belongs to something else. */
  private target(event: MouseEvent): HTMLAnchorElement | null {
    const clicked = event.target as HTMLElement | null;
    if (clicked?.closest(INTERACTIVE)) {
      return null;
    }
    if ((globalThis.getSelection?.()?.toString() ?? '') !== '') {
      return null;
    }
    return this.row.nativeElement.querySelector<HTMLAnchorElement>('a[href]');
  }
}
