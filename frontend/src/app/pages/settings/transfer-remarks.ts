/** A translation key below `transfer` and its parameters. */
export interface TransferRemark {
  readonly key: string;
  readonly params: { readonly count: number; readonly tables: string };
}

const SKIPPED = '.skipped';

/**
 * What an export or import could not take along (requirement 210): documents whose file is missing in the storage
 * (export) or in the file (import), and the other rows, named by their table as in the folder `csv` of the export.
 */
export function transferRemarks(counts: Readonly<Record<string, number>>): TransferRemark[] {
  const remarks: TransferRemark[] = [];
  const add = (key: string, count: number, tables = '') => {
    if (count > 0) {
      remarks.push({ key: `remarks.${key}`, params: { count, tables } });
    }
  };
  add('missing', counts['document.missing'] ?? 0);
  add('documents', counts[`document${SKIPPED}`] ?? 0);
  const rows = Object.entries(counts).filter(
    ([key]) => key.endsWith(SKIPPED) && key !== `document${SKIPPED}`,
  );
  add(
    'rows',
    rows.reduce((sum, [, count]) => sum + count, 0),
    rows.map(([key, count]) => `${key.slice(0, -SKIPPED.length)} (${count})`).join(', '),
  );
  return remarks;
}
