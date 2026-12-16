import { CapacitorHttp } from '@capacitor/core';
import { Preferences } from '@capacitor/preferences';

import { languageOf, text, type TextKey } from './i18n';
import {
  addInstallation,
  allowedOrigins,
  installationFromCode,
  normalizeUrl,
  parseSettings,
  removeInstallation,
  startList,
  type Settings,
} from './installations';
import { probe } from './probe';
import { scanQrCode } from './qr';

/** Storage keys; the Android part reads ALLOWED_KEY from the same preferences ("CapacitorStorage"). */
const SETTINGS_KEY = 'settings';
const ALLOWED_KEY = 'allowedOrigins';

const language = languageOf(navigator.language);
const t = (key: TextKey, values?: Record<string, string>) => text(language, key, values);

function element<T extends HTMLElement>(id: string): T {
  return document.getElementById(id) as T;
}

async function load(): Promise<Settings> {
  return parseSettings((await Preferences.get({ key: SETTINGS_KEY })).value);
}

async function save(settings: Settings): Promise<void> {
  await Preferences.set({ key: SETTINGS_KEY, value: JSON.stringify(settings) });
  await Preferences.set({ key: ALLOWED_KEY, value: JSON.stringify(allowedOrigins(settings)) });
}

function message(key: TextKey | null, values?: Record<string, string>): void {
  const box = element('message');
  box.textContent = key ? t(key, values) : '';
}

async function render(): Promise<void> {
  const settings = await load();
  const list = element<HTMLUListElement>('installations');
  list.replaceChildren();
  element('empty').hidden = settings.installations.length > 0;
  for (const installation of startList(settings)) {
    const item = document.createElement('li');
    item.className = 'installation';
    item.dataset['testid'] = `installation-${installation.url}`;
    const open = document.createElement('button');
    open.type = 'button';
    open.className = 'open';
    const name = document.createElement('strong');
    name.textContent = installation.name;
    const address = document.createElement('span');
    address.className = 'address';
    address.textContent = installation.url;
    open.append(name, address);
    if (installation.id === settings.lastId) {
      const last = document.createElement('span');
      last.className = 'last';
      last.textContent = t('lastUsed');
      open.append(last);
    }
    open.addEventListener('click', () => void openInstallation(installation.id));
    const remove = document.createElement('button');
    remove.type = 'button';
    remove.className = 'remove';
    remove.textContent = t('remove');
    remove.setAttribute('aria-label', t('removeLabel', { name: installation.name }));
    remove.addEventListener('click', async () => {
      await save(removeInstallation(await load(), installation.id));
      await render();
    });
    item.append(open, remove);
    list.append(item);
  }
}

async function openInstallation(id: string): Promise<void> {
  const settings = await load();
  const installation = settings.installations.find((i) => i.id === id);
  if (!installation) {
    return;
  }
  await save({ ...settings, lastId: id });
  // The native part keeps the installation's pages in the app and opens other sites in the system browser.
  window.location.href = `${installation.url}/`;
}

async function add(address: string, name: string): Promise<void> {
  let url: string;
  try {
    url = normalizeUrl(address);
  } catch {
    message('invalid');
    return;
  }
  message('checking');
  const result = await probe(url, (target) =>
    CapacitorHttp.get({ url: target, headers: { Accept: 'application/json' } }),
  );
  if (!result.ok) {
    message(result.reason === 'unreachable' ? 'untrusted' : 'unreachable', { url });
    return;
  }
  const { settings, installation } = addInstallation(
    await load(),
    url,
    name,
    result.authority,
    () => crypto.randomUUID(),
  );
  await save(settings);
  message(null);
  element<HTMLFormElement>('add-form').reset();
  await render();
  await openInstallation(installation.id);
}

async function scan(): Promise<void> {
  const dialog = element<HTMLDialogElement>('scanner');
  const video = element<HTMLVideoElement>('scanner-video');
  const cancel = new AbortController();
  dialog.addEventListener('close', () => cancel.abort(), { once: true });
  dialog.showModal();
  try {
    const code = await scanQrCode(video, cancel.signal);
    if (code === null) {
      return;
    }
    const url = installationFromCode(code);
    if (url) {
      element<HTMLInputElement>('address').value = url;
      message(null);
    } else {
      message('noCode');
    }
  } catch {
    message('noCode');
  } finally {
    if (dialog.open) {
      dialog.close();
    }
  }
}

function translate(): void {
  document.documentElement.lang = language;
  for (const node of Array.from(document.querySelectorAll<HTMLElement>('[data-text]'))) {
    node.textContent = t(node.dataset['text'] as TextKey);
  }
  for (const node of Array.from(
    document.querySelectorAll<HTMLInputElement>('[data-placeholder]'),
  )) {
    node.placeholder = t(node.dataset['placeholder'] as TextKey);
  }
}

translate();
element<HTMLFormElement>('add-form').addEventListener('submit', (event) => {
  event.preventDefault();
  void add(element<HTMLInputElement>('address').value, element<HTMLInputElement>('name').value);
});
element('scan').addEventListener('click', () => void scan());
// The iOS app tells when an installation does not answer and it has no offline copy of it yet (requirement 223).
window.addEventListener('ot-unreachable', () => message('unreachable'));
element('scanner-cancel').addEventListener('click', () =>
  element<HTMLDialogElement>('scanner').close(),
);
void render();
