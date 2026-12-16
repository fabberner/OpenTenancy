import { HELP_CONTENT_PATH, HelpArea, helpBasePath } from './help-chapters';

/**
 * Conventions of the help Markdown (requirement 033):
 * - headings from level 2 carry a fixed, language-independent anchor: `## Deposit {#deposit}`;
 * - links to other chapters are relative file names: `[Leases](leases.md#deposit)`;
 * - images are file names in the image folder of the same language: `![Lease list](leases-list.png)`;
 * - portal sections for one audience only are enclosed in `<!-- audience: weg-owner | board -->` and
 *   `<!-- /audience -->` (decision 117);
 * - hidden comments (`<!-- decision 21 -->`) name the source of a rule and are never shown.
 */

/** Screens that get the phone variant of a screenshot. */
export const MOBILE_MEDIA = '(max-width: 600px)';

/** `{#anchor}` at the end of a heading. */
export const ANCHOR_SUFFIX = /\s*\{#([a-z0-9][a-z0-9-]*)\}\s*$/;
/** Links to another chapter: `](chapter.md)` or `](chapter.md#anchor)`. */
const CHAPTER_LINK = /\]\(([a-z0-9-]+)\.md(#[a-z0-9-]+)?\)/g;
/** Images given by file name: `![alt](name.png)`. */
const IMAGE = /!\[([^\]]*)\]\(([a-z0-9-]+\.(?:png|jpg|webp|svg))\)/g;
const AUDIENCE_START = /^<!--\s*audience:\s*([a-z| -]+?)\s*-->\s*$/;
const AUDIENCE_END = /^<!--\s*\/audience\s*-->\s*$/;
const FENCE = /^\s*(```|~~~)/;
const HEADING = /^(#{1,6})\s+(.+?)\s*$/;

export interface PrepareOptions {
  readonly language: string;
  readonly area: HelpArea;
  /** Audiences of the reader in the portal; null shows all sections (staff help, checks). */
  readonly audiences: readonly string[] | null;
}

/**
 * Rewrites a chapter for display: audience filter, hidden comments removed (the sanitizer would strip them with a
 * warning), links to the help route, image paths of the language.
 */
export function prepareMarkdown(source: string, options: PrepareOptions): string {
  const base = helpBasePath(options.area);
  return withoutComments(filterAudiences(source, options.audiences))
    .replace(
      CHAPTER_LINK,
      (_match, chapter: string, anchor?: string) => `](${base}/${chapter}${anchor ?? ''})`,
    )
    .replace(
      IMAGE,
      (_match, alt: string, file: string) =>
        `![${alt}](${HELP_CONTENT_PATH}/images/${options.language}/${file})`,
    );
}

/** Removes the audience sections the reader does not belong to; null keeps all of them. */
export function filterAudiences(source: string, audiences: readonly string[] | null): string {
  const lines = source.split('\n');
  const kept: string[] = [];
  let hidden = false;
  for (const line of lines) {
    const start = AUDIENCE_START.exec(line);
    if (start) {
      const wanted = start[1].split('|').map((audience) => audience.trim());
      hidden = audiences !== null && !wanted.some((audience) => audiences.includes(audience));
      continue;
    }
    if (AUDIENCE_END.test(line)) {
      hidden = false;
      continue;
    }
    if (!hidden) {
      kept.push(line);
    }
  }
  return kept.join('\n');
}

export interface HelpSection {
  readonly level: number;
  readonly title: string;
  /** Anchor of the heading; null for headings without `{#…}` (the chapter title). */
  readonly anchor: string | null;
  /** Plain text of the section up to the next heading, without Markdown syntax and comments. */
  readonly text: string;
}

/** Splits a chapter into its headings and the text below each (code blocks are skipped). */
export function parseSections(source: string): HelpSection[] {
  const sections: { level: number; title: string; anchor: string | null; lines: string[] }[] = [];
  let inFence = false;
  for (const line of withoutComments(source).split('\n')) {
    if (FENCE.test(line)) {
      inFence = !inFence;
      continue;
    }
    const heading = inFence ? null : HEADING.exec(line);
    if (heading) {
      const anchor = ANCHOR_SUFFIX.exec(heading[2]);
      sections.push({
        level: heading[1].length,
        title: heading[2].replace(ANCHOR_SUFFIX, ''),
        anchor: anchor ? anchor[1] : null,
        lines: [],
      });
    } else if (sections.length > 0) {
      sections.at(-1)!.lines.push(line);
    }
  }
  return sections.map(({ level, title, anchor, lines }) => ({
    level,
    title: plainText(title),
    anchor,
    text: plainText(lines.join(' ')),
  }));
}

function withoutComments(source: string): string {
  return source.replace(/<!--[\s\S]*?-->/g, '');
}

/** Markdown reduced to readable text for the search. */
export function plainText(markdown: string): string {
  return markdown
    .replace(/!\[[^\]]*\]\([^)]*\)/g, ' ')
    .replace(/\[([^\]]*)\]\([^)]*\)/g, '$1')
    .replace(/<[^>]+>/g, ' ')
    .replace(/[*_`>#|]+/g, ' ')
    .replace(/-{3,}/g, ' ')
    .replace(/\s+/g, ' ')
    .trim();
}

/**
 * Finishes the rendered chapter in the DOM. Angular's sanitizer removes `id` attributes, so the heading anchors
 * travel as `{#…}` in the heading text and become ids here; tables get a scroll container, images lazy loading.
 */
export function enhanceRenderedHelp(
  root: HTMLElement,
  mobileVariants: ReadonlySet<string> = new Set(),
): void {
  for (const heading of Array.from(root.querySelectorAll<HTMLElement>('h2, h3, h4, h5, h6'))) {
    const last = lastTextNode(heading);
    const anchor = last?.textContent ? ANCHOR_SUFFIX.exec(last.textContent) : null;
    if (last && anchor) {
      last.textContent = (last.textContent ?? '').replace(ANCHOR_SUFFIX, '');
      heading.id = anchor[1];
    }
  }
  for (const table of Array.from(root.querySelectorAll('table'))) {
    if (!table.parentElement?.classList.contains('table-scroll')) {
      const wrapper = root.ownerDocument.createElement('div');
      wrapper.className = 'table-scroll';
      table.replaceWith(wrapper);
      wrapper.append(table);
    }
  }
  for (const image of Array.from(root.querySelectorAll('img'))) {
    image.setAttribute('loading', 'lazy');
    const src = image.getAttribute('src') ?? '';
    const name = /([a-z0-9-]+)\.png$/.exec(src)?.[1];
    if (name && mobileVariants.has(name) && image.parentElement?.tagName !== 'PICTURE') {
      // On phones the picture of the phone view (MOBILE_MEDIA matches the help's one-column layout).
      const picture = root.ownerDocument.createElement('picture');
      const source = root.ownerDocument.createElement('source');
      source.setAttribute('media', MOBILE_MEDIA);
      source.setAttribute('srcset', src.replace(/\.png$/, '.mobile.png'));
      image.replaceWith(picture);
      picture.append(source, image);
    }
  }
}

function lastTextNode(node: Node): Text | null {
  for (let child = node.lastChild; child; child = child.previousSibling) {
    if (child.nodeType === Node.TEXT_NODE && (child.textContent ?? '').trim() !== '') {
      return child as Text;
    }
    if (child.nodeType === Node.ELEMENT_NODE) {
      const inner = lastTextNode(child);
      if (inner) {
        return inner;
      }
    }
  }
  return null;
}

/** Lower case without accents and with ß as ss, so "Kündigung" is found by "kundigung" and "Strasse" by "Straße". */
export function normalizeForSearch(text: string): string {
  return text.toLowerCase().replaceAll('ß', 'ss').normalize('NFD').replace(/[̀-ͯ]/g, '');
}
