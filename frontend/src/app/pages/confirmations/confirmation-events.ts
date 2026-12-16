import { Injectable, signal } from '@angular/core';

/** Tells the confirmation sections of a page that a request was sent from elsewhere (handover, mandate, increase). */
@Injectable({ providedIn: 'root' })
export class ConfirmationEvents {
  private readonly count = signal(0);
  readonly changed = this.count.asReadonly();

  sent(): void {
    this.count.update((n) => n + 1);
  }
}
