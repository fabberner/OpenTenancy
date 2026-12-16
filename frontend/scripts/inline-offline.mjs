// The self-contained site inspection page of the iOS app (requirement 223, gap L35, ADR-053). After
// `ng build --configuration production,offline` (dist/offline/browser) this writes site-inspection-offline.html into
// the application (dist/opentenancy/browser): scripts, styles, fonts and the translations the page needs inlined, so it
// loads nothing from the network. The iOS app keeps a copy per installation and shows it when the installation cannot
// be reached.
//
//   node scripts/inline-offline.mjs
import { createHash } from 'node:crypto';
import { existsSync, readFileSync, writeFileSync } from 'node:fs';
import { dirname, extname, join, posix } from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';

/** The parts of the translations the page uses (site inspection, "No connection", common texts, priorities). */
export const TEXT_SECTIONS = ['offline', 'siteInspections', 'common', 'help', 'tickets'];

const TYPES = {
  '.woff2': 'font/woff2',
  '.woff': 'font/woff',
  '.ttf': 'font/ttf',
  '.otf': 'font/otf',
  '.svg': 'image/svg+xml',
  '.png': 'image/png',
};

/** The sections of a translation file the page needs. */
export function pickTexts(translation) {
  return Object.fromEntries(
    TEXT_SECTIONS.filter((key) => key in translation).map((key) => [key, translation[key]]),
  );
}

/** Text that may stand inside a <script> element: no end tag, no comment start. */
function scriptSafe(text) {
  return text.replace(/<\/(script)/gi, '<\\/$1').replace(/<!--/g, '<\\!--');
}

const sha256 = (text) => `'sha256-${createHash('sha256').update(text, 'utf8').digest('base64')}'`;

/** The files a stylesheet refers to (fonts), as data: addresses. */
function inlineUrls(css, cssPath, read) {
  return css.replace(/url\(\s*(["']?)([^"')]+)\1\s*\)/g, (match, _quote, url) => {
    if (/^(data:|#)/.test(url)) {
      return match;
    }
    if (/^[a-z]+:/i.test(url) || url.startsWith('//')) {
      throw new Error(`The offline page must not load ${url}`);
    }
    const file = posix.normalize(posix.join(posix.dirname(cssPath), url.split(/[?#]/)[0]));
    const type = TYPES[extname(file).toLowerCase()];
    if (!type) {
      throw new Error(`Unknown type of ${file}`);
    }
    return `url("data:${type};base64,${read(file).toString('base64')}")`;
  });
}

/**
 * The built page with everything inlined. `read(path)` gives a file of the build output; `texts` the translations per
 * language. A Content-Security-Policy allows only the inlined scripts (by their hashes).
 */
export function inlineOffline(html, read, texts) {
  const scripts = [`globalThis.otOfflineTexts = ${scriptSafe(JSON.stringify(texts))};`];
  let page = html
    .replace(/<link rel="modulepreload"[^>]*>/g, () => {
      throw new Error('The offline page must not have lazy chunks');
    })
    .replace(/<link rel="stylesheet" href="([^"]+)"[^>]*>/g, (_, href) => {
      const css = inlineUrls(read(href).toString('utf8'), href, read);
      return `<style>${css.replace(/<\/(style)/gi, '<\\/$1')}</style>`;
    })
    .replace(/<script src="([^"]+)" type="module"><\/script>/g, (_, src) => {
      const code = scriptSafe(read(src).toString('utf8'));
      scripts.push(code);
      return `<script type="module">${code}</script>`;
    });
  const csp = [
    "default-src 'none'",
    `script-src ${scripts.map(sha256).join(' ')}`,
    "style-src 'unsafe-inline'",
    'font-src data:',
    "img-src 'self' data: blob:",
    "connect-src 'self'",
    "base-uri 'self'",
    "form-action 'none'",
  ].join('; ');
  page = page.replace(
    /<meta charset="utf-8"\s*\/?>/,
    (meta) =>
      `${meta}\n    <meta http-equiv="Content-Security-Policy" content="${csp}" />` +
      `\n    <script>${scripts[0]}</script>`,
  );
  const local = /\s(?:src|href)="(?!data:|#)[^"]*"/g;
  const leftover = [...page.matchAll(local)]
    .map((m) => m[0].trim())
    .filter((a) => a !== 'href="/"');
  if (leftover.length > 0) {
    throw new Error(`The offline page still refers to files: ${leftover.join(', ')}`);
  }
  if (/\bimport\(/.test(page)) {
    throw new Error('The offline page must not import modules lazily');
  }
  return page;
}

if (import.meta.url === pathToFileURL(process.argv[1] ?? '').href) {
  const root = join(dirname(fileURLToPath(import.meta.url)), '..');
  const built = join(root, 'dist', 'offline', 'browser');
  const target = join(root, 'dist', 'opentenancy', 'browser');
  if (!existsSync(target)) {
    throw new Error(`Build the application first (${target} is missing)`);
  }
  const texts = Object.fromEntries(
    ['de', 'en'].map((lang) => [
      lang,
      pickTexts(JSON.parse(readFileSync(join(root, 'public', 'i18n', `${lang}.json`), 'utf8'))),
    ]),
  );
  const page = inlineOffline(
    readFileSync(join(built, 'offline.html'), 'utf8'),
    (path) => readFileSync(join(built, path)),
    texts,
  );
  writeFileSync(join(target, 'site-inspection-offline.html'), page);
  console.log(`site-inspection-offline.html: ${(page.length / 1024 / 1024).toFixed(1)} MB`);
}
