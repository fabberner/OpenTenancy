import { createHash } from 'node:crypto';

import { inlineOffline, pickTexts } from '../../../../scripts/inline-offline.mjs';

/** The self-contained site inspection page of the iOS app (requirement 223, gap L35). */
const BUILT = `<!doctype html>
<html lang="en">
  <head>
    <meta charset="utf-8"/>
    <title>OpenTenancy</title>
    <base href="/"/>
  <link rel="stylesheet" href="styles.css"></head>
  <body>
    <ot-root></ot-root>
  <script src="main.js" type="module"></script></body>
</html>`;

const FILES: Record<string, string> = {
  'styles.css': `@font-face{src:url("./media/icons.woff2") format("woff2")}.a{background:url(data:image/png;base64,AA==)}`,
  'media/icons.woff2': 'FONT',
  'main.js': 'console.log("</script>"); const x = 1;',
};

const read = (path: string) => {
  if (!(path in FILES)) {
    throw new Error(`missing ${path}`);
  }
  return Buffer.from(FILES[path]);
};

const hash = (text: string) => `'sha256-${createHash('sha256').update(text).digest('base64')}'`;

describe('inline-offline', () => {
  it('inlines scripts, styles, fonts and texts, so nothing is loaded', () => {
    const page = inlineOffline(BUILT, read, { en: { offline: { title: 'No connection' } } });

    expect(page).not.toMatch(/\ssrc="/);
    expect(page).not.toMatch(/href="(?!\/")/);
    expect(page).not.toContain('import(');
    expect(page).toContain(
      `url("data:font/woff2;base64,${Buffer.from('FONT').toString('base64')}")`,
    );
    expect(page).toContain('url(data:image/png;base64,AA==)');
    expect(page).toContain(
      'globalThis.otOfflineTexts = {"en":{"offline":{"title":"No connection"}}};',
    );
    // A closing tag inside the code does not end the script element.
    expect(page).toContain('console.log("<\\/script>")');
  });

  it('allows only the inlined scripts by their hashes', () => {
    const page = inlineOffline(BUILT, read, {});
    const csp = /http-equiv="Content-Security-Policy" content="([^"]+)"/.exec(page)?.[1] ?? '';
    const scripts = [...page.matchAll(/<script(?: type="module")?>([\s\S]*?)<\/script>/g)].map(
      (match) => match[1],
    );
    expect(scripts).toHaveLength(2);
    for (const script of scripts) {
      expect(csp).toContain(hash(script));
    }
    expect(csp).toContain("default-src 'none'");
    expect(csp).toContain("connect-src 'self'");
  });

  it('refuses lazy chunks, missing files and addresses outside the page', () => {
    expect(() =>
      inlineOffline(
        BUILT.replace('</head>', '<link rel="modulepreload" href="chunk-A.js"></head>'),
        read,
        {},
      ),
    ).toThrow(/lazy chunks/);
    expect(() => inlineOffline(BUILT.replace('main.js', 'other.js'), read, {})).toThrow(
      /missing other\.js/,
    );
    const remote = (path: string) =>
      path === 'styles.css'
        ? Buffer.from('@import url(https://fonts.example.com/a.css);')
        : read(path);
    expect(() => inlineOffline(BUILT, remote, {})).toThrow(/must not load/);
    const lazy = (path: string) =>
      path === 'main.js' ? Buffer.from('import("./chunk-A.js")') : read(path);
    expect(() => inlineOffline(BUILT, lazy, {})).toThrow(/lazily/);
  });

  it('keeps only the parts of the translations the page uses', () => {
    expect(
      Object.keys(
        pickTexts({
          offline: {},
          siteInspections: {},
          common: {},
          help: {},
          tickets: {},
          leases: {},
        }),
      ),
    ).toEqual(['offline', 'siteInspections', 'common', 'help', 'tickets']);
  });
});
