import { Directive, DoCheck, ElementRef, Renderer2, inject } from '@angular/core';
import { MatPaginator } from '@angular/material/paginator';

/**
 * Hides the page navigation of a list while all items fit on the first page (decision 559, requirement 189): an empty
 * list no longer shows "Items per page … 0 of 0". Applies to every `mat-paginator` of a component that imports it.
 * The navigation stays visible on a later page, so the user can always go back.
 */
// The element selector is intended: every paginator of an importing component follows the rule without extra markup.
// eslint-disable-next-line @angular-eslint/directive-selector
@Directive({ selector: 'mat-paginator' })
export class PaginatorVisibility implements DoCheck {
  private readonly paginator = inject(MatPaginator);
  private readonly element = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly renderer = inject(Renderer2);
  private hidden: boolean | undefined;

  ngDoCheck(): void {
    const p = this.paginator;
    const smallest = p.pageSizeOptions.length > 0 ? Math.min(...p.pageSizeOptions) : p.pageSize;
    const hidden = p.pageIndex === 0 && p.length <= smallest;
    if (hidden !== this.hidden) {
      this.hidden = hidden;
      if (hidden) {
        this.renderer.setStyle(this.element.nativeElement, 'display', 'none');
      } else {
        this.renderer.removeStyle(this.element.nativeElement, 'display');
      }
    }
  }
}
