// Web manifests of the installable web app (requirement 117): staff and portal, English and German. The labels of
// the shortcuts come from the translation files, the colors from docs/brand (requirement 104). Run directly
// (`node scripts/web-manifests.mjs`) or through scripts/brand-assets.mjs; frontend/src/app/core/pwa/web-manifest.ts
// picks the file for the reader.
import { readFileSync, writeFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';

const root = fileURLToPath(new URL('..', import.meta.url));

export const MANIFEST_COLORS = { primary: '#2f4db3', surface: '#f9f9ff' };

const icons = [
  { src: 'favicon.svg', sizes: 'any', type: 'image/svg+xml' },
  { src: 'icons/icon-192.png', sizes: '192x192', type: 'image/png' },
  { src: 'icons/icon-512.png', sizes: '512x512', type: 'image/png' },
  { src: 'icons/icon-maskable-512.png', sizes: '512x512', type: 'image/png', purpose: 'maskable' },
];
const shortcutIcons = [{ src: 'icons/icon-192.png', sizes: '192x192', type: 'image/png' }];

function manifest(kind, language, t, colors) {
  const shortcuts =
    kind === 'portal'
      ? [
          { name: t.portal.nav.requests, url: 'portal/requests' },
          { name: t.portal.report.title, url: 'portal/tickets/new' },
        ]
      : [
          { name: t.nav.tasks, url: 'tasks' },
          { name: t.nav.tickets, url: 'tickets' },
        ];
  return {
    // One id for all manifests: an installation is one app on the device, whoever installed it.
    id: '/',
    name: 'OpenTenancy',
    short_name: 'OpenTenancy',
    description: t.app.subtitle,
    lang: language,
    start_url: kind === 'portal' ? 'portal' : '.',
    scope: '/',
    display: 'standalone',
    background_color: colors.surface,
    theme_color: colors.primary,
    icons,
    shortcuts: shortcuts.map((shortcut) => ({ ...shortcut, icons: shortcutIcons })),
  };
}

/** The manifests as file name (below frontend/public) and content. */
export function webManifests(colors = MANIFEST_COLORS) {
  const files = {};
  for (const language of ['en', 'de']) {
    const t = JSON.parse(readFileSync(`${root}frontend/public/i18n/${language}.json`, 'utf8'));
    for (const kind of ['staff', 'portal']) {
      const name = ['manifest', kind === 'portal' ? 'portal' : null, language === 'en' ? null : language]
        .filter(Boolean)
        .join('.');
      files[`${name}.webmanifest`] = JSON.stringify(manifest(kind, language, t, colors), null, 2) + '\n';
    }
  }
  return files;
}

if (process.argv[1] === fileURLToPath(import.meta.url)) {
  for (const [file, content] of Object.entries(webManifests())) {
    writeFileSync(`${root}frontend/public/${file}`, content);
    console.log(`frontend/public/${file}`);
  }
}
