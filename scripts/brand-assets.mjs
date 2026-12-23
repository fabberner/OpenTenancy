#!/usr/bin/env node
// Generates every icon file of OpenTenancy from the one icon docs/brand/icon.svg (requirement 104, decision 326):
//   node scripts/brand-assets.mjs        (needs `npm ci` in frontend/ for Playwright and its Chromium, and in the
//                                        website for the font of its link preview)
// `--mobile` writes only the icons of the apps, `--website` only the files of the website
// and the social preview.
// The output is checked in; run it again after changing the icon. PNGs are rendered by Chromium (Playwright, already a
// dev dependency of the frontend), the .ico is assembled here; electron-builder makes .icns and the Windows icon from
// desktop/build/icon.png. The previews are rendered with the font files of the website (no font request).
import { existsSync, mkdirSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { dirname, join } from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';
import { chromium } from '../frontend/node_modules/@playwright/test/index.mjs';
import { DAY, NIGHT, sky, street } from './login-street.mjs';
import { webManifests } from './web-manifests.mjs';

const root = fileURLToPath(new URL('..', import.meta.url));
const path = (file) => join(root, file);

const COLORS = { primary: '#2f4db3', primaryDark: '#afc0ff', favicon: '#5877e0', surface: '#f9f9ff' };

const icon = readFileSync(path('docs/brand/icon.svg'), 'utf8').trim();
// The tile with square corners: for icons the platform rounds or masks itself (Apple touch icon, maskable PWA icon,
// GitHub avatar). The key stays inside the safe zone of maskable icons (a circle of 80 % of the width).
const fullBleed = icon.replace(/rx="14"/, 'rx="0"');
// The logo in the application: on a dark surface the tile is lighter, so it keeps a contrast of 3:1 (WCAG 1.4.11).
const logo = icon.replace('<rect ', `<style>@media (prefers-color-scheme:dark){rect{fill:${COLORS.favicon}}}</style><rect `);
// The browser tab (requirement 131): its own small drawing (docs/brand/icon-small.svg) on a 16 px grid with a bolder
// key and half a pixel of margin, as one flat SVG with a fixed size. The nested <svg> used before was drawn far too
// large by Chrome in the tab (only the top left corner of the tile was visible).
const small = readFileSync(path('docs/brand/icon-small.svg'), 'utf8').trim();
const favicon = small.replace('<rect ', `<style>@media (prefers-color-scheme:dark){rect{fill:${COLORS.favicon}}}</style><rect `);
const faviconPlain = small;
// The macOS app icon leaves a margin around the tile (Apple's icon grid: 824 of 1024 pixels); Windows and Linux use the
// same file.
const appIcon = `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 1024 1024"><svg x="100" y="100" width="824" height="824" viewBox="0 0 64 64">${inner(icon)}</svg></svg>`;

// Requirement 120: Android's adaptive icon draws the key alone on the brand color (the launcher masks the shape;
// 66 of 108 dp are always visible); the legacy icons are the tile, round or square. The splash screen shows the icon
// on the page surface.
const androidForeground = `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 108 108"><svg x="21" y="21" width="66" height="66" viewBox="0 0 64 64">${inner(icon).replace(/<rect[^>]*\/>/, '')}</svg></svg>`;
const roundIcon = icon.replace(/rx="14"/, 'rx="32"');
const splash = (width, height) => {
  const size = Math.round(Math.min(width, height) * 0.3);
  return `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 ${width} ${height}"><rect width="${width}" height="${height}" fill="${COLORS.surface}"/><svg x="${(width - size) / 2}" y="${(height - size) / 2}" width="${size}" height="${size}" viewBox="0 0 64 64">${inner(icon)}</svg></svg>`;
};
const ANDROID_DENSITIES = { mdpi: 1, hdpi: 1.5, xhdpi: 2, xxhdpi: 3, xxxhdpi: 4 };
const ANDROID_SPLASHES = {
  drawable: [480, 320],
  'drawable-land-mdpi': [480, 320],
  'drawable-land-hdpi': [800, 480],
  'drawable-land-xhdpi': [1280, 720],
  'drawable-land-xxhdpi': [1600, 960],
  'drawable-land-xxxhdpi': [1920, 1280],
  'drawable-port-mdpi': [320, 480],
  'drawable-port-hdpi': [480, 800],
  'drawable-port-xhdpi': [720, 1280],
  'drawable-port-xxhdpi': [960, 1600],
  'drawable-port-xxxhdpi': [1280, 1920],
};

/** The icons of the apps (requirement 120); `--mobile` writes only these. */
async function mobileAssets(page) {
  const res = 'mobile/android/app/src/main/res';
  for (const [density, scale] of Object.entries(ANDROID_DENSITIES)) {
    write(`${res}/mipmap-${density}/ic_launcher.png`, await png(page, icon, 48 * scale));
    write(`${res}/mipmap-${density}/ic_launcher_round.png`, await png(page, roundIcon, 48 * scale));
    write(`${res}/mipmap-${density}/ic_launcher_foreground.png`, await png(page, androidForeground, 108 * scale));
  }
  write(
    `${res}/values/ic_launcher_background.xml`,
    `<?xml version="1.0" encoding="utf-8"?>\n<resources>\n    <color name="ic_launcher_background">${COLORS.primary}</color>\n</resources>\n`,
  );
  for (const [folder, [width, height]] of Object.entries(ANDROID_SPLASHES)) {
    write(`${res}/${folder}/splash.png`, await png(page, splash(width, height), width, height));
  }
  write('mobile/www/icon.svg', icon + '\n');
  // iOS: one 1024 px icon without transparency; iOS rounds the corners itself.
  write('mobile/ios/App/App/Assets.xcassets/AppIcon.appiconset/AppIcon-512@2x.png', await png(page, fullBleed, 1024));
  for (const name of ['splash-2732x2732.png', 'splash-2732x2732-1.png', 'splash-2732x2732-2.png']) {
    write(`mobile/ios/App/App/Assets.xcassets/Splash.imageset/${name}`, await png(page, splash(2732, 2732), 2732, 2732));
  }
}

function inner(svg) {
  return svg.replace(/^<svg[^>]*>/, '').replace(/<\/svg>$/, '');
}

function write(file, content) {
  mkdirSync(dirname(path(file)), { recursive: true });
  writeFileSync(path(file), content);
  console.log(file);
}

const dataUrl = (svg) => `data:image/svg+xml;base64,${Buffer.from(svg).toString('base64')}`;

/** A PNG of the SVG at width × height (transparent where the SVG is). */
async function png(page, svg, width, height = width) {
  await page.setViewportSize({ width, height });
  await page.setContent(`<html><body style="margin:0"><img src="${dataUrl(svg)}" width="${width}" height="${height}" style="display:block"></body></html>`);
  await page.locator('img').evaluate((img) => img.decode());
  return page.screenshot({ omitBackground: true, clip: { x: 0, y: 0, width, height } });
}

/** An .ico holding PNG images (supported since Windows Vista and by all browsers). */
function ico(images) {
  const header = Buffer.alloc(6 + 16 * images.length);
  header.writeUInt16LE(1, 2);
  header.writeUInt16LE(images.length, 4);
  let offset = header.length;
  images.forEach(({ size, data }, i) => {
    const entry = 6 + 16 * i;
    header.writeUInt8(size >= 256 ? 0 : size, entry);
    header.writeUInt8(size >= 256 ? 0 : size, entry + 1);
    header.writeUInt16LE(1, entry + 4);
    header.writeUInt16LE(32, entry + 6);
    header.writeUInt32LE(data.length, entry + 8);
    header.writeUInt32LE(offset, entry + 12);
    offset += data.length;
  });
  return Buffer.concat([header, ...images.map((image) => image.data)]);
}

// The website looks like a statement, and so do its link preview and the one of the GitHub repository: the top of a sheet of paper with the headline of the
// start page, its amount marked with the highlighter of the website, and the payment slip.
const PREVIEWS = {
  'og-image.png': { size: 94, headline: ['Ihre Hausverwaltung', 'kostet'], amount: '0,00\u00a0€', end: '.', note: 'Kostenlos und Open Source' },
  'og-image-en.png': { size: 76, headline: ['Your property management', 'costs'], amount: '€0.00', end: '.', note: 'Free and open source' },
};
const SOCIAL_PREVIEW = { ...PREVIEWS['og-image-en.png'], width: 1280, height: 640, size: 82 };

async function preview(page, website, { width = 1200, height = 630, size, headline, amount, end, note }) {
  const { markerStroke } = await import(pathToFileURL(join(website, 'src/lib/marker.mjs')).href);
  const font = (weight) => pathToFileURL(join(website, `node_modules/@fontsource/public-sans/files/public-sans-latin-${weight}-normal.woff2`));
  const dir = mkdtempSync(join(tmpdir(), 'brand-'));
  const html = join(dir, 'preview.html');
  writeFileSync(html, `<!doctype html><html><head><meta charset="utf-8"><style>
    @font-face { font-family: 'Public Sans'; font-weight: 600; src: url('${font(600)}') format('woff2'); }
    @font-face { font-family: 'Public Sans'; font-weight: 800; src: url('${font(800)}') format('woff2'); }
    body { margin: 0; width: ${width}px; height: ${height}px; overflow: hidden; background: #dde0e8; color: #14161c; font: 600 34px/1.2 'Public Sans'; }
    main { position: absolute; inset: 44px 56px 0; background: #fff; box-shadow: 0 0 0 1px rgb(20 22 28 / 0.07), 0 2px 3px rgb(20 22 28 / 0.12), 0 18px 40px -18px rgb(20 22 28 / 0.35); }
    i { position: absolute; }
    .hole { left: 38px; top: 262px; width: 34px; height: 34px; border-radius: 50%; background: #dde0e8; box-shadow: inset 0 1px 3px rgb(20 22 28 / 0.4), inset 0 0 0 1px rgb(20 22 28 / 0.12); }
    .fold { left: 14px; top: 242px; width: 24px; height: 2px; background: #4a4f5c; }
    header { position: absolute; left: 116px; top: 48px; display: flex; align-items: center; gap: 18px; font-size: 38px; font-weight: 800; }
    header img { width: 60px; height: 60px; }
    h1 { position: absolute; left: 112px; top: 108px; height: ${height - 276}px; display: flex; align-items: center; margin: 0; font-size: ${size}px; font-weight: 800; line-height: 1.12; letter-spacing: -0.035em; white-space: nowrap; }
    svg { position: absolute; left: 0; top: 0; width: 100%; height: 100%; mix-blend-mode: multiply; }
    footer { position: absolute; inset: auto 0 0; height: 124px; padding: 0 64px 0 116px; box-sizing: border-box; display: flex; align-items: center; justify-content: space-between; background: #fbe3d8; border-top: 3px dashed #4a4f5c; }
    footer b { color: #8a3414; font-weight: 600; }
  </style></head><body><main><i class="fold"></i><i class="hole"></i>
    <header><img src="${dataUrl(icon)}" alt="">OpenTenancy</header>
    <h1><div>${headline.join('<br>')} <span>${amount}</span>${end}</div></h1><svg></svg>
    <footer><span>${note}</span><b>opentenancy.org</b></footer></main></body></html>`);
  await page.setViewportSize({ width, height });
  await page.goto(pathToFileURL(html).href);
  await page.evaluate(() => document.fonts.ready);
  const [x, y, w, h] = await page.evaluate(() => {
    const sheet = document.querySelector('main').getBoundingClientRect();
    const text = document.querySelector('h1 span').getBoundingClientRect();
    return [text.x - sheet.x, text.y - sheet.y, text.width, text.height];
  });
  const { ink, pass, streaks } = markerStroke([x - 12, y + h * 0.14, w + 14, h * 0.74]);
  await page.evaluate(
    (paths) => (document.querySelector('svg').innerHTML = paths),
    `<path fill="#ffe75c" d="${ink}"/><path fill="#ffd21f" opacity="0.45" d="${pass}"/>` +
      streaks.map((d) => `<path fill="none" stroke="#fff" stroke-width="4" stroke-linecap="round" opacity="0.55" d="${d}"/>`).join(''),
  );
  const image = await page.screenshot({ clip: { x: 0, y: 0, width, height } });
  rmSync(dir, { recursive: true, force: true });
  return image;
}

/**
 * The files of the website and the social preview, which has its look and font. The website is its own repository
 * (ADR-065), checked out at OT_WEBSITE_DIR or next to this one.
 */
async function websiteAssets(page) {
  const website = process.env.OT_WEBSITE_DIR ?? '../OpenTenancyWebsite';
  if (!existsSync(join(path(website), 'package.json'))) {
    console.log(`website skipped: no checkout at ${website} (set OT_WEBSITE_DIR)`);
    return;
  }
  if (!existsSync(join(path(website), 'node_modules/@fontsource/public-sans'))) {
    throw new Error(`The link preview needs the font of the website – run npm ci in ${website}`);
  }
  write(`${website}/public/favicon.svg`, favicon + '\n');
  write(`${website}/public/logo.svg`, icon + '\n');
  write(`${website}/public/apple-touch-icon.png`, await png(page, fullBleed, 180));
  for (const [file, texts] of Object.entries(PREVIEWS)) {
    write(`${website}/public/${file}`, await preview(page, path(website), texts));
  }
  // Uploaded by hand to the repository settings (docs/publication.md).
  write('docs/brand/social-preview.png', await preview(page, path(website), SOCIAL_PREVIEW));
}

const browser = await chromium.launch();
try {
  const page = await browser.newPage({ deviceScaleFactor: 1 });
  if (process.argv.includes('--mobile')) {
    await mobileAssets(page);
    await browser.close();
    process.exit(0);
  }
  if (process.argv.includes('--website')) {
    await websiteAssets(page);
    await browser.close();
    process.exit(0);
  }
  const favicons = await Promise.all([16, 32, 48].map(async (size) => ({ size, data: await png(page, faviconPlain, size) })));
  const touch = await png(page, fullBleed, 180);

  // Frontend (browser tab, home screen, manifest).
  write('frontend/public/favicon.svg', favicon + '\n');
  write('frontend/public/logo.svg', logo + '\n');
  write('frontend/public/favicon.ico', ico(favicons));
  // The street scene behind the login (requirements 139 and 149): drawn from scripts/login-street.mjs, by day and by
  // night, kept in docs/brand and copied into the login theme.
  for (const [name, svg] of [
    ['login-street-day', street(DAY)],
    ['login-street-night', street(NIGHT)],
    ['login-sky-day', sky(false)],
    ['login-sky-night', sky(true)],
  ]) {
    write(`docs/brand/${name}.svg`, svg + '\n');
    write(`infra/self-hosting/keycloak-themes/opentenancy/login/resources/img/${name}.svg`, svg + '\n');
  }
  // The login page (Keycloak theme) shows the same icon in the tab (requirement 131).
  write('infra/self-hosting/keycloak-themes/opentenancy/login/resources/img/favicon.ico', ico(favicons));
  write('frontend/public/apple-touch-icon.png', touch);
  write('frontend/public/icons/icon-192.png', await png(page, icon, 192));
  write('frontend/public/icons/icon-512.png', await png(page, icon, 512));
  write('frontend/public/icons/icon-maskable-512.png', await png(page, fullBleed, 512));
  // Requirement 117: one manifest per area and language, with the shortcuts.
  for (const [file, content] of Object.entries(webManifests({ primary: COLORS.primary, surface: COLORS.surface }))) {
    write(`frontend/public/${file}`, content);
  }

  // Login pages: Keycloak theme and the local login of the desktop app.
  write('infra/self-hosting/keycloak-themes/opentenancy/login/resources/img/logo.svg', icon + '\n');
  write('backend/src/main/resources/desktop-login/logo.svg', icon + '\n');

  // Desktop app: electron-builder derives .icns and .ico from icon.png.
  write('desktop/build/icon.svg', appIcon + '\n');
  write('desktop/build/icon.png', await png(page, appIcon, 1024));
  await mobileAssets(page);

  await websiteAssets(page);

  // GitHub organization (uploaded by hand, docs/publication.md).
  write('docs/brand/github-avatar.png', await png(page, fullBleed, 500));
} finally {
  await browser.close();
}
