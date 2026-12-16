import { CircularRequest } from '../../api';

/** The channels of a circular (requirement 178), in the order they are shown. */
export type CircularChannel = CircularRequest['channels'][number];
export const CIRCULAR_CHANNELS: readonly CircularChannel[] = [
  'PORTAL',
  'EMAIL',
  'LETTER',
  'NOTICE',
];

/** Icons of the channels. */
export const CHANNEL_ICONS: Readonly<Record<CircularChannel, string>> = {
  PORTAL: 'web',
  EMAIL: 'mail',
  LETTER: 'print',
  NOTICE: 'sticky_note_2',
};

/** A run of text of a notice, bold or not. */
export interface NoticeSpan {
  readonly text: string;
  readonly bold: boolean;
}

/**
 * The paragraphs of a stored circular text: separated by blank lines, `**bold**` as the only formatting (the same
 * rules as the letter templates, ADR-015). Pure; nothing is interpreted as HTML.
 */
export function noticeParagraphs(body: string): NoticeSpan[][] {
  return body
    .split(/\n\s*\n/)
    .map((paragraph) => paragraph.replace(/^\n+|\n+$/g, ''))
    .filter((paragraph) => paragraph.trim().length > 0)
    .map((paragraph) => {
      const spans: NoticeSpan[] = [];
      paragraph.split('**').forEach((text, index) => {
        if (text) {
          spans.push({ text, bold: index % 2 === 1 });
        }
      });
      return spans;
    });
}
