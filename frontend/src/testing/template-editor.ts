import { beforeAll } from 'vitest';

/**
 * Loads CodeMirror before the tests of a file whose page or dialog contains a template editor, also one in a tab that
 * is not shown. The editor imports it on demand; a test that ended before would fail the whole run ("environment was
 * torn down"), and the other files with it, because the test files share their modules.
 */
export function preloadTemplateEditor(): void {
  beforeAll(async () => {
    await import('../app/core/template-editor/codemirror-editor');
  }, 30_000);
}
