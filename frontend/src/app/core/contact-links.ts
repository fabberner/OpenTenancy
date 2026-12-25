import { isAppleMobile } from './pwa/install-hint';

/**
 * Links for contact details on phones (requirement 118): call, write, show on the map. They appear only where the
 * detail is shown anyway, so they follow its permission (`PERSONAL_DATA_READ` for personal details).
 */

/** `tel:` with the number as stored (international format, spaces removed). */
export function telLink(number: string): string {
  return 'tel:' + number.replace(/[^\d+]/g, '');
}

/** What tells the device of a browser. */
interface Browser {
  readonly userAgent: string;
  readonly maxTouchPoints: number;
}

function thisBrowser(): Browser {
  return {
    userAgent: globalThis.navigator?.userAgent ?? '',
    maxTouchPoints: globalThis.navigator?.maxTouchPoints ?? 0,
  };
}

/**
 * The map app of the device for an address: Apple Maps on iPhone and iPad, the map app of Android (`geo:`). Other
 * devices get no link, so no address is sent to a map service from the desk.
 */
export function mapLink(address: string, browser: Browser = thisBrowser()): string | null {
  const lines = address.split('\n').map((line) => line.trim());
  const query = encodeURIComponent(lines.filter(Boolean).join(', '));
  if (!query) {
    return null;
  }
  if (isAppleMobile(browser)) {
    return `https://maps.apple.com/?q=${query}`;
  }
  if (/\bAndroid\b/.test(browser.userAgent)) {
    return `geo:0,0?q=${query}`;
  }
  return null;
}
