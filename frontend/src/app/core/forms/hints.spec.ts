import { readFileSync, readdirSync, statSync } from 'node:fs';
import { join } from 'node:path';

/** Requirement 110: short hints below fields and tooltips on icon buttons, checked over all templates. */
const EN = JSON.parse(readFileSync('public/i18n/en.json', 'utf8')) as Record<string, unknown>;
const DE = JSON.parse(readFileSync('public/i18n/de.json', 'utf8')) as Record<string, unknown>;
const MAX_HINT = 80;

function sources(dir: string): string[] {
  return readdirSync(dir).flatMap((name) => {
    const path = join(dir, name);
    if (statSync(path).isDirectory()) {
      return name === 'api' ? [] : sources(path);
    }
    return /\.(html|ts)$/.test(name) && !name.endsWith('.spec.ts') ? [path] : [];
  });
}

function text(texts: Record<string, unknown>, key: string): unknown {
  return key
    .split('.')
    .reduce<unknown>((node, part) => (node as Record<string, unknown>)?.[part], texts);
}

/** The text of a key, also under the prefixes of `read:` in the file. */
function resolve(file: string, source: string, key: string): [string, unknown, unknown] {
  const prefixes = ['', ...Array.from(source.matchAll(/read: '([^']+)'/g), (m) => m[1] + '.')];
  for (const prefix of prefixes) {
    const en = text(EN, prefix + key);
    if (typeof en === 'string') {
      return [prefix + key, en, text(DE, prefix + key)];
    }
  }
  return [key, undefined, undefined];
}

const FILES = sources('src/app').map((file) => [file, readFileSync(file, 'utf8')] as const);

describe('field hints and tooltips (requirement 110)', () => {
  it('keeps every hint below a field at most 80 characters in both languages', () => {
    const tooLong: string[] = [];
    for (const [file, source] of FILES) {
      for (const hint of source.matchAll(/<mat-hint[^>]*>([\s\S]*?)<\/mat-hint>/g)) {
        for (const use of hint[1].matchAll(/t\('([^']+)'/g)) {
          const [key, en, de] = resolve(file, source, use[1]);
          for (const value of [en, de]) {
            if (typeof value === 'string' && value.length > MAX_HINT) {
              tooLong.push(`${file}: ${key} (${value.length})`);
            }
          }
        }
      }
    }
    expect(tooLong).toEqual([]);
  });

  it('has the full explanation of every info button in both languages', () => {
    const missing: string[] = [];
    for (const [file, source] of FILES) {
      for (const info of source.matchAll(/<ot-field-info[\s\S]*?\[text\]="t\('([^']+)'\)"/g)) {
        const [key, en, de] = resolve(file, source, info[1]);
        if (typeof en !== 'string' || typeof de !== 'string') {
          missing.push(`${file}: ${key}`);
        }
      }
    }
    expect(missing).toEqual([]);
  });

  it('gives every icon button without text a tooltip', () => {
    const without: string[] = [];
    for (const [file, source] of FILES) {
      for (const tag of source.matchAll(/<(?:button|a)\b((?:[^>"]|"[^"]*")*)>/g)) {
        if (
          /\bmatIconButton\b|\bmat-icon-button\b/.test(tag[1]) &&
          !tag[1].includes('matTooltip')
        ) {
          without.push(`${file}:${source.slice(0, tag.index).split('\n').length}`);
        }
      }
    }
    expect(without).toEqual([]);
  });
});

/** Status groups and where their explanations live (requirement 221); the import rows and dev pages have none. */
const STATUS_HINT_PAIRS: readonly (readonly [string, string])[] = [
  ['ownerships.status', 'ownerships.statusHints'],
  ['templates.status', 'templates.statusHints'],
  ['templates.statusText', 'templates.statusHints'],
  ['statements.deadlines.states', 'statements.deadlines.stateHints'],
];
/** Groups without a status chip: the import rows and the building blocks page. */
const STATUS_GROUPS_WITHOUT_HINTS = [
  'dev.blocks.statuses',
  'properties.import.statuses',
  'contacts.import.statuses',
];

function statusGroups(node: unknown, path: string[] = []): [string, string][] {
  if (!node || typeof node !== 'object') {
    return [];
  }
  return Object.entries(node as Record<string, unknown>).flatMap(([key, value]) => {
    const group = [...path, key].join('.');
    const own: [string, string][] =
      /^(statuses|emailStatuses|ticketStatuses)$/.test(key) &&
      typeof value === 'object' &&
      !STATUS_GROUPS_WITHOUT_HINTS.includes(group)
        ? [[group, [...path, key.replace(/tatuses$/, 'tatusHints')].join('.')]]
        : [];
    return [...own, ...statusGroups(value, [...path, key])];
  });
}

/** A condition part that the page explains itself: work in progress or a form that is not complete yet. */
const SELF_EXPLAINING =
  /^!?\(?\s*(\w+\.)*(busy|saving|sending|uploading|importing|exporting|running|testing|reading|loading|working|starting|checking|deleting|previewing|accepting|opening|retrying)\(\)\s*\)?$|invalid|^!\w*[vV]alid\(?\)?$|Valid\(\)$|\.valid$|pristine|^!dirty\(\)$|\.trim\(\)$|hasValue\(\)/;

/** Moving the first entry up or the last one down: the position says why. */
const AT_THE_END: readonly (readonly [string, string])[] = [
  ['pages/documents/picture-viewer.ts', 'index() === 0'],
  ['pages/documents/picture-viewer.ts', 'index() === data.pictures.length - 1'],
  ['pages/properties/house-rules-dialog.ts', 'i === 0'],
  ['pages/properties/house-rules-dialog.ts', 'i === text.controls.sections.length - 1'],
  ['pages/settings/checklist-dialog.ts', 's === 0'],
  ['pages/settings/selection-lists-page.ts', 'i === 0'],
  ['pages/settings/selection-lists-page.ts', 'last'],
  ['pages/site-inspections/site-inspection-page.html', 'sectionIndex() === 0'],
];
/** The page shows the reason next to the button (counts, errors, a notice or the step). */
const REASON_ON_THE_PAGE: readonly (readonly [string, string])[] = [
  ['pages/bulk/bulk-dialog.ts', '!run()!.counts.pending'],
  ['pages/condominium/community-statement-page.ts', 'errors() > 0'],
  ['pages/datev/datev-page.html', 'p.missing.length > 0 || p.postingCount === 0'],
  [
    'pages/dispatches/dispatch-dialog.ts',
    'uploadTarget() === null || documents().length >= maxDocuments',
  ],
  ['pages/keys/handover-register-keys.ts', 'readOnly()'],
  ['pages/processes/process-start-dialog.ts', 'missing() !== null'],
  ['pages/properties/property-import-dialog.ts', '(check()?.newUnits ?? 0) === 0'],
  ['pages/reletting/public-application-page.html', '(v.full && a.viewingId !== v.id)'],
  ['pages/settings/document-template-page.ts', 'errors() > 0'],
  ['pages/settings/export-schedule-card.ts', "s.folder !== 'READY'"],
  [
    'pages/site-inspections/site-inspection-page.html',
    '!online() || s.takenOver || !!s.failed || offlineStart()',
  ],
  ['pages/site-inspections/site-inspection-page.html', 's.takenOver'],
  ['pages/statements/statement-run-page.html', '!r.calculatedAt'],
  [
    'pages/statements/statement-run-page.html',
    '(current === 4 && !r.calculatedAt) || (current === 2 && blocking())',
  ],
];
/** A choice or field of the dialog or form is still empty; the form shows what is missing. */
const FORM_NOT_COMPLETE: readonly (readonly [string, string])[] = [
  ['core/auth/password-dialog.ts', 'mismatch()'],
  ['pages/accounting/bank-statement-import-dialog.ts', '!account() || !file()'],
  ['pages/accounting/dunning-page.html', 'selected().size === 0'],
  ['pages/accounting/payment-allocation-dialog.ts', '!selected()'],
  ['pages/accounting/payment-allocation-dialog.ts', '!splitReady()'],
  ['pages/communication/note-dialog.ts', 'links().length === 0'],
  ['pages/confirmations/confirmation-dialog.ts', '!ready()'],
  ['pages/confirmations/public-confirmation-page.ts', '!accepted'],
  ['pages/contacts/contact-import-dialog.ts', '!hasNameColumn()'],
  ['pages/contacts/contact-import-dialog.ts', 'importCount() === 0'],
  ['pages/datev/datev-page.html', '!fromMonth() || !toMonth()'],
  ['pages/direct-debit/direct-debit-page.html', '!accountId() || !month() || !collectionDate()'],
  ['pages/dispatches/dispatch-dialog.ts', '!canSend()'],
  ['pages/documents/picture-group-pick-dialog.ts', 'chosen().size === 0'],
  ['pages/leases/occupant-section.ts', 'chosen().length === 0'],
  ['pages/leases/termination-dialog.ts', '!canSave()'],
  ['pages/letters/letter-dialog.ts', 'templateId() === null'],
  ['pages/letters/letter-dialog.ts', 'templateId() === null || !canEmail()'],
  ['pages/metering/metering-import-dialog.ts', '!preview()'],
  ['pages/metering/metering-page.ts', '!month()'],
  ['pages/paperless/document-inbox-page.html', '!canFile()'],
  ['pages/paperless/paperless-export-dialog.ts', '!canSend()'],
  ['pages/portal/portal-request-new-page.ts', '!form.controls.type.value'],
  ['pages/properties/property-import-dialog.ts', '!complete()'],
  ['pages/reletting/public-application-page.html', '!disclosureComplete()'],
  ['pages/reletting/public-listing-page.ts', '!form.consent'],
  ['pages/reletting/reletting-dialogs.ts', '!day || !from || !to || to <= from'],
  ['pages/sales/sale-page.ts', '!landRegister()'],
  ['pages/sales/sale-wizard.ts', '!check()'],
  ['pages/settings/process-template-page.ts', '!form.controls.steps.length'],
  ['pages/settings/template-image-library.ts', '!validName(newName)'],
  ['pages/site-inspections/site-inspection-start-dialog.ts', '!templateId()'],
];
const WITHOUT_TOOLTIP = new Set(
  [...AT_THE_END, ...REASON_ON_THE_PAGE, ...FORM_NOT_COMPLETE].map(
    ([file, condition]) => `${file}|${condition}`,
  ),
);

describe('explanations of statuses and disabled buttons (requirement 221)', () => {
  it('gives every status chip its explanation', () => {
    const without: string[] = [];
    for (const [file, source] of FILES) {
      if (file.includes('/pages/dev/')) {
        continue; // the building blocks page shows the chip itself, with and without explanation
      }
      for (const tag of source.matchAll(/<ot-status\b((?:[^>"]|"[^"]*")*)>/g)) {
        if (tag[1].includes('[value]') && !tag[1].includes('[hint]')) {
          without.push(`${file}:${source.slice(0, tag.index).split('\n').length}`);
        }
      }
    }
    expect(without).toEqual([]);
  });

  it('explains every status in both languages', () => {
    const missing: string[] = [];
    const groups = [...statusGroups(EN), ...STATUS_HINT_PAIRS];
    expect(groups.length).toBeGreaterThanOrEqual(40);
    for (const [group, hints] of groups) {
      for (const value of Object.keys(text(EN, group) as Record<string, string>)) {
        for (const [language, texts] of [
          ['en', EN],
          ['de', DE],
        ] as const) {
          if (typeof text(texts, `${hints}.${value}`) !== 'string') {
            missing.push(`${language}: ${hints}.${value}`);
          }
        }
      }
    }
    expect(missing).toEqual([]);
  });

  it('says why a button is disabled unless the page explains it', () => {
    const without: string[] = [];
    for (const [file, source] of FILES) {
      const path = file.replace(/^src\/app\//, '');
      for (const tag of source.matchAll(/<(?:button|a|mat-checkbox)\b((?:[^>"]|"[^"]*")*)>/g)) {
        const condition = /\[disabled\]="([^"]*)"/.exec(tag[1])?.[1];
        if (condition === undefined) {
          continue;
        }
        const rest = condition
          .split('||')
          .map((part) => part.trim())
          .filter((part) => !SELF_EXPLAINING.test(part))
          .join(' || ');
        const explained = tag[1].includes('matTooltip') && tag[1].includes('disabledInteractive');
        if (rest && !explained && !WITHOUT_TOOLTIP.has(`${path}|${rest}`)) {
          without.push(`${path}:${source.slice(0, tag.index).split('\n').length}: ${rest}`);
        }
      }
    }
    expect(without).toEqual([]);
  });
});
