import type { ServiceContractResponse } from '../../api/models/service-contract-response';

/** Statuses of a service contract (requirement 174). */
export const CONTRACT_STATUSES = ['RUNNING', 'NOTICE_GIVEN', 'ENDED'] as const;
export type ContractStatus = (typeof CONTRACT_STATUSES)[number];

export const NOTICE_UNITS = ['DAYS', 'WEEKS', 'MONTHS'] as const;
export const NOTICE_TOS = ['TERM', 'MONTH', 'QUARTER', 'YEAR'] as const;
export const AMOUNT_PERIODS = ['MONTH', 'QUARTER', 'HALF_YEAR', 'YEAR'] as const;
export type AmountPeriod = (typeof AMOUNT_PERIODS)[number];

/** Months of an amount period, to show an amount per year. */
export const PERIOD_MONTHS: Record<AmountPeriod, number> = {
  MONTH: 1,
  QUARTER: 3,
  HALF_YEAR: 6,
  YEAR: 12,
};

/** Icon of a status, so the status is not told by color alone. */
export function statusIcon(status: ContractStatus): string {
  switch (status) {
    case 'RUNNING':
      return 'autorenew';
    case 'NOTICE_GIVEN':
      return 'event_busy';
    default:
      return 'block';
  }
}

/** Whether the last day of notice is within 30 days, to highlight it. */
export function noticeSoon(contract: ServiceContractResponse, today: string): boolean {
  if (!contract.lastNoticeDay) {
    return false;
  }
  const days = (Date.parse(contract.lastNoticeDay) - Date.parse(today)) / 86_400_000;
  return days >= 0 && days <= 30;
}
