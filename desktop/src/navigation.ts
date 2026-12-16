import { join } from 'node:path';
import { pathToFileURL } from 'node:url';

import type { Installation } from './installations';

/** Where a navigation or a new window goes. */
export type Target = 'app' | 'window' | 'external' | 'blocked';

/**
 * Only the chosen installation and its login are shown in the app (requirement 099); blob: URLs of it (PDFs opened in
 * a new window) open in an app window; other http(s) addresses open in the system browser, everything else is
 * blocked.
 */
export function classify(url: string, installation: Installation | undefined): Target {
  let parsed: URL;
  try {
    parsed = new URL(url);
  } catch {
    return 'blocked';
  }
  if (parsed.protocol === 'blob:') {
    const inner = parsed.pathname;
    return installation && inner.startsWith(installation.url) ? 'window' : 'blocked';
  }
  if (parsed.protocol === 'mailto:') {
    return 'external';
  }
  if (parsed.protocol !== 'http:' && parsed.protocol !== 'https:') {
    return 'blocked';
  }
  if (
    installation &&
    (parsed.origin === installation.url || parsed.origin === originOf(installation.authority))
  ) {
    return 'app';
  }
  return 'external';
}

function originOf(url: string | undefined): string | undefined {
  if (!url) {
    return undefined;
  }
  try {
    return new URL(url).origin;
  } catch {
    return undefined;
  }
}

/** The pages of the app itself in its folder `static` (start page, start of a local installation, settings). */
const OWN_PAGES = ['start', 'starting', 'backup', 'mail'];

/**
 * Whether a URL is one of the app's own pages in `staticDir` (finding 5.5 of the open-source audit): only they may
 * use the API of the preload script and be navigated to; any other local file may not.
 */
export function isOwnPage(url: string | undefined, staticDir: string): boolean {
  let parsed: URL;
  try {
    parsed = new URL(url ?? '');
  } catch {
    return false;
  }
  if (parsed.protocol !== 'file:') {
    return false;
  }
  parsed.search = '';
  parsed.hash = '';
  return OWN_PAGES.some(
    (page) => pathToFileURL(join(staticDir, `${page}.html`)).href === parsed.href,
  );
}
