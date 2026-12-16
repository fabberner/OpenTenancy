import { readFileSync } from 'node:fs';

/** Requirement 056: the help lists every document template under the name the application shows. */
describe('template help', () => {
  for (const language of ['en', 'de']) {
    it(`lists every document template in ${language}`, () => {
      const help = readFileSync(`public/help-content/${language}/templates.md`, 'utf8');
      const list = help.slice(help.indexOf('{#list}'), help.indexOf('{#required}'));
      const names = Object.values(
        JSON.parse(readFileSync(`public/i18n/${language}.json`, 'utf8')).templates.types as Record<
          string,
          { name: string }
        >,
      ).map((t) => t.name);
      expect(names.length).toBeGreaterThanOrEqual(14);
      for (const name of names) {
        const escaped = name.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
        expect(list, name).toMatch(new RegExp(`\\| ${escaped} +\\|`));
      }
    });
  }
});
