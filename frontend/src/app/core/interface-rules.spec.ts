import { readFileSync, readdirSync } from 'node:fs';
import { join } from 'node:path';

/**
 * Rules of the interface (requirement 190, decisions 552–556, ADR-062), checked in the sources so new pages keep
 * them. Decision 554 names stylelint; most component styles are template strings in TypeScript, which stylelint does
 * not read without another parser, so the rules are checked here for both inline styles and SCSS files.
 */
const ROOT = 'src/app';

interface Source {
  readonly file: string;
  readonly text: string;
  /** Inline styles of components and SCSS files. */
  readonly styles: string;
}

const SOURCES: readonly Source[] = readdirSync(ROOT, { recursive: true, encoding: 'utf8' })
  .filter((file) => /\.(ts|scss|html)$/.test(file) && !file.endsWith('.spec.ts'))
  .map((file) => {
    const text = readFileSync(join(ROOT, file), 'utf8');
    const styles = file.endsWith('.scss')
      ? text
      : Array.from(text.matchAll(/styles: `([\s\S]*?)`/g), (match) => match[1]).join('\n');
    return { file, text, styles };
  });

/** Lines of the sources that match, as "file: line". */
function find(
  pattern: RegExp,
  part: 'text' | 'styles',
  exceptions: Readonly<Record<string, string>> = {},
): string[] {
  return SOURCES.filter((source) => !(source.file in exceptions)).flatMap((source) =>
    source[part]
      .split('\n')
      .filter((line) => pattern.test(line))
      .map((line) => `${source.file}: ${line.trim()}`),
  );
}

