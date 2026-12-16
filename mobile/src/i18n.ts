/** Texts of the app's start page in the language of the device (German or English, decision 314: one name). */
export type Language = 'de' | 'en';

export const TEXTS = {
  de: {
    title: 'Installation wählen',
    intro:
      'Öffnen Sie Ihre Installation von OpenTenancy. Die Adresse erfahren Sie von Ihrer Verwaltung oder der Person, die sie eingerichtet hat.',
    address: 'Adresse',
    addressHint: 'z. B. https://verwaltung.example.com',
    name: 'Name (optional)',
    add: 'Hinzufügen',
    scan: 'QR-Code scannen',
    open: 'Öffnen',
    remove: 'Entfernen',
    removeLabel: '{name} entfernen',
    empty: 'Noch keine Installation gespeichert.',
    checking: 'Prüfe die Adresse …',
    unreachable: 'Unter dieser Adresse antwortet keine Installation von OpenTenancy.',
    untrusted:
      'Die Installation antwortet nicht. Läuft sie in Ihrem lokalen Netz mit eigenem Zertifikat, richten Sie dieses Gerät zuerst ein: Öffnen Sie {url}/device-setup im Browser des Telefons.',
    invalid: 'Bitte eine Adresse mit http:// oder https:// eingeben.',
    noCode: 'Der QR-Code enthält keine Adresse einer Installation.',
    lastUsed: 'Zuletzt verwendet',
    cancel: 'Abbrechen',
    version: 'Version {version}',
    back: 'Zurück zu dieser Liste: auf der ersten Seite einer Installation die Zurück-Taste (Android) oder vom linken Rand wischen (iPhone, iPad).',
  },
  en: {
    title: 'Choose an installation',
    intro:
      'Open your installation of OpenTenancy. Your management or the person who set it up tells you its address.',
    address: 'Address',
    addressHint: 'e.g. https://management.example.com',
    name: 'Name (optional)',
    add: 'Add',
    scan: 'Scan QR code',
    open: 'Open',
    remove: 'Remove',
    removeLabel: 'Remove {name}',
    empty: 'No installation saved yet.',
    checking: 'Checking the address …',
    unreachable: 'No OpenTenancy installation answers at this address.',
    untrusted:
      'The installation does not answer. If it runs in your local network with a certificate of its own, set up this device first: open {url}/device-setup in the phone’s browser.',
    invalid: 'Please enter an address starting with http:// or https://.',
    noCode: 'The QR code holds no address of an installation.',
    lastUsed: 'Last used',
    cancel: 'Cancel',
    version: 'Version {version}',
    back: 'Back to this list: on the first page of an installation, the back button (Android) or a swipe from the left edge (iPhone, iPad).',
  },
} as const;

export type TextKey = keyof (typeof TEXTS)['en'];

export function languageOf(locale: string | undefined): Language {
  return locale?.toLowerCase().startsWith('de') ? 'de' : 'en';
}

export function text(
  language: Language,
  key: TextKey,
  values: Readonly<Record<string, string>> = {},
): string {
  return TEXTS[language][key].replace(/\{(\w+)\}/g, (_, name: string) => values[name] ?? '');
}
