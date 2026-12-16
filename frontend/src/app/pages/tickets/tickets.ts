import { TicketEventResponse, TicketResponse } from '../../api';

export type TicketStatus = TicketResponse['status'];
export type TicketPriority = TicketResponse['priority'];

export const TICKET_STATUSES: readonly TicketStatus[] = [
  'NEW',
  'IN_PROGRESS',
  'WAITING',
  'DONE',
  'CANCELLED',
];

export const TICKET_PRIORITIES: readonly TicketPriority[] = ['URGENT', 'HIGH', 'NORMAL', 'LOW'];

/** Icon of a priority in lists. */
export function priorityIcon(priority: TicketPriority): string {
  switch (priority) {
    case 'URGENT':
      return 'priority_high';
    case 'HIGH':
      return 'keyboard_double_arrow_up';
    case 'LOW':
      return 'keyboard_double_arrow_down';
    default:
      return 'drag_handle';
  }
}

/** Translation suffix under `tickets.statusActions`: closed tickets are reopened. */
export function statusAction(ticket: TicketResponse, status: TicketStatus): string {
  const closed = ticket.status === 'DONE' || ticket.status === 'CANCELLED';
  return closed && status === 'IN_PROGRESS' ? 'REOPEN' : status;
}

/** Where the damage is: component, unit or building. */
export function ticketPlace(ticket: TicketResponse): string {
  return [ticket.unitName ?? ticket.buildingName, ticket.componentName]
    .filter((part) => !!part)
    .join(' · ');
}

/**
 * Translation key and parameters of a history entry; status values are translated, names and
 * amounts shown as stored.
 */
export function eventText(
  event: TicketEventResponse,
  format: { status: (status: string) => string; money: (amount: number) => string },
): { key: string; params: Record<string, string> } {
  const params: Record<string, string> = {
    old: event.oldValue ?? '',
    new: event.newValue ?? '',
  };
  if (event.type === 'STATUS') {
    params['old'] = event.oldValue ? format.status(event.oldValue) : '';
    params['new'] = event.newValue ? format.status(event.newValue) : '';
  }
  if (event.type === 'ORDERED' && event.newValue) {
    params['new'] = format.money(Number(event.newValue));
  }
  const suffix =
    (event.type === 'ASSIGNED' || event.type === 'VENDOR') && !event.newValue
      ? 'Removed'
      : event.type === 'ORDERED' && event.newValue
        ? 'WithLimit'
        : '';
  return { key: `tickets.events.${event.type}${suffix}`, params };
}