describe('interface rules', () => {
  it('uses only the breakpoint mixins for widths (decision 554)', () => {
    const exceptions = {
      // The bottom bar of the portal on very small phones; it goes with the portal navigation (requirement 195).
      'app.scss': 'requirement 195',
    };
    expect(find(/@media[^{]*\((max|min)-width/, 'styles', exceptions)).toEqual([]);
  });

  it('translates error texts without the prefix of the page', () => {
    // `t` of `read: 'portal'` looks for `portal.validation.required` and shows that key; the pipe has no prefix.
    const found = SOURCES.filter(({ text }) => /\blet t; read: /.test(text)).flatMap(
      ({ file, text }) =>
        Array.from(
          text.matchAll(/<mat-error>\s*\{\{\s*t\(\s*\w+\.key/g),
          ({ index }) => `${file}:${text.slice(0, index).split('\n').length}`,
        ),
    );
    expect(found).toEqual([]);
  });

  it('takes colours from the tokens of the theme (decision 554)', () => {
    const exceptions = {
      // Fixed colours of the notification badge for its contrast in both modes (requirement 042).
      'app.scss': 'requirement 042',
      // Paper: previews of letters and templates and the signature pad are white in both modes.
      'pages/settings/letter-layout-page.scss': 'paper',
      'pages/settings/template-image-library.ts': 'transparency grid behind pictures',
      'pages/handover/signature-pad.ts': 'paper',
      'pages/settings/document-template-page.ts': 'paper',
      // White initials on the coloured circle of an avatar; markers on photos (white with a dark shadow).
      'core/avatar/avatar.ts': 'avatar',
      'pages/site-inspections/site-inspection-items.scss': 'markers on photos',
    };
    expect(find(/#[0-9a-fA-F]{3,8}\b|\brgba?\(/, 'styles', exceptions)).toEqual([]);
  });

  it('opens short messages only through Notify (decision 555)', () => {
    expect(find(/MatSnackBar\b/, 'text', { 'core/notify.ts': 'the service itself' })).toEqual([]);
  });

  it('sizes dialogs only through dialogSize (decision 553)', () => {
    const exceptions = {
      'core/dialog/dialog-size.ts': 'the sizes themselves',
      'pages/audit/history-panel.ts': 'side panel over the full height',
      'pages/search/search-field.ts': 'full-screen search on phones',
      'pages/documents/picture-groups.ts': 'picture viewer',
      'pages/documents/picture-gallery.ts': 'picture viewer',
      'core/tour/tour.service.ts': 'tour offer',
    };
    expect(find(/\b(width|maxWidth): '/, 'text', exceptions)).toEqual([]);
  });

  it('uses one form of fields (decision 552)', () => {
    expect(find(/appearance="outline"/, 'text')).toEqual([]);
  });

  it('shows notices with ot-notice (decision 558)', () => {
    const exceptions = {
      // The state of the offline walk-through and the progress of the Paperless export are displays of their own.
      'pages/site-inspections/site-inspection-page.html': 'walk-through state',
      'pages/paperless/paperless-export-progress.ts': 'progress',
    };
    expect(
      find(
        /<(p|div|section)\b[^>]*\bclass="(hint )?(error|warning|notice|info)[\s"]/,
        'text',
        exceptions,
      ),
    ).toEqual([]);
  });

  it('shows empty sections with ot-empty-state (decision 559)', () => {
    expect(
      find(
        /<(p|div|section)\b[^>]*>\s*\{\{\s*t\('([\w.]+\.)?(empty|none|no[A-Z]\w*|nothing\w*)'(\s*,[^)]*)?\)\s*\}\}\s*<\/(p|div|section)>/,
        'text',
      ),
    ).toEqual([]);
  });

  it('builds section titles with ot-section-header (decision 556)', () => {
    // A row of its own classes with a section title (h2–h4); page titles (h1) belong to ot-page-header.
    const rows = SOURCES.flatMap((source) =>
      Array.from(
        source.text.matchAll(
          /<div class="(section-header|section-head|header|head|heading)"[^>]*>/g,
        ),
        (match) => ({
          file: source.file,
          after: source.text.slice(match.index, match.index + 300),
        }),
      ),
    ).filter(({ after }) => /<h[2-4]\b/.test(after) && !/<h1\b|ot-page-header/.test(after));
    expect(rows.map(({ file }) => file)).toEqual([]);
  });

  it('uses the list search field for every list search (requirement 121)', () => {
    const exceptions: Readonly<Record<string, string>> = {
      // The global search: a search of its own over all records, not the search of a list.
      'pages/search/search-dialog.ts': 'global search',
      'pages/search/search-page.ts': 'global search',
      'pages/search/search-field.ts': 'global search',
      // Finds a contact to filter by, inside the menu of a filter chip; not a list.
      'core/list/contact-chip.ts': 'contact filter',
    };
    const sources = SOURCES.filter(
      (source) => !(source.file in exceptions) && source.file !== 'core/list/list-toolbar.ts',
    );
    // Every search input lies in the shared shape: the nearest label before it has the class ot-search.
    const inputs = sources.flatMap((source) =>
      Array.from(source.text.matchAll(/type="search"/g), (match) => {
        const before = source.text.slice(0, match.index);
        const label = before.slice(before.lastIndexOf('<label'));
        const closed = label.includes('</label>') || !label.startsWith('<label');
        return closed || !/class="[^"]*\bot-search\b/.test(label) ? source.file : null;
      }),
    );
    expect(inputs.filter((file) => file !== null)).toEqual([]);
    // No filled form field with a search icon (the old look of list searches).
    const formFields = sources.flatMap((source) =>
      Array.from(source.text.matchAll(/<mat-form-field\b[\s\S]*?<\/mat-form-field>/g), (match) =>
        />search<\/mat-icon>/.test(match[0]) ? source.file : null,
      ),
    );
    expect(formFields.filter((file) => file !== null)).toEqual([]);
  });

  it('opens records of table rows with otRowLink (requirement 134)', () => {
    const exceptions: Readonly<Record<string, string>> = {
      // Rows that open a dialog instead of a page of their own.
      'pages/letters/letters-page.html': 'email dialog',
      'pages/circulars/circular-list.ts': 'circular dialog',
      'pages/dispatches/dispatches-page.ts': 'dispatch dialog',
      'pages/statements/statement-run-page.html': 'statement dialog',
    };
    const rows = SOURCES.filter((source) => !(source.file in exceptions)).flatMap((source) =>
      Array.from(source.text.matchAll(/<(tr|mat-row)\b[^>]*>/g), (match) => match[0])
        .filter((tag) => /<mat-row\b|\smat-row\b/.test(tag) && /\(click\)/.test(tag))
        .map(() => source.file),
    );
    expect(rows).toEqual([]);
  });

  it('names dialog close buttons through mat-dialog-close (requirement 225)', () => {
    // mat-dialog-close sets aria-label from its own input and removes an [attr.aria-label] binding: axe found the
    // close button of the search panel without a name. Bind [aria-label] instead.
    const closers = SOURCES.flatMap((source) =>
      Array.from(source.text.matchAll(/<(button|a)\b[^>]*>/g), (match) => ({
        file: source.file,
        tag: match[0],
      })),
    ).filter(
      ({ tag }) => /mat-dialog-close|matDialogClose/.test(tag) && /\[attr\.aria-label\]/.test(tag),
    );
    expect(closers.map(({ file }) => file)).toEqual([]);
  });

  it('names buttons by the wording rule (decision 568)', () => {
    const de = JSON.parse(readFileSync('public/i18n/de.json', 'utf8')) as Record<string, unknown>;
    const labels: string[] = [];
    const walk = (node: unknown, path: string): void => {
      if (typeof node === 'string') {
        labels.push(`${path}=${node}`);
      } else if (node && typeof node === 'object') {
        for (const [key, value] of Object.entries(node)) {
          walk(value, path ? `${path}.${key}` : key);
        }
      }
    };
    walk(de, '');
    // Sentences and steps that describe more than one action keep their verb.
    const exceptions = new Set([
      'requests.followUp.approveWithOne',
      'requests.followUp.approveWith',
      'handover.toTickets',
      'setup.steps.DONE.createProperty',
      'users.local.create',
      'leases.form.create',
    ]);
    const anlegen = labels
      // Button labels are short; hints and sentences are not checked.
      .filter((entry) => entry.split('=')[1].split(' ').length <= 5)
      .filter((entry) => / anlegen$|^[^=]+=Anlegen$/.test(entry))
      .filter((entry) => !exceptions.has(entry.split('=')[0]));
    expect(anlegen).toEqual([]);

    // "erstellen" only for generated files and documents (decision 649); "Wiederherstellen" is another word.
    const documents =
      /\b(PDF|Datei|Vorschläge|Abrechnung|Bestätigung|Mietvertrag|Hausordnung|Schlüsselquittung|Information|Berichte)\b/;
    const confirmButtons = new Set([
      // They confirm a dialog whose title names the document (contract, owner reports).
      'contracts.wizard.create',
      'ownerReports.createConfirm',
    ]);
    const erstellen = labels
      .filter((entry) => entry.split('=')[1].split(' ').length <= 5)
      .filter((entry) => /(^|[\s=])erstellen\b/i.test(entry))
      .filter((entry) => !documents.test(entry.split('=')[1]))
      .filter((entry) => !confirmButtons.has(entry.split('=')[0]));
    expect(erstellen).toEqual([]);

    // Keys of creating buttons follow their form (decision 568): *.new "Neu…", *.record "… erfassen", *.add one of
    // "Neue/r/s …", "… hinzufügen", "… erfassen".
    const keyExceptions: Readonly<Record<string, string>> = {
      'properties.import.new': 'a status in the import preview, not a button',
      'templates.layout.record': 'a placeholder group of the layout editor, not a button',
      'documents.add': 'uploads a file',
      'leases.party.add': 'adds a person to the lease; the dialog names the role',
      'leases.term.add': 'changes the rent from a date',
      'rentIncreases.add': 'prepares an increase that is sent later',
      'tickets.add': 'reports damage',
      'heating.add': 'sets up the heating of a property',
      'condominium.bank.add': 'assigns an existing account to the community',
      'selectionLists.add': 'adds an entry of a selection list in a row of its own',
      'readingRequests.add': 'requests readings from the tenants',
      'processes.schedules.add': 'plans a recurring process',
      'mail.settings.add': 'connects a mailbox',
    };
    const form: Readonly<Record<string, RegExp>> = {
      new: /^Neu/,
      record: / erfassen$/,
      add: /^Neue?[rs]? | hinzufügen$| erfassen$/,
    };
    const keyed = labels.filter((entry) => {
      const [key, label] = entry.split('=');
      const suffix = key.split('.').at(-1) ?? '';
      return suffix in form && !(key in keyExceptions) && !form[suffix].test(label);
    });
    expect(keyed).toEqual([]);
  });
});
