import { RequestResponse } from '../../api';

export type RequestType = RequestResponse['type'];
export type RequestStatus = RequestResponse['status'];

export const REQUEST_TYPES: readonly RequestType[] = [
  'CONTACT_CHANGE',
  'CO_RESIDENT',
  'SUBLEASE',
  'LANDLORD_CONFIRMATION',
  'METER_READING',
  'OTHER',
];

export const REQUEST_STATUSES: readonly RequestStatus[] = [
  'SUBMITTED',
  'IN_REVIEW',
  'WAITING_FOR_REQUESTER',
  'APPROVED',
  'REJECTED',
  'WITHDRAWN',
];

/** Submitted, in review or waiting for the requester (decision 169). */
export function isOpen(status: RequestStatus): boolean {
  return status === 'SUBMITTED' || status === 'IN_REVIEW' || status === 'WAITING_FOR_REQUESTER';
}

/** The text of an "other request" (requirement 059); other types show their own panel. */
export function requestText(payload: Record<string, unknown>): string {
  const text = payload['text'];
  return typeof text === 'string' ? text : '';
}

/**
 * The status as staff see it (requirement 151): an approved request with open follow-up tasks is "in progress"; the
 * requester always sees "approved".
 */
export function displayStatus(
  status: RequestStatus,
  openTasks: number,
): RequestStatus | 'IN_PROGRESS' {
  return status === 'APPROVED' && openTasks > 0 ? 'IN_PROGRESS' : status;
}
