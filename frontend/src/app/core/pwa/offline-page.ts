import { initialLanguage } from '../i18n/languages';

/** The texts of the page, read from the translations (the service worker keeps them on the device). */
export interface OfflineTexts {
  readonly title: string;
  readonly text: string;
  readonly retry: string;
}

/**
 * Only used when even the translations cannot be loaded (a browser without the cached web app); Transloco is not
 * running yet, so the page cannot use it.
 */
const FALLBACK: OfflineTexts = {
  title: 'No connection to your installation',
  text: 'Check the connection of this device and try again.',
  retry: 'Try again',
};

/** The keys `offline.*` of a translation file, or null if they are missing. */
export function offlineTexts(translations: unknown): OfflineTexts | null {
  const offline = (translations as { offline?: Partial<OfflineTexts> } | null)?.offline;
  return typeof offline?.title === 'string' &&
    typeof offline.text === 'string' &&
    typeof offline.retry === 'string'
    ? { title: offline.title, text: offline.text, retry: offline.retry }
    : null;
}

async function loadTexts(fetchFn: typeof fetch): Promise<OfflineTexts> {
  try {
    const response = await fetchFn(`i18n/${initialLanguage()}.json`);
    return (response.ok && offlineTexts(await response.json())) || FALLBACK;
  } catch {
    return FALLBACK;
  }
}

/**
 * The page "No connection to your installation" (requirement 117): drawn without Angular, because the application
 * cannot start without its configuration. "Try again" loads the page again.
 */
export async function showOfflinePage(
  doc: Document = document,
  fetchFn: typeof fetch = (input, init) => fetch(input, init),
  reload: () => void = () => globalThis.location.reload(),
): Promise<void> {
  const texts = await loadTexts(fetchFn);
  doc.documentElement.lang = initialLanguage();
  const main = doc.createElement('main');
  main.className = 'ot-offline';
  main.dataset['testid'] = 'offline-page';
  const icon = doc.createElement('span');
  icon.className = 'material-symbols-outlined ot-offline-icon';
  icon.setAttribute('aria-hidden', 'true');
  icon.textContent = 'cloud_off';
  const title = doc.createElement('h1');
  title.textContent = texts.title;
  const text = doc.createElement('p');
  text.textContent = texts.text;
  const button = doc.createElement('button');
  button.type = 'button';
  button.className = 'ot-offline-retry';
  button.dataset['testid'] = 'offline-retry';
  button.textContent = texts.retry;
  button.addEventListener('click', () => reload());
  main.append(icon, title, text, button);
  doc.body.replaceChildren(main);
  button.focus();
}
