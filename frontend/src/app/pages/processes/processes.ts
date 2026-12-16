import { ProcessResponse, ProcessStepResponse, ProcessTemplateResponse } from '../../api';

export type ProcessStatus = ProcessResponse['status'];
export type StepStatus = ProcessStepResponse['status'];
export type ProcessObjectType = 'LEASE' | 'UNIT' | 'PROPERTY' | 'TICKET' | 'OWNERSHIP_CHANGE';

export const PROCESS_STATUSES: readonly ProcessStatus[] = ['RUNNING', 'DONE', 'CANCELLED'];
export const OBJECT_TYPES: readonly ProcessObjectType[] = ['LEASE', 'UNIT', 'PROPERTY', 'TICKET'];
export const ASSIGNEE_RULES = ['RESPONSIBLE', 'STARTER', 'USER', 'NONE'] as const;
export const REFERENCES: Record<string, readonly string[]> = {
  LEASE: ['LEASE_START', 'LEASE_END', 'START'],
  UNIT: ['START', 'DATE'],
  PROPERTY: ['DATE', 'START'],
  TICKET: ['TICKET_DATE', 'START'],
  OWNERSHIP_CHANGE: ['TRANSFER', 'CONTRACT_DATE', 'LAND_REGISTER', 'START'],
};

/** Action kinds of steps (requirement 062) with the parameters the editor offers. */
export const ACTION_KINDS: Record<string, readonly string[]> = {
  WRITE_LETTER: [
    'TENANT_LETTER',
    'APPOINTMENT',
    'CONTRACTOR_ORDER',
    'MOVE_IN_CONFIRMATION',
    'CONTACT_LETTER',
    'CHANGE_OF_LANDLORD',
    'WEG_SALE_CONSENT',
  ],
  UPLOAD_DOCUMENT: ['CONTRACT', 'PROTOCOL', 'PICTURE', 'LETTER', 'INVOICE', 'OTHER'],
  ACTIVATE_LEASE: [],
  LAND_REGISTER: [],
  DEPOSIT: ['received', 'returned'],
  HANDOVER: ['MOVE_IN', 'MOVE_OUT'],
  LANDLORD_CONFIRMATION: [],
  DUNNING: ['1', '2', '3'],
  RENT_INCREASE: ['declared', 'effective'],
  READING_REQUEST: ['create', 'close'],
  STATEMENT_RUN: ['create', 'finalize', 'send'],
  CREATE_TICKET: [],
  TICKET_DONE: [],
  RETURN_KEYS: [],
  OPEN_PAGE: [
    'lease:overview',
    'lease:parties',
    'lease:rent',
    'lease:account',
    'lease:subsidy',
    'property:costs',
    'property:meters',
    'property:tickets',
    'property:leases',
    'property:weg',
    'unit',
    'contact',
    'ticket',
    'requests',
    'owner-statements',
    'sale:deposits',
    'sale:unit-accounts',
    'sale:buyers',
  ],
};

/** Who a process belongs to, for the section on a detail page. */
export interface ProcessObject {
  readonly type: ProcessObjectType;
  readonly id: number;
}

/** The list filter of an object's processes. */
export function objectFilter(object: ProcessObject): Record<string, number> {
  switch (object.type) {
    case 'LEASE':
      return { leaseId: object.id };
    case 'UNIT':
      return { unitId: object.id };
    case 'TICKET':
      return { ticketId: object.id };
    case 'OWNERSHIP_CHANGE':
      return { saleId: object.id };
    default:
      return { propertyId: object.id };
  }
}

/** The page of the process's object. */
export function objectLink(process: ProcessResponse): unknown[] {
  if (process.saleId) {
    return ['/sales', process.saleId];
  }
  if (process.leaseId) {
    return ['/leases', process.leaseId];
  }
  if (process.ticketId) {
    return ['/tickets', process.ticketId];
  }
  if (process.unitId) {
    return ['/units', process.unitId];
  }
  return ['/properties', process.propertyId];
}

/** Templates of the object type, in the order of the list. */
export function templatesFor(
  templates: readonly ProcessTemplateResponse[],
  type: ProcessObjectType,
): ProcessTemplateResponse[] {
  return templates.filter((t) => t.objectType === type);
}

