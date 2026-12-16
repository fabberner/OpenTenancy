import { Directive, ElementRef, inject } from '@angular/core';
import { MatTooltip } from '@angular/material/tooltip';

/**
 * Shows the full text of an element as tooltip, but only while the text is cut (requirement 221, decision 330): by
 * `text-overflow: ellipsis` (`scrollWidth > clientWidth`) or by a line clamp (`scrollHeight > clientHeight`). It is
 * checked when the pointer enters or the focus arrives, so a wider window shows no tooltip. Touch screens have no
 * hover: a tap shows it, unless the text sits in a button or link, whose own action goes first.
 *
 * ```html
 * <span class="subject" otTruncated>{{ item.subject }}</span>
 * ```
 */
@Directive({
  selector: '[otTruncated]',
  hostDirectives: [MatTooltip],
  host: {
    '(mouseenter)': 'reveal()',
    '(focusin)': 'reveal($event)',
    '(pointerdown)': 'pointer = $event.pointerType',
    '(click)': 'tap()',
  },
})
export class Truncated {
  private readonly element = inject<ElementRef<HTMLElement>>(ElementRef).nativeElement;
  private readonly tooltip = inject(MatTooltip);
  protected pointer = '';

  /** Whether the text does not fit its element. */
  isCut(): boolean {
    const e = this.element;
    return e.scrollWidth > e.clientWidth || e.scrollHeight > e.clientHeight;
  }

  /** Sets the full text as tooltip while it is cut, none otherwise. */
  check(): void {
    this.tooltip.message = this.isCut() ? textOf(this.element).replace(/\s+/g, ' ').trim() : '';
  }

  /**
   * Checks and shows the tooltip at once: the tooltip only listens to the pointer once it has a message, which is set
   * here during the very event that should show it. Focus shows it only from the keyboard.
   */
  protected reveal(event?: FocusEvent): void {
    this.check();
    if (this.tooltip.message && (!event || focusVisible(event.target))) {
      this.tooltip.show();
    }
  }

  protected tap(): void {
    if (
      this.pointer !== 'touch' ||
      this.element.closest('button, a, [role="button"], [role="option"]')
    ) {
      return;
    }
    this.check();
    if (this.tooltip.message) {
      this.tooltip.toggle();
    }
  }
}

function focusVisible(target: EventTarget | null): boolean {
  try {
    return target instanceof Element && target.matches(':focus-visible');
  } catch {
    return false;
  }
}

/** The visible text of an element without icons (their ligature names are no text). */
function textOf(node: Node): string {
  if (node.nodeType === Node.TEXT_NODE) {
    return node.textContent ?? '';
  }
  if (
    node instanceof Element &&
    (node.tagName === 'MAT-ICON' || node.getAttribute('aria-hidden') === 'true')
  ) {
    return '';
  }
  return Array.from(node.childNodes, textOf).join('');
}
