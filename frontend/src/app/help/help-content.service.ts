import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';

import { HELP_CONTENT_PATH, HelpArea, HelpChapter, helpChapters } from './help-chapters';
import { filterAudiences, normalizeForSearch, parseSections } from './help-markdown';

export interface HelpSearchHit {
  readonly chapter: HelpChapter;
  readonly anchor: string | null;
  readonly title: string;
  /** Part of the section text around the first match. */
  readonly snippet: string;
}

const MAX_HITS = 20;
const SNIPPET_RADIUS = 60;

/** Loads the chapters (static files, cached per language) and searches them in the browser (decision 119). */
@Injectable({ providedIn: 'root' })
export class HelpContentService {
  private readonly http = inject(HttpClient);
  private readonly cache = new Map<string, Promise<string>>();
  private mobile: Promise<ReadonlySet<string>> | null = null;

  /**
   * The pictures with a phone variant (`images/mobile.json`, written by the screenshot tool); empty if the list
   * cannot be loaded, then the help shows the desktop pictures.
   */
  mobileVariants(): Promise<ReadonlySet<string>> {
    this.mobile ??= firstValueFrom(
      this.http.get<string[]>(`${HELP_CONTENT_PATH}/images/mobile.json`),
    ).then(
      (names) => new Set(names),
      () => new Set<string>(),
    );
    return this.mobile;
  }

  /** The Markdown source of a chapter. */
  load(language: string, chapterId: string): Promise<string> {
    const url = `${HELP_CONTENT_PATH}/${language}/${chapterId}.md`;
    let source = this.cache.get(url);
    if (!source) {
      source = firstValueFrom(this.http.get(url, { responseType: 'text' }));
      // A failed request is not cached, so "Try again" loads it again.
      source.catch(() => this.cache.delete(url));
      this.cache.set(url, source);
    }
    return source;
  }

  /**
   * Sections of the area's chapters whose title or text contain all words of the query (case, accents and ß
   * ignored); title hits first. Portal readers only search the sections of their audiences.
   */
  async search(
    query: string,
    language: string,
    area: HelpArea,
    audiences: readonly string[] | null,
  ): Promise<HelpSearchHit[]> {
    const words = normalizeForSearch(query)
      .split(/\s+/)
      .filter((word) => word.length > 1);
    if (words.length === 0) {
      return [];
    }
    const chapters = helpChapters(area, audiences);
    const sources = await Promise.all(
      chapters.map((chapter) => this.load(language, chapter.id).catch(() => '')),
    );
    const titleHits: HelpSearchHit[] = [];
    const textHits: HelpSearchHit[] = [];
    chapters.forEach((chapter, index) => {
      for (const section of parseSections(filterAudiences(sources[index], audiences))) {
        const title = normalizeForSearch(section.title);
        const text = normalizeForSearch(section.text);
        if (!words.every((word) => title.includes(word) || text.includes(word))) {
          continue;
        }
        const hit: HelpSearchHit = {
          chapter,
          anchor: section.anchor,
          title: section.title,
          snippet: snippet(section.text, text, words),
        };
        (words.some((word) => title.includes(word)) ? titleHits : textHits).push(hit);
      }
    });
    return [...titleHits, ...textHits].slice(0, MAX_HITS);
  }
}

function snippet(text: string, normalized: string, words: string[]): string {
  const positions = words
    .map((word) => normalized.indexOf(word))
    .filter((position) => position >= 0);
  if (positions.length === 0) {
    return text.length > 2 * SNIPPET_RADIUS ? `${text.slice(0, 2 * SNIPPET_RADIUS)}…` : text;
  }
  // Normalizing keeps the length except for ß → ss, close enough for a snippet.
  const position = Math.min(...positions);
  const start = Math.max(0, position - SNIPPET_RADIUS);
  const end = Math.min(text.length, position + SNIPPET_RADIUS);
  return `${start > 0 ? '…' : ''}${text.slice(start, end)}${end < text.length ? '…' : ''}`;
}