/** What the action button of a step does: open the letter dialog or a page (tab). */
export type StepAction =
  | { readonly letter: { leaseId?: number; ticketId?: number }; readonly templateCode?: string }
  | { readonly serialLetter: number }
  | {
      readonly link: unknown[];
      readonly queryParams?: Record<string, unknown>;
      readonly fragment?: string;
    };

function page(base: unknown[], tab?: string): StepAction {
  return { link: base, ...(tab ? { queryParams: { tab } } : {}) };
}

export function stepAction(process: ProcessResponse, step: ProcessStepResponse): StepAction | null {
  if (process.saleId) {
    return saleAction(process, step);
  }
  const object = objectLink(process);
  const property = ['/properties', process.propertyId];
  const lease = process.leaseId ? ['/leases', process.leaseId] : object;
  const param = step.actionParam ?? undefined;
  switch (step.actionKind) {
    case 'WRITE_LETTER':
      if (process.leaseId) {
        return { letter: { leaseId: process.leaseId }, templateCode: param };
      }
      if (process.ticketId) {
        return { letter: { ticketId: process.ticketId }, templateCode: param };
      }
      return { serialLetter: process.propertyId };
    case 'UPLOAD_DOCUMENT':
      return page(object, process.ticketId ? undefined : 'documents');
    case 'ACTIVATE_LEASE':
    case 'DEPOSIT':
      return page(lease);
    case 'HANDOVER':
      return page(lease, 'meters');
    case 'LANDLORD_CONFIRMATION':
      return page(lease, 'parties');
    case 'RENT_INCREASE':
      return page(lease, 'rent');
    case 'DUNNING':
      return { link: ['/accounting/dunning'], queryParams: { propertyId: process.propertyId } };
    case 'READING_REQUEST':
      return page(property, 'meters');
    case 'STATEMENT_RUN':
      return { link: ['/accounting/statements'], queryParams: { propertyId: process.propertyId } };
    case 'CREATE_TICKET':
      return process.unitId && !process.ticketId
        ? page(['/units', process.unitId], 'tickets')
        : page(property, 'tickets');
    case 'TICKET_DONE':
      return page(object);
    case 'RETURN_KEYS':
      // Requirement 216: the keys are taken back in the key register of the property.
      return page(property, 'keys');
    case 'OPEN_PAGE':
      return openPage(process, param, lease, property, object);
    default:
      return null;
  }
}

/** A change of owner: most functions are on the sale page (requirement 063). */
function saleAction(process: ProcessResponse, step: ProcessStepResponse): StepAction | null {
  const sale = ['/sales', process.saleId];
  const param = step.actionParam ?? '';
  switch (step.actionKind) {
    case 'UPLOAD_DOCUMENT':
      return page(['/properties', process.propertyId], 'documents');
    case 'LAND_REGISTER':
      return { link: sale, fragment: 'land-register' };
    case 'WRITE_LETTER':
      return { link: sale, fragment: 'letters' };
    case 'OPEN_PAGE':
      if (param === 'owner-statements') {
        return {
          link: ['/accounting/owner-statements'],
          queryParams: { propertyId: process.propertyId },
        };
      }
      return { link: sale, fragment: param.startsWith('sale:') ? param.slice(5) : undefined };
    default:
      return null;
  }
}

function openPage(
  process: ProcessResponse,
  param: string | undefined,
  lease: unknown[],
  property: unknown[],
  object: unknown[],
): StepAction {
  const [target, tab] = (param ?? '').split(':');
  switch (target) {
    case 'lease':
      return page(lease, tab === 'subsidy' ? undefined : tab);
    case 'property':
      return page(property, tab);
    case 'contact':
      return page(lease, process.leaseId ? 'parties' : undefined);
    case 'unit':
      return process.unitId ? page(['/units', process.unitId]) : page(lease);
    case 'requests':
      return { link: ['/requests'] };
    default:
      return page(object);
  }
}

/** Share of finished steps, 0–100. */
export function progress(process: ProcessResponse): number {
  return process.total === 0 ? 100 : Math.round((process.done / process.total) * 100);
}

/** A step is overdue when it is open and its deadline has passed. */
export function overdue(step: ProcessStepResponse, today: string): boolean {
  return step.status === 'OPEN' && step.dueDate < today;
}

/** Adds days to an ISO date (for the deadline preview of the editor). */
export function addDays(date: string, days: number): string {
  const [y, m, d] = date.split('-').map(Number);
  const result = new Date(Date.UTC(y, m - 1, d + days));
  return result.toISOString().slice(0, 10);
}
