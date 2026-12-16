import { existsSync, readFileSync, readdirSync } from 'node:fs';
import { join } from 'node:path';

import { AVAILABLE_LANGUAGES } from '../core/i18n/languages';
import { HELP_CHAPTERS, HELP_CONTENT_PATH, HELP_GROUPS, HelpChapter } from './help-chapters';
import { ANCHOR_SUFFIX, parseSections } from './help-markdown';

/**
 * Consistency of the user documentation (requirement 033): every chapter exists in every language with the same
 * anchors, links and images resolve, every file is used, the context help links point to existing sections and
 * "What's new" is ordered newest first. Runs with `npm run test:ci` and therefore in CI.
 */
const ROOT = join('public', HELP_CONTENT_PATH);
const LINK = /\]\(([^)\s]+)(?:\s+"[^"]*")?\)/g;
const IMAGE = /!\[([^\]]*)\]\(([^)\s]+)\)/g;
const CHAPTER_LINK = /^([a-z0-9-]+)\.md(?:#([a-z0-9-]+))?$/;
const EXTERNAL = /^(https?:|mailto:)/;
const HELP_LINK_TAG = /<ot-help-link\b[^>]*>/g;

function read(language: string, chapter: string): string {
  return readFileSync(join(ROOT, language, `${chapter}.md`), 'utf8');
}

function anchors(source: string): string[] {
  return parseSections(source)
    .map((section) => section.anchor)
    .filter((anchor): anchor is string => anchor !== null);
}

/** Images (`![…](…)`) are links too; the link check skips them. */
function links(source: string): string[] {
  const withoutImages = source.replace(IMAGE, '');
  return Array.from(withoutImages.matchAll(LINK), (match) => match[1]);
}

/** The raw Markdown of the section `{#legal}` up to the next heading of level 2, or null. */
function legalBackground(source: string): string | null {
  const match = /^## [^\n]*\{#legal\}\n([\s\S]*?)(?=^## |(?![\s\S]))/m.exec(source);
  return match ? match[1].replace(/<!--[\s\S]*?-->/g, '') : null;
}

function chapterById(id: string): HelpChapter | undefined {
  return HELP_CHAPTERS.find((chapter) => chapter.id === id);
}

function translations(language: string): Record<string, unknown> {
  return JSON.parse(readFileSync(join('public', 'i18n', `${language}.json`), 'utf8')) as Record<
    string,
    unknown
  >;
}

function lookup(object: unknown, path: string[]): unknown {
  return path.reduce<unknown>(
    (current, key) =>
      current && typeof current === 'object'
        ? (current as Record<string, unknown>)[key]
        : undefined,
    object,
  );
}

/** Keys of nested translations, joined with dots ("lease.reference"). */
function flatKeys(object: Record<string, unknown>, prefix = ''): string[] {
  return Object.entries(object).flatMap(([key, value]) =>
    value && typeof value === 'object'
      ? flatKeys(value as Record<string, unknown>, `${prefix}${key}.`)
      : [`${prefix}${key}`],
  );
}

function files(directory: string, extension: string): string[] {
  if (!existsSync(directory)) {
    return [];
  }
  return readdirSync(directory, { recursive: true, encoding: 'utf8' })
    .filter((file) => file.endsWith(extension))
    .map((file) => join(directory, file));
}

describe('help content', () => {
  it('has unique chapter ids', () => {
    const ids = HELP_CHAPTERS.map((chapter) => chapter.id);
    expect(new Set(ids).size).toBe(ids.length);
  });

  for (const language of AVAILABLE_LANGUAGES) {
    describe(language, () => {
      for (const chapter of HELP_CHAPTERS) {
        describe(chapter.id, () => {
          const path = join(ROOT, language, `${chapter.id}.md`);

          it('exists and starts with its title', () => {
            expect(existsSync(path), path).toBe(true);
            expect(read(language, chapter.id).startsWith('# '), `${path} starts with "# "`).toBe(
              true,
            );
          });

          it('gives every heading below the title a unique anchor', () => {
            const sections = parseSections(read(language, chapter.id));
            const missing = sections.filter(
              (section) => section.level > 1 && section.anchor === null,
            );
            expect(
              missing.map((section) => section.title),
              `${path}: headings without {#…}`,
            ).toEqual([]);
            const list = anchors(read(language, chapter.id));
            expect(new Set(list).size, `${path}: duplicate anchors`).toBe(list.length);
          });

          it('has the same anchors in the same order as the English chapter', () => {
            expect(anchors(read(language, chapter.id))).toEqual(anchors(read('en', chapter.id)));
          });

          it('links only to existing chapters and sections of the same area', () => {
            for (const target of links(read(language, chapter.id))) {
              if (EXTERNAL.test(target)) {
                continue;
              }
              const match = CHAPTER_LINK.exec(target);
              expect(
                match,
                `${path}: link "${target}" must be <chapter>.md#<anchor>`,
              ).not.toBeNull();
              const linked = chapterById(match![1]);
              expect(linked, `${path}: unknown chapter "${match![1]}"`).toBeDefined();
              expect(
                linked!.area,
                `${path}: link "${target}" leaves the ${chapter.area} help`,
              ).toBe(chapter.area);
              if (match![2]) {
                expect(anchors(read(language, match![1])), `${path}: link "${target}"`).toContain(
                  match![2],
                );
              }
            }
          });

          it('shows only existing images of its language, each with a description', () => {
            for (const [, alt, file] of read(language, chapter.id).matchAll(IMAGE)) {
              expect(alt.trim(), `${path}: image "${file}" needs alt text`).not.toBe('');
              expect(
                existsSync(join(ROOT, 'images', language, file)),
                `${path}: missing image images/${language}/${file}`,
              ).toBe(true);
            }
          });
        });
      }

      it('has no stray chapter files', () => {
        const ids = new Set(HELP_CHAPTERS.map((chapter) => chapter.id));
        const stray = files(join(ROOT, language), '.md')
          .map((file) => file.slice(join(ROOT, language).length + 1).replace(/\.md$/, ''))
          .filter((id) => !ids.has(id));
        expect(stray).toEqual([]);
      });

      it('uses every image of the language', () => {
        const used = new Set(
          HELP_CHAPTERS.flatMap((chapter) =>
            Array.from(read(language, chapter.id).matchAll(IMAGE), (match) => match[2]),
          ),
        );
        const unused = files(join(ROOT, 'images', language), '.png')
          .map((file) => file.slice(join(ROOT, 'images', language).length + 1))
          // A phone variant belongs to its desktop picture.
          .filter((file) => !used.has(file.replace(/\.mobile\.png$/, '.png')));
        expect(unused).toEqual([]);
      });

      it('has a title for every chapter and group', () => {
        const texts = translations(language);
        for (const chapter of HELP_CHAPTERS) {
          expect(lookup(texts, ['help', 'chapter', chapter.id]), chapter.id).toEqual(
            expect.any(String),
          );
        }
        for (const group of HELP_GROUPS) {
          expect(lookup(texts, ['help', 'group', group]), group).toEqual(expect.any(String));
        }
      });
    });
  }

  it('lists exactly the phone variants of both languages in images/mobile.json', () => {
    const listed = JSON.parse(
      readFileSync(join(ROOT, 'images', 'mobile.json'), 'utf8'),
    ) as string[];
    for (const language of AVAILABLE_LANGUAGES) {
      const variants = files(join(ROOT, 'images', language), '.mobile.png').map((file) =>
        file.slice(join(ROOT, 'images', language).length + 1).replace(/\.mobile\.png$/, ''),
      );
      expect([...variants].sort(), language).toEqual(listed);
    }
  });

  it('names the product OpenTenancy, never by its old name (requirement 103)', () => {
    // "What's new" keeps its history; demo organizations may be called "Demo Property Management A".
    const old = /Property Manager\b|\bProperty Management\b(?! A)|\*\*Hausverwaltung\*\* ›/;
    for (const language of AVAILABLE_LANGUAGES) {
      for (const file of readdirSync(join(ROOT, language)).filter((name) => name.endsWith('.md'))) {
        if (file !== 'whats-new.md') {
          expect(
            readFileSync(join(ROOT, language, file), 'utf8'),
            `${language}/${file}`,
          ).not.toMatch(old);
        }
      }
      const texts = JSON.stringify(translations(language));
      expect(texts, `i18n/${language}.json`).not.toMatch(old);
      expect((translations(language)['app'] as Record<string, string>)['name']).toBe('OpenTenancy');
    }
  });

  it('names the jurisdiction in every legal background on German law (decision 647)', () => {
    // GDPR-only backgrounds stay without it: the GDPR applies wherever the property is.
    const germanLaw = /§|\b(BGB|BetrKV|HeizkostenV|UStG|EStG|GEG|WEG|BMG|WoFG)\b/;
    const portalSentence: Record<string, RegExp> = {
      en: /These rules apply to flats in Germany\./,
      de: /Diese Regeln gelten für Wohnungen in Deutschland\./,
    };
    for (const language of AVAILABLE_LANGUAGES) {
      for (const chapter of HELP_CHAPTERS.filter((c) => c.id !== 'jurisdictions')) {
        const legal = legalBackground(read(language, chapter.id));
        if (legal === null || !germanLaw.test(legal)) {
          continue;
        }
        const path = `${language}/${chapter.id}.md#legal`;
        if (chapter.area === 'staff') {
          expect(legal, `${path} links jurisdictions.md#framework`).toContain(
            '](jurisdictions.md#framework)',
          );
        } else {
          expect(legal, `${path} names Germany`).toMatch(portalSentence[language]);
        }
      }
    }
  });

  it('lists "What\'s new" newest first: dated entries, then the phases', () => {
    const list = parseSections(read('en', 'whats-new'))
      .filter((section) => section.level === 2)
      .map((section) => section.anchor ?? '');
    const dated = list.filter((anchor) => /^\d{4}-\d{2}-\d{2}/.test(anchor));
    const phases = list.filter((anchor) => /^phase-\d+$/.test(anchor));
    expect(dated.length + phases.length, 'anchors are <yyyy-mm-dd>… or phase-<n>').toBe(
      list.length,
    );
    expect(list).toEqual([...dated, ...phases]);
    expect(dated).toEqual([...dated].sort().reverse());
    expect(phases).toEqual([...phases].sort((a, b) => Number(b.slice(6)) - Number(a.slice(6))));
  });

  it('opens existing chapters and sections from the "?" buttons', () => {
    // Specs and the component itself mention the tag in examples.
    const templates = files(join('src', 'app'), '.html').concat(
      files(join('src', 'app'), '.ts').filter(
        (file) => !file.endsWith('.spec.ts') && !file.endsWith('help-link.ts'),
      ),
    );
    for (const file of templates) {
      for (const [tag] of readFileSync(file, 'utf8').matchAll(HELP_LINK_TAG)) {
        const chapter = /\bchapter="([^"]+)"/.exec(tag)?.[1];
        const anchor = /\banchor="([^"]+)"/.exec(tag)?.[1];
        expect(chapter, `${file}: ${tag} needs a literal chapter`).toBeDefined();
        expect(chapterById(chapter!), `${file}: unknown chapter "${chapter}"`).toBeDefined();
        // Portal pages (except the staff section about portal access) open the portal help.
        const portalPage =
          file.includes('pages/portal/') && !file.includes('portal-access-section');
        expect(chapterById(chapter!)?.area, `${file}: ${tag}`).toBe(
          portalPage ? 'portal' : 'staff',
        );
        if (anchor) {
          for (const language of AVAILABLE_LANGUAGES) {
            expect(anchors(read(language, chapter!)), `${file}: ${tag} (${language})`).toContain(
              anchor,
            );
          }
        }
      }
    }
  });

  it('lists every letter placeholder of the UI in the chapter "Letters and emails"', () => {
    for (const language of AVAILABLE_LANGUAGES) {
      const placeholders = lookup(translations(language), ['letters', 'placeholders']);
      const keys = flatKeys(placeholders as Record<string, unknown>);
      const listed = Array.from(
        read(language, 'letters').matchAll(/`\{\{([a-zA-Z.]+)\}\}`/g),
        (m) => m[1],
      );
      expect(new Set(listed), language).toEqual(new Set(keys));
    }
  });

  it('accepts anchors of lower-case letters, digits and hyphens only', () => {
    expect(ANCHOR_SUFFIX.exec('Deposit {#deposit-cap}')?.[1]).toBe('deposit-cap');
    expect(ANCHOR_SUFFIX.exec('Deposit {#Deposit}')).toBeNull();
  });

  it('keeps the chapter titles of the menu short enough for its column', () => {
    // Measured in the browser: 24 characters fit the 260 px column, longer titles are cut off.
    for (const language of AVAILABLE_LANGUAGES) {
      const titles = JSON.parse(readFileSync(`public/i18n/${language}.json`, 'utf8')).help
        .chapter as Record<string, string>;
      const long = Object.entries(titles).filter(([, title]) => title.length > 24);
      expect(long, language).toEqual([]);
    }
  });
});
