import { AfterViewInit, DestroyRef, Directive, ElementRef, inject, input } from '@angular/core';

/**
 * The main lists as cards on phones (requirement 118, decision 347): `<table mat-table otPhoneCards="name"
 * [phoneHidden]="['size']">`. Plain tables (requirement 196) name their columns with `data-column` on the header
 * cells. Below 600 px the global styles (`.ot-phone-cards` in styles.scss) show each row as a
 * card with the title column on top and the other cells as "label value" lines; wider screens keep the table. The
 * directive copies each column's header text into its cells (`data-label`), marks the title column and the columns
 * left out on phones. It follows the rows Material renders (paging, sorting, filters).
 */
@Directive({
  selector: 'table[otPhoneCards]',
  host: { class: 'ot-phone-cards' },
})
export class PhoneCards implements AfterViewInit {
  /** The column whose cell is the title of the card. */
  readonly otPhoneCards = input.required<string>();
  /** Columns that phones leave out, so a card keeps two or three facts. */
  readonly phoneHidden = input<readonly string[]>([]);

  private readonly table = inject<ElementRef<HTMLTableElement>>(ElementRef).nativeElement;
  private readonly destroyRef = inject(DestroyRef);

  ngAfterViewInit(): void {
    this.mark();
    // Only rows and texts are watched, not attributes: marking the cells does not trigger itself.
    const observer = new MutationObserver(() => this.mark());
    observer.observe(this.table, { childList: true, subtree: true, characterData: true });
    this.destroyRef.onDestroy(() => observer.disconnect());
  }

  /** Labels, title and hidden columns for the cells of all rows. */
  mark(): void {
    markPhoneCards(this.table, this.otPhoneCards(), this.phoneHidden());
  }
}

/**
 * The column of a cell: a Material cell names it in its class `mat-column-<name>`; a plain table (requirement 196)
 * in the attribute `data-column` of the header cell at the same position, or of the cell itself.
 */
function columnOf(cell: Element, headers: readonly (string | null)[] = []): string | null {
  for (const name of Array.from(cell.classList)) {
    if (name.startsWith('mat-column-')) {
      return name.slice('mat-column-'.length);
    }
  }
  const own = cell.getAttribute('data-column');
  if (own !== null) {
    return own;
  }
  const row = cell.parentElement;
  if (!row || cell.tagName !== 'TD' || row.children.length !== headers.length) {
    return null;
  }
  return headers[Array.from(row.children).indexOf(cell)] ?? null;
}

export function markPhoneCards(
  table: HTMLTableElement,
  title: string,
  hidden: readonly string[],
): void {
  const labels = new Map<string, string>();
  // The columns of a plain table by position, from its header row.
  const headerRow = table.querySelector('thead tr');
  const headers = headerRow
    ? Array.from(headerRow.children).map((th) => th.getAttribute('data-column'))
    : [];
  for (const header of Array.from(table.querySelectorAll('th'))) {
    const column = columnOf(header);
    if (column) {
      labels.set(column, header.textContent?.trim() ?? '');
    }
  }
  // Explicit roles: browsers drop the table semantics of rows and cells shown as blocks (screen readers).
  table.setAttribute('role', 'table');
  for (const row of Array.from(table.querySelectorAll('tr'))) {
    if (row.getAttribute('role') !== 'row') {
      row.setAttribute('role', 'row');
    }
  }
  for (const cell of Array.from(table.querySelectorAll('td'))) {
    if (cell.getAttribute('role') !== 'cell') {
      cell.setAttribute('role', 'cell');
    }
    const column = columnOf(cell, headers);
    if (!column) {
      continue;
    }
    const label = column === title ? '' : (labels.get(column) ?? '');
    if (cell.dataset['label'] !== label) {
      cell.dataset['label'] = label;
    }
    cell.classList.toggle('ot-card-title', column === title);
    cell.classList.toggle('ot-card-hidden', hidden.includes(column));
  }
}
