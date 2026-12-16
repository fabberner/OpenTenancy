/**
 * The tone of every status value of the API (requirement 191, decision 557), in one place instead of a colour per
 * page. A value means the same in most areas; where an area uses it differently, its override wins.
 */
export type StatusTone = 'neutral' | 'info' | 'success' | 'warning' | 'error';

/** Areas whose status values need an override. */
export type StatusDomain =
  | 'contractorOrder'
  | 'directDebit'
  | 'dunning'
  | 'applicant'
  | 'meeting'
  | 'key'
  | 'import'
  | 'confirmation';

const BY_VALUE: Readonly<Record<string, StatusTone>> = {
  // Done, in force, received.
  ACCEPTED: 'success',
  ACTIVE: 'success',
  ALLOCATED: 'success',
  APPROVED: 'success',
  BOOKED: 'success',
  COLLECTED: 'success',
  COMPLETED: 'success',
  CONFIRMED: 'success',
  CURRENT: 'success',
  DONE: 'success',
  EFFECTIVE: 'success',
  FINAL: 'success',
  LET: 'success',
  PAID: 'success',
  RECEIVED: 'success',
  REPAID: 'success',
  SENT: 'success',
  // A split payment has handed its amount on to its parts.
  SPLIT: 'success',
  VALID: 'success',
  // Under way, waiting for others, planned.
  AGREED: 'info',
  CREATED: 'info',
  DECLARED: 'info',
  DISCLOSED: 'info',
  DUE: 'info',
  FUTURE: 'info',
  INVITED: 'info',
  IN_PROGRESS: 'info',
  IN_REVIEW: 'info',
  ISSUED: 'info',
  NEW: 'info',
  OPEN: 'info',
  OPENED: 'info',
  PLANNED: 'info',
  PUBLISHED: 'info',
  QUEUED: 'info',
  RUNNING: 'info',
  SELECTED: 'info',
  SHORTLISTED: 'info',
  SUBMITTED: 'info',
  VIEWED: 'info',
  // Needs attention.
  CHANGED: 'warning',
  DUE_SOON: 'warning',
  DUPLICATE: 'warning',
  EXPIRED: 'warning',
  NOTICE_GIVEN: 'warning',
  OUTDATED: 'warning',
  PAID_LATE: 'warning',
  PARTIALLY_ALLOCATED: 'warning',
  PARTLY_PAID: 'warning',
  PARTLY_RECEIVED: 'warning',
  PENDING: 'warning',
  SETTLEMENT_IN_PROGRESS: 'warning',
  SUSPENDED: 'warning',
  TERMINATED: 'warning',
  WAITING: 'warning',
  WAITING_FOR_REQUESTER: 'warning',
  // Failed or missing.
  BROKEN: 'error',
  DECLINED: 'error',
  FAILED: 'error',
  INVALID: 'error',
  LOST: 'error',
  MISSED: 'error',
  MISSING: 'error',
  OVERDUE: 'error',
  REJECTED: 'error',
  RETURNED: 'error',
  // Over, not in force, nothing to do.
  CANCELLED: 'neutral',
  CLOSED: 'neutral',
  DEACTIVATED: 'neutral',
  DESTROYED: 'neutral',
  DISCARDED: 'neutral',
  DRAFT: 'neutral',
  ENDED: 'neutral',
  EXISTING: 'neutral',
  FORMER: 'neutral',
  HELD: 'neutral',
  IGNORED: 'neutral',
  IN_STOCK: 'neutral',
  KEPT: 'neutral',
  NONE: 'neutral',
  NOT_YET_DUE: 'neutral',
  OCR_PENDING: 'neutral',
  OCR_RUNNING: 'neutral',
  PREVIEW: 'neutral',
  RECORDED: 'neutral',
  REPLACED: 'neutral',
  REVOKED: 'neutral',
  SHIPPED: 'neutral',
  SKIPPED: 'neutral',
  STOPPED: 'neutral',
  VOID: 'neutral',
  WITHDRAWN: 'neutral',
  WITHOUT_PROOF: 'warning',
};

const BY_DOMAIN: Readonly<Record<StatusDomain, Readonly<Record<string, StatusTone>>>> = {
  // Sent to the contractor, not yet accepted.
  contractorOrder: { SENT: 'info' },
  // A planned collection is under way; a returned debit failed.
  directDebit: { PLANNED: 'info' },
  // A dunning draft waits for approval; a sent notice is done.
  dunning: { DRAFT: 'warning' },
  // An applicant who was not chosen is no failure.
  applicant: { REJECTED: 'neutral', NEW: 'warning' },
  // A held meeting is done.
  meeting: { HELD: 'success' },
  // A key handed out is in use.
  key: { ISSUED: 'success', IN_STOCK: 'neutral' },
  // Rows of an import: a new record is fine, an existing one is skipped.
  import: { NEW: 'success', EXISTING: 'neutral' },
  // Sent and waiting for the answer.
  confirmation: { SENT: 'info' },
};

/** All values with a tone of their own, for the test that every API status has one. */
export const TONED_VALUES: ReadonlySet<string> = new Set(Object.keys(BY_VALUE));

/** The tone of a status value; unknown values are neutral. */
export function toneOf(value: string | null | undefined, domain?: StatusDomain): StatusTone {
  if (!value) {
    return 'neutral';
  }
  return (domain && BY_DOMAIN[domain][value]) ?? BY_VALUE[value] ?? 'neutral';
}
