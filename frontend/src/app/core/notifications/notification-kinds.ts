import type { NotificationResponse } from '../../api/models/notification-response';

export type NotificationKind = NotificationResponse['kind'];
export type Delivery = 'IMMEDIATE' | 'DAILY' | 'OFF';

/** The occasions in the order of the preferences table (requirement 144). */
export const NOTIFICATION_KINDS: readonly NotificationKind[] = [
  'TICKET_NEW',
  'TICKET_REPLY',
  'REQUEST_NEW',
  'REQUEST_REPLY',
  'TASK_DUE',
  'TASK_OVERDUE',
  'STATEMENT_DEADLINE',
  'RENT_ARREARS',
  'DOCUMENT_INBOX_NEW',
  'APPOINTMENT',
  'METERING_FAILED',
  'CONTRACTOR_UPDATE',
  'EXPORT_FAILED',
  'OPERATING_PROBLEM',
  'EMAIL_FAILED',
  'INVITATION_FAILED',
  'TRANSFER_FAILED',
  'CONFIRMATION_EXPIRED',
  'OWNER_REPORT_BY_POST',
  'CONSUMPTION_BY_POST',
];

/** The occasions an organization can have: the document inbox only with a Paperless-ngx connection (decision 420). */
export function availableKinds(paperlessConnected: boolean): readonly NotificationKind[] {
  return NOTIFICATION_KINDS.filter((kind) => kind !== 'DOCUMENT_INBOX_NEW' || paperlessConnected);
}

export const DELIVERIES: readonly Delivery[] = ['IMMEDIATE', 'DAILY', 'OFF'];

export const NOTIFICATION_ICONS: Readonly<Record<NotificationKind, string>> = {
  TICKET_NEW: 'build',
  TICKET_REPLY: 'forum',
  REQUEST_NEW: 'inbox',
  REQUEST_REPLY: 'forum',
  TASK_DUE: 'event',
  TASK_OVERDUE: 'event_busy',
  STATEMENT_DEADLINE: 'request_quote',
  RENT_ARREARS: 'notification_important',
  DOCUMENT_INBOX_NEW: 'document_scanner',
  APPOINTMENT: 'event',
  PORTAL_DOCUMENT: 'draft',
  PORTAL_LETTER: 'mail',
  PORTAL_STATUS: 'update',
  PORTAL_REPLY: 'forum',
  PORTAL_READING: 'speed',
  PORTAL_APPOINTMENT: 'event',
  PORTAL_CIRCULAR: 'campaign',
  METERING_FAILED: 'sync_problem',
  CONTRACTOR_UPDATE: 'construction',
  EXPORT_FAILED: 'sync_problem',
  OPERATING_PROBLEM: 'report_problem',
  EMAIL_FAILED: 'unsubscribe',
  INVITATION_FAILED: 'unsubscribe',
  TRANSFER_FAILED: 'sync_problem',
  CONFIRMATION_EXPIRED: 'timer_off',
  OWNER_REPORT_BY_POST: 'local_post_office',
  CONSUMPTION_BY_POST: 'local_post_office',
};

/** The page a notification leads to. */
export function notificationLink(
  n: Pick<NotificationResponse, 'kind' | 'recordId'> & { recordTable?: string },
): string {
  switch (n.kind) {
    case 'TICKET_NEW':
    case 'TICKET_REPLY':
    case 'CONTRACTOR_UPDATE':
      return `/tickets/${n.recordId}`;
    case 'REQUEST_NEW':
    case 'REQUEST_REPLY':
      return `/requests/${n.recordId}`;
    case 'TASK_DUE':
    case 'TASK_OVERDUE':
      return '/tasks';
    case 'STATEMENT_DEADLINE':
      return '/accounting/statements/deadlines';
    case 'RENT_ARREARS':
      return '/accounting/dunning';
    case 'DOCUMENT_INBOX_NEW':
      return '/documents?tab=inbox';
    case 'APPOINTMENT':
      return '/calendar';
    case 'PORTAL_APPOINTMENT':
      return '/portal/appointments';
    case 'PORTAL_CIRCULAR':
      return '/portal/notices';
    case 'CONFIRMATION_EXPIRED':
      return `/${n.recordTable === 'contact' ? 'contacts' : 'leases'}/${n.recordId}`;
    case 'OWNER_REPORT_BY_POST':
      return '/accounting/owner-reports';
    case 'CONSUMPTION_BY_POST':
    case 'METERING_FAILED':
      return '/settings/metering';
    case 'EXPORT_FAILED':
    case 'TRANSFER_FAILED':
      return '/settings';
    case 'OPERATING_PROBLEM':
      return '/';
    case 'EMAIL_FAILED':
      return '/correspondence?tab=emails';
    case 'INVITATION_FAILED':
      return '/settings/users';
    case 'PORTAL_DOCUMENT':
    case 'PORTAL_LETTER':
      return '/portal/documents';
    case 'PORTAL_READING':
      return '/portal/meter-readings';
    case 'PORTAL_STATUS':
    case 'PORTAL_REPLY':
      return portalRecordLink(n.recordTable, n.recordId);
  }
}

/** Requirement 145: a damage report, a request or the own units of the portal user. */
function portalRecordLink(table: string | undefined, id: number): string {
  switch (table) {
    case 'ticket':
      return `/portal/tickets/${id}`;
    case 'portal_request':
      return `/portal/requests/${id}`;
    case 'unit':
      return '/portal/ownership';
    default:
      return '/portal';
  }
}
