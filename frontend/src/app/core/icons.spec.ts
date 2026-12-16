import { readFileSync, readdirSync } from 'node:fs';
import { join } from 'node:path';

import { HELP_CHAPTERS } from '../help/help-chapters';
import { NAVIGATION, PORTAL_NAVIGATION, SECONDARY_NAVIGATION } from './navigation';

/**
 * Icons are ligatures of the self-hosted Material Symbols font: an unknown name shows up as text instead of a
 * symbol. The names of the font are listed in the package's type definitions.
 */
const KNOWN = new Set(
  Array.from(
    readFileSync('node_modules/material-symbols/index.d.ts', 'utf8').matchAll(/"([a-z0-9_]+)"/g),
    (match) => match[1],
  ),
);

describe('icons', () => {
  it('uses only icons of Material Symbols in navigation and help', () => {
    const used = [
      ...NAVIGATION,
      ...SECONDARY_NAVIGATION,
      ...PORTAL_NAVIGATION,
      ...HELP_CHAPTERS,
    ].map((item) => item.icon);
    expect(used.filter((icon) => !KNOWN.has(icon))).toEqual([]);
  });

  it('uses only icons of Material Symbols in the templates', () => {
    const unknown = readdirSync('src/app', { recursive: true, encoding: 'utf8' })
      .filter((file) => /\.(html|ts)$/.test(file) && !file.endsWith('.spec.ts'))
      .flatMap((file) =>
        Array.from(
          readFileSync(join('src/app', file), 'utf8').matchAll(
            /<mat-icon[^>]*>\s*([a-z0-9_]+)\s*<\/mat-icon>/g,
          ),
          (match) => `${file}: ${match[1]}`,
        ),
      )
      .filter((entry) => !KNOWN.has(entry.split(': ')[1]));
    expect(unknown).toEqual([]);
  });
});
