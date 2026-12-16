import { existsSync, readFileSync, readdirSync } from 'node:fs';
import { join } from 'node:path';

import { describe, expect, it } from 'vitest';

const ROOT = join(__dirname, '..', '..');

describe('the pictures of the loading screen (requirement 212)', () => {
  it('are what scripts/loading-street.mjs draws', async () => {
    const { files } = (await import(join(ROOT, 'scripts', 'loading-street.mjs'))) as {
      files: () => Record<string, string>;
    };
    const expected = files();
    for (const [file, content] of Object.entries(expected)) {
      expect(existsSync(join(ROOT, file)), `${file}: run node scripts/loading-street.mjs`).toBe(
        true,
      );
      expect(
        readFileSync(join(ROOT, file), 'utf8'),
        `${file}: run node scripts/loading-street.mjs`,
      ).toBe(content);
    }
    const drawn = Object.keys(expected).filter((file) => file.startsWith('desktop/static/street/'));
    expect(readdirSync(join(ROOT, 'desktop', 'static', 'street'))).toHaveLength(drawn.length);
  });
});
