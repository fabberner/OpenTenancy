import { cpSync, existsSync, readdirSync, rmSync, writeFileSync } from 'node:fs';

import { format, resolveConfig } from 'prettier';

import { OUTPUT_DIRECTORY } from './shoot';

const IMAGES = 'public/help-content/images';

/**
 * Copies the screenshots of the run into the help (see OUTPUT_DIRECTORY) and writes `mobile.json`: the pictures
 * that have a phone variant `<name>.mobile.png`, which the help shows on narrow screens. The file is formatted
 * with Prettier, so that `npm run format:check` passes without a manual step.
 */
export default async function teardown(): Promise<void> {
  if (existsSync(OUTPUT_DIRECTORY)) {
    cpSync(OUTPUT_DIRECTORY, IMAGES, { recursive: true });
    rmSync(OUTPUT_DIRECTORY, { recursive: true });
  }
  const variants = readdirSync(`${IMAGES}/en`)
    .filter((file) => file.endsWith('.mobile.png'))
    .map((file) => file.replace(/\.mobile\.png$/, ''))
    .sort();
  const file = `${IMAGES}/mobile.json`;
  const options = (await resolveConfig(file)) ?? {};
  writeFileSync(file, await format(JSON.stringify(variants), { ...options, filepath: file }));
}
