import { existsSync, readFileSync } from 'node:fs';
import { extname, join } from 'node:path';

import { Locator, Page, expect, test } from '@playwright/test';

/** Languages of the help; the screenshots of each language show the UI in that language. */
export const LANGUAGES = ['en', 'de'] as const;
export type Language = (typeof LANGUAGES)[number];

export const LOCALES: Record<Language, string> = { en: 'en-US', de: 'de-DE' };
/**
 * Screenshots are collected outside public/: the dev server reloads the page when files there change, which would
 * close dialogs in the middle of a scenario. The global teardown copies them into public/help-content/images.
 */
export const OUTPUT_DIRECTORY = 'help-screenshots/output';

/**
 * Defines the screenshot tests once per language: the browser locale (login page) and the application language
 * (stored choice, see core/i18n/languages.ts) are set before the first page loads.
 */
export function forEachLanguage(define: (language: Language) => void): void {
  for (const language of LANGUAGES) {
    test.describe(language, () => {
      test.use({ locale: LOCALES[language] });
      test.beforeEach(async ({ page }) => {
        await page.addInitScript((value) => {
          try {
            localStorage.setItem('ot.language', value);
          } catch {
            // The login page of another origin may not allow storage; it uses the browser locale.
          }
        }, language);
      });
      define(language);
    });
  }
}

export interface ShootOptions {
  /** Part of the page to capture; the whole viewport if absent. */
  readonly area?: Locator;
  /** Element to frame, e.g. the button a step is about. */
  readonly highlight?: Locator;
  /**
   * Also a picture on a phone (`<chapter>-<name>.mobile.png`, 390 × 844); the help shows it on narrow screens
   * instead of the desktop picture.
   */
  readonly mobile?: boolean;
}

const PHONE = { width: 390, height: 844 };

/** Waits until the page has settled and stores `<chapter>-<name>.png` of the language. */
export async function shoot(
  page: Page,
  language: Language,
  chapter: string,
  name: string,
  options: ShootOptions = {},
): Promise<void> {
  // No hover effects or tooltips of the last click in the picture.
  await page.mouse.move(0, 0);
  await expect(page.locator('.mat-mdc-tooltip')).toHaveCount(0);
  await settle(page);
  // Confirmations such as "Changes saved" disappear after a few seconds.
  await expect(page.locator('mat-snack-bar-container')).toHaveCount(0, { timeout: 15_000 });
  const frame = options.highlight;
  if (frame) {
    await frame.evaluate((element) => {
      element.style.outline = '3px solid #e8710a';
      element.style.outlineOffset = '3px';
    });
  }
  await capture(page, `${OUTPUT_DIRECTORY}/${language}/${chapter}-${name}.png`, options.area);
  if (options.mobile) {
    const desktop = page.viewportSize();
    await page.setViewportSize(PHONE);
    await settle(page);
    await capture(
      page,
      `${OUTPUT_DIRECTORY}/${language}/${chapter}-${name}.mobile.png`,
      options.area,
    );
    if (desktop) {
      await page.setViewportSize(desktop);
      await settle(page);
    }
  }

  if (frame) {
    await frame.evaluate((element) => {
      element.style.outline = '';
      element.style.outlineOffset = '';
    });
  }
}

/**
 * Files of pdfjs-dist (build, fonts, character maps), served to the page that renders a PDF. pdfjs-dist is a package
 * of its own (help-screenshots/pdf, installed by `npm run help:screenshots`): in the frontend its optional canvas
 * would be picked up by jsdom and change the unit tests.
 */
const PDFJS = 'help-screenshots/pdf/node_modules/pdfjs-dist';
const PDF_ORIGIN = 'http://pdf.help.invalid';
const CONTENT_TYPES: Record<string, string> = {
  '.mjs': 'text/javascript',
  '.wasm': 'application/wasm',
};

/**
 * Stores `<chapter>-<name>.png` showing the first page of a PDF (requirement 224), for example a plan the application
 * creates. The page is rendered with pdfjs-dist in a page of its own, as a sheet on a grey background.
 */
