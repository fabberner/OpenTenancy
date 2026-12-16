import { BreakpointObserver } from '@angular/cdk/layout';
import { ChangeDetectionStrategy, Component, inject, input } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { map } from 'rxjs';

import type { SearchDialogData } from './search-dialog';
import { PHONE_QUERY } from '../../core/layout/breakpoints';

const NARROW = PHONE_QUERY;

/**
 * The search field of the header (requirement 141): a field with "/" on wide screens, a magnifier on phones (decision
 * 507: a short field left too little room for the title); both open the search panel. "/" opens it from
 * anywhere except while typing in a field or with a dialog open.
 */
@Component({
  selector: 'ot-search-field',
  imports: [MatButtonModule, MatIconModule, MatTooltipModule, TranslocoDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '(document:keydown)': 'shortcut($event)' },
  template: `
    <ng-container *transloco="let t">
      @if (narrow()) {
        <button
          matIconButton
          type="button"
          data-testid="search-open"
          aria-haspopup="dialog"
          [attr.aria-label]="t('search.open')"
          [matTooltip]="t('search.open')"
          (click)="void open()"
        >
          <mat-icon>search</mat-icon>
        </button>
      } @else {
        <button
          type="button"
          class="search-field"
          data-testid="search-open"
          aria-haspopup="dialog"
          [attr.aria-keyshortcuts]="'/'"
          (click)="void open()"
        >
          <mat-icon aria-hidden="true">search</mat-icon>
          <span class="placeholder">{{
            t(portal() ? 'search.portalPlaceholder' : 'search.placeholder')
          }}</span>
          <kbd aria-hidden="true">/</kbd>
        </button>
      }
    </ng-container>
  `,
  styles: `
    @use 'breakpoints' as bp;
    :host {
      display: flex;
      flex: 1 1 auto;
      justify-content: center;
      min-width: 0;
    }
    @include bp.phone {
      :host {
        justify-content: flex-end;
      }
    }
    .search-field {
      display: flex;
      align-items: center;
      gap: var(--ot-space-2);
      width: min(100%, 32rem);
      height: 40px;
      padding: 0 var(--ot-space-3);
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: 20px;
      background: var(--mat-sys-surface-container-high);
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-medium);
      cursor: text;
    }
    .search-field:hover {
      border-color: var(--mat-sys-outline);
    }
    .search-field:focus-visible {
      outline: 2px solid var(--mat-sys-primary);
      outline-offset: 2px;
    }
    .placeholder {
      flex: 1;
      text-align: left;
      overflow: hidden;
      text-overflow: ellipsis;
      white-space: nowrap;
    }
    kbd {
      min-width: 1.25rem;
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: 4px;
      font: var(--mat-sys-label-small);
      line-height: 1.25rem;
      text-align: center;
    }
  `,
})
export class SearchField {
  /** The portal search over the own records (decision 377). */
  readonly portal = input(false);

  private readonly dialog = inject(MatDialog);
  private readonly transloco = inject(TranslocoService);
  protected readonly narrow = toSignal(
    inject(BreakpointObserver)
      .observe(NARROW)
      .pipe(map((state) => state.matches)),
    { initialValue: false },
  );

  private opening = false;

  /** The panel is loaded on first use: it brings the ticket and letter dialogs of its actions along. */
  async open(): Promise<void> {
    if (this.opening || this.dialog.openDialogs.some((d) => d.id.startsWith('ot-search'))) {
      return;
    }
    this.opening = true;
    const { SearchDialog } = await import('./search-dialog').finally(() => (this.opening = false));
    const full = this.narrow();
    this.dialog.open<unknown, SearchDialogData>(SearchDialog, {
      id: 'ot-search-' + Date.now(),
      data: { portal: this.portal() },
      width: full ? '100vw' : '42rem',
      maxWidth: full ? '100vw' : '95vw',
      ...(full ? { height: '100dvh', maxHeight: '100dvh' } : { position: { top: '72px' } }),
      panelClass: full ? ['ot-search-panel', 'ot-search-full'] : ['ot-search-panel'],
      autoFocus: 'input[type=search]',
      ariaLabel: this.transloco.translate('search.title'),
    });
  }

  protected shortcut(event: KeyboardEvent): void {
    if (event.key !== '/' || event.ctrlKey || event.metaKey || event.altKey) {
      return;
    }
    const target = event.target as HTMLElement | null;
    if (target?.closest('input, textarea, select, [contenteditable="true"]')) {
      return;
    }
    if (this.dialog.openDialogs.length > 0) {
      return;
    }
    event.preventDefault();
    void this.open();
  }
}
