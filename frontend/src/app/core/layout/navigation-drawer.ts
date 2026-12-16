import { Injectable } from '@angular/core';
import { MatSidenav } from '@angular/material/sidenav';

/**
 * The navigation drawer of the staff shell, for code outside the shell: the tour opens it on phones before a step
 * that points at a menu entry (requirement 052).
 */
@Injectable({ providedIn: 'root' })
export class NavigationDrawer {
  private sidenav: MatSidenav | null = null;

  register(sidenav: MatSidenav | null): void {
    this.sidenav = sidenav;
  }

  /** Whether the drawer lies over the page (phones) rather than beside it. */
  get overlays(): boolean {
    return this.sidenav?.mode === 'over';
  }

  async open(): Promise<void> {
    await this.sidenav?.open();
  }

  async close(): Promise<void> {
    if (this.overlays) {
      await this.sidenav?.close();
    }
  }
}
