import { BulkRunItemResponse, BulkRunResponse } from '../../api';
import { formatDate, formatMoney } from '../../core/format';

export type BulkKind = BulkRunResponse['kind'];

/** A parameter the user enters before the preview (requirement 026). */
export type BulkField =
  | 'propertyId'
  | 'receivedDate'
  | 'perSquareMeter'
  | 'percentage'
  | 'justification'
  | 'channel'
  | 'periodFrom'
  | 'periodTo'
  | 'sentDate';

export const BULK_FIELDS: Record<BulkKind, readonly BulkField[]> = {
  INDEX_INCREASES: [],
  COMPARATIVE_INCREASES: [
    'propertyId',
    'receivedDate',
    'perSquareMeter',
    'percentage',
    'justification',
  ],
  INCREASE_LETTERS: ['channel'],
  RECORD_INCREASE_RECEIPT: ['receivedDate'],
  STATEMENT_RUNS: ['periodFrom', 'periodTo'],
  STATEMENT_FINALIZE: [],
  STATEMENT_LETTERS: ['channel'],
  STATEMENT_SENDING: ['sentDate'],
  PREPAYMENT_ACCEPTANCE: [],
};

/** Kinds whose run produces a PDF for printing (letters by post). */
export const DOCUMENT_KINDS: readonly BulkKind[] = ['INCREASE_LETTERS', 'STATEMENT_LETTERS'];

type Translate = (key: string, params?: Record<string, unknown>) => string;

/** The reason of a skip or failure; unknown codes are shown as they are. */
export function bulkCode(code: string, t: Translate): string {
  const key = `bulk.codes.${code}`;
  const text = t(key);
  return text === key ? t('bulk.codes.other', { code }) : text;
}

/** Amounts, dates and counts of an item as one line, e.g. "€800.00 → €829.98 · from 1 Jan 2027". */
export function bulkDetails(item: BulkRunItemResponse, t: Translate, lang: string): string {
  const d = item.details;
  const money = (v: string) => formatMoney(Number(v), lang);
  const parts: string[] = [];
  if (d['newBaseRent']) {
    parts.push(
      d['currentBaseRent']
        ? `${money(d['currentBaseRent'])} → ${money(d['newBaseRent'])}`
        : money(d['newBaseRent']),
    );
  }
  if (d['effectiveDate']) {
    parts.push(t('bulk.details.effective', { date: formatDate(d['effectiveDate'], lang) }));
  }
  if (d['consentDeadline']) {
    parts.push(t('bulk.details.consent', { date: formatDate(d['consentDeadline'], lang) }));
  }
  if (d['statements']) {
    parts.push(t('bulk.details.statements', { count: d['statements'] }));
  }
  if (d['warnings'] && d['warnings'] !== '0') {
    parts.push(t('bulk.details.warnings', { count: d['warnings'] }));
  }
  if (d['channel']) {
    parts.push(t('bulk.channels.' + d['channel']));
  }
  if (d['withoutEmail'] && d['withoutEmail'] !== '0') {
    parts.push(t('bulk.details.withoutEmail', { count: d['withoutEmail'] }));
  }
  const german = Number(d['lettersDe'] ?? 0);
  const english = Number(d['lettersEn'] ?? 0);
  if (german + english > 0) {
    parts.push(t('bulk.details.letterLanguages', { german, english }));
  }
  if (d['jurisdiction']) {
    parts.push(t('bulk.details.foreignLaw'));
  }
  return parts.join(' · ');
}

/** Where the result of an item can be opened. */
export function bulkLink(item: BulkRunItemResponse): unknown[] | null {
  switch (item.targetType) {
    case 'LEASE':
      return ['/leases', item.targetId];
    case 'RENT_INCREASE':
      return item.details['leaseId'] ? ['/leases', Number(item.details['leaseId'])] : null;
    case 'STATEMENT_RUN':
      return ['/accounting/statements', item.targetId];
    case 'PROPERTY':
      return item.resultId ? ['/accounting/statements', item.resultId] : null;
    default:
      return null;
  }
}
