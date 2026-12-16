/** Types of inline-offline.mjs for its spec (src/app/pages/site-inspections/inline-offline.spec.ts). */
export const TEXT_SECTIONS: readonly string[];
export function pickTexts(translation: Record<string, unknown>): Record<string, unknown>;
export function inlineOffline(
  html: string,
  read: (path: string) => Buffer,
  texts: Record<string, unknown>,
): string;
