import { Signal, computed, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { map } from 'rxjs';

/**
 * The open tab of a detail page, kept in the URL as `?tab=<name>` (requirement 044), so that reloading, links (e.g.
 * from the dunning list to the lease account) and "back" open the same tab. Unknown names open the first tab.
 * Must be created in an injection context.
 */
export class TabState {
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  private readonly requested = toSignal(
    this.route.queryParamMap.pipe(map((params) => params.get('tab'))),
    {
      initialValue: this.route.snapshot.queryParamMap.get('tab'),
    },
  );

  /** Name of the open tab; the first visible tab if none or an unknown one is requested. */
  readonly current = computed(() => {
    const names = this.names();
    const requested = this.requested();
    return requested && names.includes(requested) ? requested : (names[0] ?? '');
  });

  /** Index of the open tab among the visible tabs, for `mat-tab-group [selectedIndex]`. */
  readonly index = computed(() => Math.max(0, this.names().indexOf(this.current())));

  /** @param names the visible tabs in their order (tabs hidden by permission or status are left out) */
  constructor(readonly names: Signal<readonly string[]>) {}

  /** Opens a tab by index (from `selectedIndexChange`); the first tab has no parameter. */
  select(index: number): void {
    const name = this.names()[index];
    if (!name || name === this.current()) {
      return;
    }
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams: { tab: index === 0 ? null : name },
      queryParamsHandling: 'merge',
      replaceUrl: true,
    });
  }

  /** Opens a tab by name (from the tab groups of requirement 123); unknown or hidden names are ignored. */
  selectName(name: string): void {
    const index = this.names().indexOf(name);
    if (index >= 0) {
      this.select(index);
    }
  }
}