export async function shootPdf(
  page: Page,
  language: Language,
  chapter: string,
  name: string,
  pdf: Buffer,
): Promise<void> {
  if (!existsSync(PDFJS)) {
    throw new Error(
      'pdf.js is missing: run "npm ci --omit=optional --prefix help-screenshots/pdf"',
    );
  }
  const sheet = await page.context().newPage();
  try {
    // A made-up origin answered by the test itself: nothing leaves the machine.
    await sheet.route(`${PDF_ORIGIN}/**`, (route) => {
      const path = new URL(route.request().url()).pathname;
      if (path === '/') {
        return route.fulfill({ contentType: 'text/html', body: PDF_PAGE });
      }
      if (path === '/document.pdf') {
        return route.fulfill({ contentType: 'application/pdf', body: pdf });
      }
      const file = join(PDFJS, path.replace(/^\/pdfjs\//, ''));
      return route.fulfill({
        contentType: CONTENT_TYPES[extname(file)] ?? 'application/octet-stream',
        body: readFileSync(file),
      });
    });
    await sheet.goto(`${PDF_ORIGIN}/`);
    const canvas = sheet.locator('canvas[data-rendered]');
    await expect(canvas).toBeVisible({ timeout: 30_000 });
    const box = (await sheet.locator('.sheet').boundingBox())!;
    await sheet.setViewportSize({ width: Math.ceil(box.width), height: Math.ceil(box.height) });
    await shoot(sheet, language, chapter, name, { area: sheet.locator('.sheet') });
  } finally {
    await sheet.close();
  }
}

const PDF_PAGE = `<!DOCTYPE html>
<html>
  <head>
    <style>
      body { margin: 0; background: #e8e8e8; }
      .sheet { display: inline-block; padding: 24px; }
      canvas { display: block; background: white; box-shadow: 0 2px 8px rgba(0, 0, 0, 0.3); }
    </style>
  </head>
  <body>
    <div class="sheet"><canvas></canvas></div>
    <script type="module">
      import * as pdfjs from '/pdfjs/build/pdf.mjs';
      pdfjs.GlobalWorkerOptions.workerSrc = '/pdfjs/build/pdf.worker.mjs';
      const pdf = await pdfjs.getDocument({
        url: '/document.pdf',
        standardFontDataUrl: '/pdfjs/standard_fonts/',
        cMapUrl: '/pdfjs/cmaps/',
        cMapPacked: true,
        wasmUrl: '/pdfjs/wasm/',
      }).promise;
      const first = await pdf.getPage(1);
      const viewport = first.getViewport({ scale: 1.4 });
      const canvas = document.querySelector('canvas');
      canvas.width = viewport.width;
      canvas.height = viewport.height;
      await first.render({ canvas, viewport }).promise;
      canvas.dataset.rendered = 'true';
    </script>
  </body>
</html>`;

/** No loading indicators, no pending requests, fonts loaded. */
export async function settle(page: Page): Promise<void> {
  await expect(async () => {
    await page.waitForLoadState('networkidle');
    await expect(page.locator('mat-progress-bar, mat-spinner')).toHaveCount(0);
    // Fails while a navigation (e.g. the login redirect) replaces the page; the retry waits for the new one.
    await page.evaluate(() => document.fonts.ready);
  }).toPass({ timeout: 30_000 });
}

/** Clicks the button until its dialog is open: sections of a page may re-render while their data load. */
export async function openDialog(page: Page, button: Locator): Promise<Locator> {
  const dialog = page.locator('mat-dialog-container');
  await expect(async () => {
    if ((await dialog.count()) === 0) {
      await button.click({ timeout: 2000 });
    }
    await expect(dialog.first()).toBeVisible({ timeout: 2000 });
  }).toPass({ timeout: 30_000 });
  await expect(dialog).toHaveCount(1);
  // The opening animation scales the dialog; wait until it has its final size.
  await expect(dialog).not.toHaveClass(/mdc-dialog--opening/);
  await expect(dialog).toHaveClass(/mdc-dialog--open/);
  return dialog;
}

/** One picture of the area (clipped from the viewport) or of the whole viewport. */
async function capture(page: Page, path: string, area: Locator | undefined): Promise<void> {
  const screenshotOptions = { path, animations: 'disabled', caret: 'hide' } as const;
  if (area) {
    // Sections re-render when their data arrive; take the picture of the element that is there then. The page
    // scrolls inside the sidenav content, so the element is scrolled to the top and the visible part is clipped
    // (at most the viewport: long tables are shown with their first rows).
    await expect(async () => {
      await settle(page);
      await area.evaluate(
        (element) => {
          element.scrollIntoView({ block: 'start' });
          // On phones the header can stay over the content: an area scrolled below it is moved down again.
          const header = document.querySelector('mat-toolbar')?.getBoundingClientRect();
          const top = element.getBoundingClientRect().top;
          if (header && header.bottom > 0 && top < header.bottom) {
            let scroller = element.parentElement;
            while (scroller && scroller.scrollTop === 0) {
              scroller = scroller.parentElement;
            }
            (scroller ?? document.scrollingElement)?.scrollBy(0, top - header.bottom);
          }
        },
        undefined,
        { timeout: 5000 },
      );
      const box = await area.boundingBox({ timeout: 5000 });
      const viewport = page.viewportSize();
      if (!box || !viewport) {
        throw new Error('The area is not visible');
      }
      if (box.x > viewport.width / 2) {
        // Right after a change of the viewport the menu may still take the room of the computer layout.
        throw new Error('The area is not laid out for the viewport yet');
      }
      const y = Math.max(0, box.y);
      await page.screenshot({
        ...screenshotOptions,
        clip: {
          x: Math.max(0, box.x),
          y,
          width: Math.min(box.width, viewport.width - Math.max(0, box.x)),
          height: Math.min(box.height, viewport.height - y),
        },
      });
    }).toPass({ timeout: 30_000 });
  } else {
    await page.screenshot(screenshotOptions);
  }
}

/**
 * Presses Escape; a dialog with changed input asks before it closes (requirement 138) – the question is confirmed, so
 * the screenshot run continues as before.
 */
export async function escape(page: Page): Promise<void> {
  await page.keyboard.press('Escape');
  const discard = page.getByTestId('confirm-ok');
  // isVisible does not wait; the question appears a moment after the key.
  const asked = await discard
    .waitFor({ state: 'visible', timeout: 1000 })
    .then(() => true)
    .catch(() => false);
  if (asked) {
    await discard.click();
  }
}
