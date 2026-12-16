import { Directive, ElementRef, effect, inject, input } from '@angular/core';

/** A piece of a label, marked when it matches the search text. */
export interface LabelPart {
  readonly text: string;
  readonly hit: boolean;
}

/** One character without case and accents, "ß" as "ss" – like the search in the database. */
function plain(char: string): string {
  return char.replace('ß', 'ss').normalize('NFD').replace(/\p{M}/gu, '').toLowerCase();
}

/** Splits the label so that the first place matching the query (case and accents ignored) is marked. */
export function highlight(label: string, query: string): readonly LabelPart[] {
  const wanted = Array.from(query).map(plain).join('');
  if (!wanted) {
    return [{ text: label, hit: false }];
  }
  const chars = Array.from(label);
  let normalized = '';
  const origin: number[] = [];
  chars.forEach((char, index) => {
    const p = plain(char);
    normalized += p;
    origin.push(...Array.from(p, () => index));
  });
  const at = normalized.indexOf(wanted);
  if (at < 0) {
    return [{ text: label, hit: false }];
  }
  const start = origin[at];
  const end = origin[at + wanted.length - 1] + 1;
  return [
    { text: chars.slice(0, start).join(''), hit: false },
    { text: chars.slice(start, end).join(''), hit: true },
    { text: chars.slice(end).join(''), hit: false },
  ].filter((part) => part.text.length > 0);
}

/**
 * Shows a label with the part matching the search marked (`<mark>`), built as text nodes so that no white space
 * appears around the mark.
 */
@Directive({ selector: '[otHighlight]' })
export class Highlight {
  readonly otHighlight = input.required<string>();
  readonly query = input('', { alias: 'otHighlightQuery' });

  constructor() {
    const host = inject<ElementRef<HTMLElement>>(ElementRef).nativeElement;
    effect(() => {
      const parts = highlight(this.otHighlight(), this.query());
      host.replaceChildren(
        ...parts.map((part) => {
          if (!part.hit) {
            return document.createTextNode(part.text);
          }
          const mark = document.createElement('mark');
          mark.className = 'ot-hit';
          mark.textContent = part.text;
          return mark;
        }),
      );
    });
  }
}

/** Marks of the words found in a passage of a document's text (requirement 167, set by the server). */
export const PASSAGE_MARK_START = '⟦';
export const PASSAGE_MARK_END = '⟧';

/** Splits a passage at the marks of the server into marked and unmarked parts; the marks are removed. */
export function passageParts(passage: string): readonly LabelPart[] {
  const parts: LabelPart[] = [];
  let rest = passage;
  while (rest.length > 0) {
    const start = rest.indexOf(PASSAGE_MARK_START);
    if (start < 0) {
      parts.push({ text: rest, hit: false });
      break;
    }
    const end = rest.indexOf(PASSAGE_MARK_END, start + 1);
    if (end < 0) {
      parts.push({ text: rest.replace(PASSAGE_MARK_START, ''), hit: false });
      break;
    }
    parts.push(
      { text: rest.slice(0, start), hit: false },
      { text: rest.slice(start + 1, end), hit: true },
    );
    rest = rest.slice(end + 1);
  }
  return parts.filter((part) => part.text.length > 0);
}

/**
 * Shows the passage of a document found by its text (requirement 167) with the words found marked, built as text
 * nodes: the text of a document never becomes HTML.
 */
@Directive({ selector: '[otPassage]' })
export class Passage {
  readonly otPassage = input.required<string>();

  constructor() {
    const host = inject<ElementRef<HTMLElement>>(ElementRef).nativeElement;
    effect(() => {
      host.replaceChildren(
        document.createTextNode('… '),
        ...passageParts(this.otPassage()).map((part) => {
          if (!part.hit) {
            return document.createTextNode(part.text);
          }
          const mark = document.createElement('mark');
          mark.className = 'ot-hit';
          mark.textContent = part.text;
          return mark;
        }),
        document.createTextNode(' …'),
      );
    });
  }
}
