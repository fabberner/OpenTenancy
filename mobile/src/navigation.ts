import type { Installation } from './installations';

/** Where a navigation goes. */
export type Target = 'app' | 'external' | 'blocked';

/**
 * Only the installations and their logins are shown in the app (requirement 120); other web addresses, `mailto:`,
 * `tel:` and `geo:` (the map link of an address, Android) go to the system, everything else is blocked. Ported from the desktop app (desktop/src/navigation.ts);
 * the Android part applies the same rule natively (NavigationRules.java), with the same cases in its tests.
 */
export function classify(url: string, installations: readonly Installation[]): Target {
  let parsed: URL;
  try {
    parsed = new URL(url);
  } catch {
    return 'blocked';
  }
  if (['mailto:', 'tel:', 'geo:'].includes(parsed.protocol)) {
    return 'external';
  }
  if (parsed.protocol === 'blob:') {
    return installations.some((i) => parsed.pathname.startsWith(i.url)) ? 'app' : 'blocked';
  }
  if (parsed.protocol !== 'http:' && parsed.protocol !== 'https:') {
    return 'blocked';
  }
  return installations.some(
    (i) => parsed.origin === i.url || (i.authority !== undefined && parsed.origin === i.authority),
  )
    ? 'app'
    : 'external';
}
