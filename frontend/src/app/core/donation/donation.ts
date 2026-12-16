import { ChangeDetectionStrategy, Component, InjectionToken, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { TranslocoDirective } from '@jsverse/transloco';

import { Notice } from '../layout/notice';

/**
 * The PayPal donation page of the project (requirement 205, decision 582). `null` hides every request and link: the
 * PayPal account does not accept donations yet. With the link, the texts of the help come back too (requirement 205).
 */
export const DONATION_URL = new InjectionToken<string | null>('DONATION_URL', {
  providedIn: 'root',
  factory: () => null,
});

/** How long a hidden request stays hidden in this browser: half a year. */
export const DONATION_HIDE_MS = 182 * 24 * 60 * 60 * 1000;

const HIDDEN_UNTIL_KEY = 'ot.donation.hiddenUntil';

/**
 * The apps for Android and iOS add "OpenTenancyApp" to their user agent (mobile/capacitor.config.ts). The stores
 * allow links to donations for the developer only within narrow limits, so the apps never show them (decision 582).
 */
export function inMobileApp(userAgent: string): boolean {
  return /\bOpenTenancyApp\b/.test(userAgent);
}

/** Whether the donation link may be shown in this window: there is a donation page, and it is not one of the apps. */
export function donationsAllowed(
  url: string | null,
  userAgent: string = globalThis.navigator?.userAgent ?? '',
): boolean {
  return url !== null && !inMobileApp(userAgent);
}

function hiddenUntil(storage: Storage | undefined): number {
  try {
    return Number(storage?.getItem(HIDDEN_UNTIL_KEY) ?? 0) || 0;
  } catch {
    return 0;
  }
}

/**
 * The request on the dashboard of administrators and managers and on the start page of owners in the portal: a
 * short text, "Donate with PayPal" and "Hide"; hidden, it comes back after half a year.
 */
@Component({
  selector: 'ot-donation-notice',
  imports: [MatButtonModule, Notice, TranslocoDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (visible()) {
      <ot-notice
        tone="info"
        icon="volunteer_activism"
        *transloco="let t; read: 'donation'"
        data-testid="donation-notice"
      >
        <p class="text">{{ t('text') }}</p>
        <div class="actions">
          <a
            matButton="tonal"
            [href]="url"
            target="_blank"
            rel="noopener noreferrer"
            data-testid="donation-link"
            >{{ t('donate') }}</a
          >
          <button matButton type="button" (click)="hide()" data-testid="donation-hide">
            {{ t('hide') }}
          </button>
        </div>
      </ot-notice>
    }
  `,
  styles: `
    .text {
      margin: 0 0 var(--ot-space-2);
    }
    .actions {
      display: flex;
      flex-wrap: wrap;
      gap: var(--ot-space-2);
    }
  `,
})
export class DonationNotice {
  protected readonly url = inject(DONATION_URL);
  private readonly storage = DonationNotice.localStorage();
  protected readonly visible = signal(
    donationsAllowed(this.url) && hiddenUntil(this.storage) <= Date.now(),
  );

  protected hide(): void {
    try {
      this.storage?.setItem(HIDDEN_UNTIL_KEY, String(Date.now() + DONATION_HIDE_MS));
    } catch {
      // Without storage it is hidden until the page is loaded again.
    }
    this.visible.set(false);
  }

  private static localStorage(): Storage | undefined {
    try {
      return globalThis.localStorage;
    } catch {
      return undefined;
    }
  }
}
