import { TaskResponse } from '../../api';

export type TaskType = TaskResponse['type'];

export const TASK_TYPES: readonly TaskType[] = [
  'CALL',
  'REMINDER',
  'SEND_BILL',
  'MAINTENANCE',
  'DEADLINE',
];

/** Translation key and parameters of a task's title: own title or the generated kind with its subject. */
export function taskTitle(
  task: TaskResponse,
): { key: string; params: Record<string, string> } | null {
  return task.title || !task.kind
    ? null
    : { key: `tasks.generated.${task.kind}`, params: { subject: task.subject ?? '' } };
}

/** ISO date of today in local time. */
export function today(): string {
  const now = new Date();
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())}`;
}

/** Link to the object a task concerns. */
export function taskLink(task: TaskResponse): unknown[] | null {
  if (task.processId) {
    return ['/processes', task.processId];
  }
  if (task.portalRequestId) {
    return ['/requests', task.portalRequestId];
  }
  if (task.leaseId) {
    return ['/leases', task.leaseId];
  }
  if (task.contactId) {
    return ['/contacts', task.contactId];
  }
  if (task.ticketId) {
    return ['/tickets', task.ticketId];
  }
  // Requirement 175: the inspection plan, where the inspection is completed with result and proof.
  if (task.kind === 'INSPECTION') {
    return ['/inspections'];
  }
  if (task.kind === 'STATEMENT_DEADLINE') {
    return ['/accounting/statements/deadlines'];
  }
  if (task.unitId) {
    return ['/units', task.unitId];
  }
  return task.propertyId ? ['/properties', task.propertyId] : null;
}
