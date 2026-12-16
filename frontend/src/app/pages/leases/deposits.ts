import { DepositAccountResponse, DepositOpenItemResponse } from '../../api';

export type DepositStatus = DepositAccountResponse['status'];

export const DEPOSIT_STATUSES: readonly DepositStatus[] = [
  'AGREED',
  'PARTLY_RECEIVED',
  'RECEIVED',
  'SETTLEMENT_IN_PROGRESS',
  'REPAID',
  'KEPT',
];

/** Cents as integers, so the preview adds up like the backend's decimals. */
function cents(value: number): number {
  return Math.round(value * 100);
}

export interface SettlementPreview {
  readonly offsets: readonly number[];
  readonly offset: number;
  readonly retention: number;
  readonly payout: number;
  readonly remainingClaim: number;
}

/**
 * The settlement as the backend calculates it (requirement 072): deductions are offset from the balance first, in
 * their order; the retention is kept from what remains; the rest is paid out. Deductions above the balance stay open.
 */
export function settlementPreview(
  balance: number,
  deductions: readonly number[],
  retention: number,
): SettlementPreview {
  const available = Math.max(0, cents(balance));
  let offset = 0;
  let total = 0;
  const offsets: number[] = [];
  for (const deduction of deductions) {
    const part = Math.min(cents(deduction), available - offset);
    offsets.push(part / 100);
    offset += part;
    total += cents(deduction);
  }
  const kept = Math.min(cents(retention), available - offset);
  return {
    offsets,
    offset: offset / 100,
    retention: kept / 100,
    payout: (available - offset - kept) / 100,
    remainingClaim: (total - offset) / 100,
  };
}

/** The label of an open item: its type (and rent component) – the caller adds the due date. */
export function openItemKey(item: DepositOpenItemResponse): string {
  return item.rentComponentType
    ? `leases.components.${item.rentComponentType}`
    : `charges.types.${item.type}`;
}
